package lfc.android;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.KeyStore;
import java.util.UUID;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** One active screen only; non-exportable AndroidKeyStore AES key, deleted on logout. */
final class AndroidBadgeKey implements AutoCloseable {
    private final String alias="lfc-attendee-test-"+UUID.randomUUID();
    private final KeyStore store; private final SecretKey key;
    AndroidBadgeKey()throws Exception{
        store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true).build());
        try{key=generator.generateKey();}catch(Exception e){store.deleteEntry(alias);throw e;}
    }
    SecretKey secret(){return key;}
    @Override public void close(){try{store.deleteEntry(alias);}catch(Exception ignored){}}
}
