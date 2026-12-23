package lfc.android.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/** Synthetic signed receipt; generic display remains strictly non-waiting. */
public final class ReplacementClockBoundaryTest {
    private static String id(){return UUID.randomUUID().toString();}
    private static String encoded(byte[] value){return Base64.getUrlEncoder().withoutPadding().encodeToString(value);}
    private static String stamp(long epoch){return Instant.ofEpochSecond(epoch).toString();}
    private static String token(KeyPair key,String org,String event,String badge,String keyId,long revision,long issued,long expires)throws Exception{
        String body="{\"profile\":\"test\",\"version\":1,\"badge_id\":\""+badge+"\",\"credential_id\":\""+id()+
            "\",\"org_id\":\""+org+"\",\"event_id\":\""+event+"\",\"revision\":"+revision+
            ",\"issued_at\":\""+stamp(issued)+"\",\"expires_at\":\""+stamp(expires)+"\",\"key_id\":\""+keyId+"\"}";
        byte[] raw=body.getBytes(StandardCharsets.US_ASCII);
        Signature signature=Signature.getInstance("Ed25519");signature.initSign(key.getPrivate());
        signature.update("LFC-Reg/test-badge/v1\0".getBytes(StandardCharsets.US_ASCII));signature.update(raw);
        return "LFCB1."+encoded(raw)+"."+encoded(signature.sign());
    }
    private static Map<String,Object> receipt(String badge,long revision,String credential){
        return Map.of("delivery","responded","result",Map.of("badge_id",badge,"revision",revision,"credential",credential));
    }
    private interface Action{void run()throws Exception;}
    private static void denied(Action action)throws Exception{try{action.run();throw new AssertionError("Unsafe credential accepted");}catch(IOException expected){}}
    public static void main(String[] args)throws Exception{
        KeyPair pair=KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        byte[] der=pair.getPublic().getEncoded(),raw=Arrays.copyOfRange(der,der.length-32,der.length);
        StringBuilder hash=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(raw))hash.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
        String org=id(),event=id(),badge=id(),key=hash.toString();long epoch=1800000000;
        String just=token(pair,org,event,badge,key,2,epoch+1,epoch+20);
        AtomicInteger samples=new AtomicInteger();LongSupplier catchup=()->samples.incrementAndGet()==1?epoch:epoch+1;
        BadgeDisplay verifier=new BadgeDisplay(org,event,raw,catchup);
        BadgeDisplay.Verified found=StaffDesk.parseReplacement(receipt(badge,2,just),badge,1,verifier,()->true);
        if(samples.get()<2||found.revision!=2||!found.badgeId.equals(badge)||found.validForMillis!=19000)throw new AssertionError("Strict clock catchup missing");
        AtomicInteger generic=new AtomicInteger();BadgeDisplay strict=new BadgeDisplay(org,event,raw,()->{generic.incrementAndGet();return epoch;});
        denied(()->strict.verify(just));if(generic.get()!=1)throw new AssertionError("Generic verification waited");
        AtomicLong futureCalls=new AtomicLong();BadgeDisplay far=new BadgeDisplay(org,event,raw,()->{futureCalls.incrementAndGet();return epoch;});
        String future=token(pair,org,event,badge,key,2,epoch+2,epoch+20);
        denied(()->StaffDesk.parseReplacement(receipt(badge,2,future),badge,1,far,()->true));if(futureCalls.get()!=1)throw new AssertionError("Far future waited");
        String expired=token(pair,org,event,badge,key,2,epoch-20,epoch);
        denied(()->StaffDesk.parseReplacement(receipt(badge,2,expired),badge,1,strict,()->true));
        String foreign=token(pair,org,id(),badge,key,2,epoch+1,epoch+20);
        int scopeBefore=generic.get();denied(()->StaffDesk.parseReplacement(receipt(badge,2,foreign),badge,1,strict,()->true));
        if(generic.get()!=scopeBefore)throw new AssertionError("Wrong signed scope reached clock");
        AtomicInteger expiredOnCatchup=new AtomicInteger();BadgeDisplay overshot=new BadgeDisplay(org,event,raw,()->expiredOnCatchup.incrementAndGet()==1?epoch:epoch+20);
        denied(()->StaffDesk.parseReplacement(receipt(badge,2,just),badge,1,overshot,()->true));
        String wrongBadge=token(pair,org,event,id(),key,2,epoch+1,epoch+20);
        int before=generic.get();denied(()->StaffDesk.parseReplacement(receipt(badge,2,wrongBadge),badge,1,strict,()->true));
        if(generic.get()!=before+1)throw new AssertionError("Mismatched signed badge waited");
        String wrongRevision=token(pair,org,event,badge,key,3,epoch+1,epoch+20);
        denied(()->StaffDesk.parseReplacement(receipt(badge,2,wrongRevision),badge,1,strict,()->true));
        String[] parts=just.split("\\.");byte[] bad=Base64.getUrlDecoder().decode(parts[2]);bad[0]^=1;
        String tampered=parts[0]+"."+parts[1]+"."+encoded(bad);
        before=generic.get();denied(()->StaffDesk.parseReplacement(receipt(badge,2,tampered),badge,1,strict,()->true));
        if(generic.get()!=before)throw new AssertionError("Invalid signature reached clock");
        AtomicInteger activeCalls=new AtomicInteger();denied(()->StaffDesk.parseReplacement(receipt(badge,2,just),badge,1,strict,()->activeCalls.incrementAndGet()==1));
        AtomicInteger rollback=new AtomicInteger();BadgeDisplay backwards=new BadgeDisplay(org,event,raw,()->rollback.incrementAndGet()==1?epoch:epoch-1);
        denied(()->StaffDesk.parseReplacement(receipt(badge,2,just),badge,1,backwards,()->true));
        // A clock that never catches up cannot permit even a valid signature.
        denied(()->StaffDesk.parseReplacement(receipt(badge,2,just),badge,1,strict,()->true));
        System.out.println("Signed exact replacement clock-boundary retry, strict generic/future/expired/signature/scope/revision/inactive/rollback/timeout denial passed.");
    }
}
