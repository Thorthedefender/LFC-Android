package lfc.android.api;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.LinkOption;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Public advisory cache. Checksum detects corruption, not authority or a signature. */
public final class PublicScheduleCache {
    private static final int MAGIC=0x4c464331,MAX=262144;
    private final Path directory;

    public static final class Snapshot {
        public final PublicSchedule schedule;
        public final long fetchedAt;
        public final boolean cached;
        private Snapshot(PublicSchedule schedule,long fetchedAt,boolean cached){this.schedule=schedule;this.fetchedAt=fetchedAt;this.cached=cached;}
    }

    public PublicScheduleCache(Path privateDirectory) throws IOException {
        directory=privateDirectory.toAbsolutePath();
        Files.createDirectories(directory);
        if(!Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid app cache directory");
    }

    private Path path(String event){return directory.resolve(PublicSchedule.id(event)+".schedule");}
    private static byte[] digest(byte[] raw){
        try{return MessageDigest.getInstance("SHA-256").digest(raw);}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }

    public Snapshot save(String event,byte[] verifiedRaw,long now) throws IOException {
        if(now<1||verifiedRaw.length>MAX)throw new IOException("Invalid cache");
        PublicSchedule view=PublicSchedule.fromBytes(verifiedRaw,event);
        Path target=path(event),temp=Files.createTempFile(directory,"schedule-",".tmp");
        try{
            try(DataOutputStream out=new DataOutputStream(Files.newOutputStream(temp))){
                out.writeInt(MAGIC);out.writeLong(now);out.writeUTF(event);out.writeInt(verifiedRaw.length);out.write(digest(verifiedRaw));out.write(verifiedRaw);
            }
            Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(temp);}
        return new Snapshot(view,now,false);
    }

    public Snapshot load(String event,long now) throws IOException {
        Path p=path(event);if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.size(p)>MAX+128)throw new IOException("Cache unavailable");
        try(DataInputStream in=new DataInputStream(Files.newInputStream(p))){
            if(in.readInt()!=MAGIC)throw new IOException("Invalid cache");
            long fetched=in.readLong();
            if(fetched<1||now<fetched||now-fetched>86400||!event.equals(in.readUTF()))throw new IOException("Expired/unbound cache");
            int n=in.readInt();if(n<1||n>MAX)throw new IOException("Invalid cache size");
            byte[] hash=new byte[32],data=new byte[n];in.readFully(hash);in.readFully(data);
            if(in.read()!=-1||!MessageDigest.isEqual(hash,digest(data)))throw new IOException("Corrupt cache");
            return new Snapshot(PublicSchedule.fromBytes(data,event),fetched,true);
        }
    }

    public Snapshot refresh(PublicTransport transport,String event,long now) throws IOException {
        try{return save(event,transport.getBytes("/public/v1/events/"+PublicSchedule.id(event)+"/program"),now);}
        catch(IOException|IllegalArgumentException failed){
            // Never indicate fresh authority on an offline snapshot.
            return load(event,now);
        }
    }
}
