package lfc.android.api;

import io.nayuki.qrcodegen.QrCode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.BooleanSupplier;

/** Signed Reg display credential, not an admission decision. No private data beyond credential. */
public final class BadgeDisplay {
    private static final byte[] DOMAIN="LFC-Reg/test-badge/v1\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] SPKI={0x30,0x2a,0x30,0x05,0x06,0x03,0x2b,0x65,0x70,0x03,0x21,0x00};
    private static final Set<String> FIELDS=new HashSet<>(Arrays.asList("profile","version","badge_id","credential_id",
        "org_id","event_id","revision","issued_at","expires_at","key_id"));
    private final String org,event,keyId;
    private final PublicKey key;
    private final LongSupplier now;
    public BadgeDisplay(String org,String event,byte[] rawPublicKey,LongSupplier now)throws Exception{
        this.org=RegistrationTransport.id(org);this.event=RegistrationTransport.id(event);
        if(rawPublicKey==null||rawPublicKey.length!=32||now==null)throw new IllegalArgumentException("Invalid badge verifier");
        byte[] der=Arrays.copyOf(SPKI,SPKI.length+32);System.arraycopy(rawPublicKey,0,der,SPKI.length,32);
        key=KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(der));
        StringBuilder hex=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(rawPublicKey))hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
        keyId=hex.toString();this.now=now;
    }
    private static byte[] unb64(String s)throws IOException{
        if(!s.matches("[A-Za-z0-9_-]+"))throw new IOException("Invalid badge encoding");
        try{byte[] bytes=Base64.getUrlDecoder().decode(s);if(!Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(s))throw new IOException("Invalid badge encoding");return bytes;}
        catch(IllegalArgumentException e){throw new IOException("Invalid badge encoding");}
    }
    public static final class Verified {
        public final String badgeId;public final long expires,revision,validForMillis;
        private final QrCode code;
        Verified(String id,long expires,long revision,long current,QrCode code){badgeId=id;this.expires=expires;this.revision=revision;this.validForMillis=Math.min(300L,expires-current)*1000L;this.code=code;}
        public int modules(){return code.size;}
        public boolean dark(int x,int y){return code.getModule(x,y);}
        public int[] pixels(int scale){
            if(scale<1||scale>12)throw new IllegalArgumentException("Invalid QR scale");
            int side=(code.size+8)*scale;int[] pixels=new int[side*side];Arrays.fill(pixels,0xffffffff);
            for(int y=0;y<code.size;y++)for(int x=0;x<code.size;x++)if(code.getModule(x,y)){
                int px=(x+4)*scale,py=(y+4)*scale;
                for(int j=0;j<scale;j++)Arrays.fill(pixels,(py+j)*side+px,(py+j)*side+px+scale,0xff000000);
            }
            return pixels;
        }
    }
    public Verified verify(String token)throws IOException{
        return verifyInternal(token,null,0,null);
    }
    /** Only the exact authenticated replacement response can wait for a one-second
     * monotonic fixture-clock boundary; verification never accepts a future token. */
    Verified verifyReplacement(String token,String badge,long revision,BooleanSupplier active)throws IOException{
        if(badge==null||revision<1||active==null)throw new IOException("Exact replacement required");
        return verifyInternal(token,badge,revision,active);
    }
    private Verified verifyInternal(String token,String expectedBadge,long expectedRevision,BooleanSupplier active)throws IOException{
        try{
            if(token==null||token.length()>2048||!token.matches("[A-Za-z0-9_.-]+"))throw new IOException("Invalid badge");
            String[] parts=token.split("\\.",-1);if(parts.length!=3||!"LFCB1".equals(parts[0]))throw new IOException("Invalid badge");
            byte[] body=unb64(parts[1]);byte[] sig=unb64(parts[2]);if(sig.length!=64)throw new IOException("Invalid badge signature");
            Signature verifier=Signature.getInstance("Ed25519");verifier.initVerify(key);verifier.update(DOMAIN);verifier.update(body);
            if(!verifier.verify(sig))throw new IOException("Invalid badge signature");
            Object parsed=Json.parse(body);if(!(parsed instanceof Map))throw new IOException("Invalid badge body");Map<?,?> row=(Map<?,?>)parsed;
            if(!row.keySet().equals(FIELDS)||!"test".equals(row.get("profile"))||!Long.valueOf(1).equals(row.get("version"))||
                !org.equals(row.get("org_id"))||!event.equals(row.get("event_id"))||!keyId.equals(row.get("key_id")))throw new IOException("Invalid badge scope");
            String badge=RegistrationTransport.id((String)row.get("badge_id"));RegistrationTransport.id((String)row.get("credential_id"));
            long issued=Instant.parse((String)row.get("issued_at")).getEpochSecond(),expires=Instant.parse((String)row.get("expires_at")).getEpochSecond();
            long revision=(Long)row.get("revision"),current=now.getAsLong();
            if(revision<1||revision>10000||expires<=current||expires<=issued)throw new IOException("Badge expired or outside validity");
            if(expectedBadge!=null&&(!expectedBadge.equals(badge)||revision!=expectedRevision||!active.getAsBoolean()))
                throw new IOException("Signed replacement mismatch or inactive workspace");
            if(issued>current){
                // Never wait on generic/cached/attendee credentials, malformed or
                // mismatched receipts, or a credential further than one second ahead.
                if(active==null||current==Long.MAX_VALUE||issued!=current+1)throw new IOException("Badge expired or outside validity");
                long begin=System.nanoTime();
                while(issued>current){
                    if(!active.getAsBoolean()||System.nanoTime()-begin>=1_250_000_000L)
                        throw new IOException("Badge clock boundary unavailable");
                    try{Thread.sleep(20);}catch(InterruptedException interrupted){
                        Thread.currentThread().interrupt();throw new IOException("Badge verification interrupted");
                    }
                    if(System.nanoTime()-begin>=1_250_000_000L)throw new IOException("Badge clock boundary unavailable");
                    long observed=now.getAsLong();
                    if(observed<current)throw new IOException("Badge clock moved backwards");
                    current=observed;
                }
            }
            if(issued>current||expires<=current||active!=null&&!active.getAsBoolean())
                throw new IOException("Badge expired or outside validity");
            return new Verified(badge,expires,revision,current,QrCode.encodeBinary(token.getBytes(StandardCharsets.US_ASCII),QrCode.Ecc.MEDIUM));
        }catch(IOException expected){throw expected;}catch(Exception invalid){throw new IOException("Badge signature or format unavailable");}
    }
}
