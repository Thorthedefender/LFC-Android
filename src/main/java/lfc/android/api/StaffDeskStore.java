package lfc.android.api;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.SecretKey;

/**
 * Single encrypted test-replacement journal, independent of the admission queue.
 * Contains only badge/operation/request IDs and last observed revision, never
 * attendee names, proof tokens, or badge credentials.
 */
public final class StaffDeskStore {
    private final StaffQueueStore encrypted;
    private final Path directory;
    public StaffDeskStore(Path file,SecretKey key,String actor,String org,String event,String device)throws IOException{
        encrypted=new StaffQueueStore(file,key,actor,org,event,device,"staff-badge-replacement/v1");directory=file.toAbsolutePath().getParent();
    }
    static final class Record {
        final String badge,request,operation;
        final long revision;
        Record(String badge,long revision,String request,String operation)throws IOException{
            this.badge=id(badge);this.request=id(request);this.operation=id(operation);
            if(revision<1||revision>10000)throw new IOException("Invalid replacement revision");this.revision=revision;
        }
        static Record read(Map<String,Object> row)throws IOException{
            if(!row.keySet().equals(new HashSet<>(Arrays.asList("badge_id","prior_revision","request_id","operation_id")))||
                    !(row.get("prior_revision") instanceof Long))throw new IOException("Invalid replacement journal");
            return new Record(row.get("badge_id"),(Long)row.get("prior_revision"),row.get("request_id"),row.get("operation_id"));
        }
        private Record(Object badge,long revision,Object request,Object operation)throws IOException{this(id(badge),revision,id(request),id(operation));}
        private static String id(Object value)throws IOException{
            if(!(value instanceof String)||!((String)value).matches("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}"))
                throw new IOException("Invalid replacement identifier");
            return (String)value;
        }
        Map<String,Object> data(){
            Map<String,Object> row=new LinkedHashMap<>();row.put("badge_id",badge);row.put("prior_revision",revision);row.put("request_id",request);row.put("operation_id",operation);return row;
        }
        boolean matches(Record other){return other!=null&&data().equals(other.data());}
    }
    synchronized Record read()throws IOException{return encrypted.exists()?Record.read(encrypted.read()):null;}
    synchronized void ensure(Record pending)throws IOException{
        Record prior=read();
        if(prior!=null){if(!prior.matches(pending))throw new IOException("Pending replacement journal conflict");syncDirectory();return;}
        encrypted.write(pending.data());syncDirectory();
        if(!pending.matches(read()))throw new IOException("Replacement persistence not confirmed");
    }
    private void syncDirectory()throws IOException{
        // The owning operation must not be sent if the local recovery pointer
        // cannot be made durable. No filesystem-specific insecure fallback.
        try(java.nio.channels.FileChannel dir=java.nio.channels.FileChannel.open(directory,java.nio.file.StandardOpenOption.READ)){dir.force(true);}
        catch(RuntimeException failure){throw new IOException("Replacement directory sync unavailable");}
    }
    synchronized void settled(Record pending)throws IOException{
        if(!pending.matches(read()))throw new IOException("Replacement journal mismatch");
        encrypted.remove();syncDirectory();
        if(encrypted.exists())throw new IOException("Replacement journal not settled");
    }
}
