package lfc.android.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.LongSupplier;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** A single, transient encrypted test badge for an active verified screen. No persistent offline admission. */
public final class BadgeCache implements AutoCloseable {
    private final SecretKey key;private final BadgeDisplay verifier;private final LongSupplier monotonic;
    private byte[] encrypted,iv;private long expiresAt;
    public BadgeCache(SecretKey key,BadgeDisplay verifier,LongSupplier monotonic){
        this.key=Objects.requireNonNull(key);this.verifier=Objects.requireNonNull(verifier);this.monotonic=Objects.requireNonNull(monotonic);
    }
    public BadgeDisplay.Verified store(String credential)throws IOException{
        clear();BadgeDisplay.Verified badge=verifier.verify(credential);
        byte[] raw=credential.getBytes(StandardCharsets.US_ASCII);
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key);
            byte[] aad="lfc-android-test-badge-cache-v1".getBytes(StandardCharsets.US_ASCII);cipher.updateAAD(aad);
            iv=cipher.getIV();encrypted=cipher.doFinal(raw);expiresAt=Math.addExact(monotonic.getAsLong(),badge.validForMillis);
            return badge;
        }catch(Exception failure){clear();throw new IOException("Encrypted badge cache unavailable");}
        finally{Arrays.fill(raw,(byte)0);}
    }
    public BadgeDisplay.Verified offline()throws IOException{
        if(encrypted==null||monotonic.getAsLong()>=expiresAt){clear();throw new IOException("Offline advisory badge expired");}
        byte[] raw=null;
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,iv));
            cipher.updateAAD("lfc-android-test-badge-cache-v1".getBytes(StandardCharsets.US_ASCII));raw=cipher.doFinal(encrypted);
            return verifier.verify(new String(raw,StandardCharsets.US_ASCII));
        }catch(Exception unavailable){clear();throw new IOException("Offline advisory badge unavailable");}
        finally{if(raw!=null)Arrays.fill(raw,(byte)0);}
    }
    public long remainingMillis(){return encrypted==null?0:Math.max(0L,expiresAt-monotonic.getAsLong());}
    public void clear(){if(encrypted!=null)Arrays.fill(encrypted,(byte)0);if(iv!=null)Arrays.fill(iv,(byte)0);encrypted=null;iv=null;expiresAt=0;}
    @Override public void close(){clear();}
}
