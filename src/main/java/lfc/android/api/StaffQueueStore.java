package lfc.android.api;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Encrypted per-actor/event/device test queue file; OS adapter supplies nonexportable key in native build. */
public final class StaffQueueStore {
    private static final int LIMIT=262144;
    private final Path file;
    private final SecretKey key;
    private final byte[] aad;
    public StaffQueueStore(Path file,SecretKey key,String actor,String org,String event,String device)throws IOException{
        this(file,key,actor,org,event,device,"staff-pending/v1");
    }
    StaffQueueStore(Path file,SecretKey key,String actor,String org,String event,String device,String purpose)throws IOException{
        if(!"staff-pending/v1".equals(purpose)&&!"staff-badge-replacement/v1".equals(purpose))throw new IOException("Invalid encrypted store domain");
        this.file=file.toAbsolutePath();this.key=java.util.Objects.requireNonNull(key);
        aad=("LFC-Android/"+purpose+"|"+RegistrationTransport.id(actor)+"|"+RegistrationTransport.id(org)+"|"+RegistrationTransport.id(event)+"|"+RegistrationTransport.id(device)).getBytes(StandardCharsets.US_ASCII);
        if(Files.isSymbolicLink(this.file)||Files.isSymbolicLink(this.file.getParent())||!Files.isDirectory(this.file.getParent(),LinkOption.NOFOLLOW_LINKS))throw new IOException("Queue path unavailable");
    }
    public boolean exists(){return Files.exists(file,LinkOption.NOFOLLOW_LINKS);}
    @SuppressWarnings("unchecked") public Map<String,Object> read()throws IOException{
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>LIMIT+32)throw new IOException("Queue unavailable");
        byte[] raw,clear=null;
        try(java.nio.channels.SeekableByteChannel channel=Files.newByteChannel(file,java.nio.file.StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS);
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
            ByteBuffer buffer=ByteBuffer.allocate(4096);int count;
            while((count=channel.read(buffer))!=-1){if(count==0)continue;if(out.size()+count>LIMIT+32)throw new IOException("Queue exceeds limit");out.write(buffer.array(),0,count);buffer.clear();}
            raw=out.toByteArray();
        }
        try{
            if(raw.length<29||raw.length>LIMIT+32||raw[0]!=1)throw new IOException("Invalid queue envelope");
            byte[] nonce=Arrays.copyOfRange(raw,1,13);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,nonce));cipher.updateAAD(aad);
            clear=cipher.doFinal(raw,13,raw.length-13);Object value=Json.parse(clear);if(!(value instanceof Map))throw new IOException("Invalid queue records");
            return (Map<String,Object>)value;
        }catch(Exception failure){throw new IOException("Encrypted scoped queue unavailable");}
        finally{if(clear!=null)Arrays.fill(clear,(byte)0);}
    }
    public void write(Map<String,Object> value)throws IOException{
        if(Files.isSymbolicLink(file))throw new IOException("Invalid queue path");
        byte[] clear=CanonicalRequest.encode(value,LIMIT);
        Path temporary=null;
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key);cipher.updateAAD(aad);
            byte[] nonce=cipher.getIV();if(nonce.length!=12)throw new IOException("Invalid queue nonce");
            byte[] body=cipher.doFinal(clear);byte[] sealed=ByteBuffer.allocate(1+nonce.length+body.length).put((byte)1).put(nonce).put(body).array();
            temporary=Files.createTempFile(file.getParent(),".staff-queue-",".new");
            try(FileOutputStream out=new FileOutputStream(temporary.toFile())){out.write(sealed);out.getFD().sync();}
            Files.move(temporary,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);temporary=null;
        }catch(Exception unavailable){throw new IOException("Encrypted queue persistence unavailable");}
        finally{Arrays.fill(clear,(byte)0);if(temporary!=null)Files.deleteIfExists(temporary);}
    }
    void remove()throws IOException{if(Files.isSymbolicLink(file))throw new IOException("Invalid queue path");Files.deleteIfExists(file);}
}
