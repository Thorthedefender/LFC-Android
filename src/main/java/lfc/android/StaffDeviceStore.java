package lfc.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.UUID;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import lfc.android.api.StaffClient;
import lfc.android.api.StaffQueueStore;
import lfc.android.api.StaffDeskStore;

/** Device-local test ID and per-actor/event/device non-exportable AndroidKeyStore queue key. */
final class StaffDeviceStore {
    final String device;
    final StaffQueueStore queue;
    final StaffDeskStore desk;
    private static String hash(String value)throws Exception{
        byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));StringBuilder s=new StringBuilder();
        for(byte b:bytes)s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return s.toString();
    }
    StaffDeviceStore(Context context,StaffClient client)throws Exception{this(context,client,null);}
    StaffDeviceStore(Context context,StaffClient client,String selected)throws Exception{
        String scope=hash(client.org()+"|"+client.event()+(selected==null?"":"|"+selected));
        SharedPreferences prefs=context.getSharedPreferences("lfc-staff-test-device",Context.MODE_PRIVATE);
        String found=prefs.getString(scope,null);
        if(found==null){found=selected==null?UUID.randomUUID().toString():selected;if(!prefs.edit().putString(scope,found).commit())throw new IllegalStateException("Device ID unavailable");}
        UUID.fromString(found);if(selected!=null&&!selected.equals(found))throw new IllegalStateException("Profile device mismatch; preserve pending queue");device=found;
        String name=hash(client.actor()+"|"+client.org()+"|"+client.event()+"|"+device);
        Path dir=context.getFilesDir().toPath().resolve("staff-test-pending");Files.createDirectories(dir);
        Path path=dir.resolve(name+".lfc");
        KeyStore keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);
        String alias="lfc-staff-pending-test-"+name;
        if(!keys.containsAlias(alias)){
            if(Files.exists(path))throw new IllegalStateException("Queue key unavailable; do not overwrite pending operations");
            KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).setRandomizedEncryptionRequired(true).build());
            generator.generateKey();
        }
        SecretKey key=(SecretKey)keys.getKey(alias,null);
        queue=new StaffQueueStore(path,key,client.actor(),client.org(),client.event(),device);
        StaffDeskStore recovery=null;
        try{
            Path journalPath=dir.resolve(name+".replacement.lfc");
            String journalAlias="lfc-staff-replacement-test-"+name;
            if(!keys.containsAlias(journalAlias)){
                if(Files.exists(journalPath))throw new IllegalStateException("Replacement key unavailable; preserve journal");
                KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
                generator.init(new KeyGenParameterSpec.Builder(journalAlias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).setRandomizedEncryptionRequired(true).build());
                generator.generateKey();
            }
            recovery=new StaffDeskStore(journalPath,(SecretKey)keys.getKey(journalAlias,null),client.actor(),client.org(),client.event(),device);
        }catch(Exception unavailable){/* No replacement unless its separate encrypted journal is available. */}
        desk=recovery;
    }
}
