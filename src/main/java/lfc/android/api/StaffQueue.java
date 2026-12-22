package lfc.android.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Minimal Reg-projected Android enrollment and pending-only queue, no credential persisted. */
public final class StaffQueue {
    private static final String ACTION="reg.badge.checkin";
    private static final Set<String> LEASE_KEYS=new HashSet<>(Arrays.asList("id","scope","issued_at","expires_at","actions"));
    private static final Set<String> SCOPE_KEYS=new HashSet<>(Arrays.asList("device_id","actor_id","organization_id","event_id"));
    private static final Set<String> OP_KEYS=new HashSet<>(Arrays.asList("id","resource_id","action","expected_revision","created_at","status","result_revision","result_code"));
    private static final Set<String> ROW_KEYS=new HashSet<>(Arrays.asList("badge_id","revision","token_sha256"));
    private final StaffQueueStore storage;
    private final String actor,org,event,device;
    private final LongSupplier clock;
    private final Map<String,Object> lease;
    private final List<Map<String,Object>> dataset;
    private final List<Map<String,Object>> operations;
    private boolean scanEnabled;

    private StaffQueue(StaffQueueStore storage,String actor,String org,String event,String device,LongSupplier clock,Map<String,Object> record,boolean fresh)throws IOException{
        this.storage=storage;this.actor=RegistrationTransport.id(actor);this.org=RegistrationTransport.id(org);this.event=RegistrationTransport.id(event);this.device=RegistrationTransport.id(device);this.clock=clock;
        exact(record,"lease","badges","operations");
        lease=object(record.get("lease"));validateLease();
        dataset=rows(record.get("badges"),256);operations=rows(record.get("operations"),256);
        Set<String> hashes=new HashSet<>(),ids=new HashSet<>(),opIds=new HashSet<>(),resources=new HashSet<>();
        for(Map<String,Object> row:dataset){
            if(!row.keySet().equals(ROW_KEYS)||!hashes.add(string(row,"token_sha256","[0-9a-f]{64}"))||!ids.add(id(row,"badge_id")))throw bad();
            number(row,"revision");
        }
        for(Map<String,Object> op:operations){
            if(!op.keySet().equals(OP_KEYS)||!opIds.add(id(op,"id"))||!resources.add(id(op,"resource_id"))||!ids.contains(id(op,"resource_id"))||!ACTION.equals(op.get("action")))throw bad();
            long rev=number(op,"expected_revision");boolean matching=false;for(Map<String,Object> row:dataset)if(row.get("badge_id").equals(op.get("resource_id"))&&number(row,"revision")==rev)matching=true;if(!matching)throw bad();long creation=number(op,"created_at");if(creation<number(lease,"issued_at")||creation>=number(lease,"expires_at"))throw bad();
            String state=string(op,"status","pending|confirmed|conflict|rejected");
            if("pending".equals(state)){if(op.get("result_revision")!=null||op.get("result_code")!=null)throw bad();}
            else validateResult(state,op.get("result_code"),op.get("result_revision"));
        }
        scanEnabled=fresh&&active();
    }
    public static StaffQueue create(StaffQueueStore storage,StaffClient client,String device,LongSupplier clock,Map<String,Object> projection)throws IOException{
        if(storage.exists())throw new IOException("Existing pending dataset: reopen and reconcile instead");
        exact(projection,"lease","badges");
        Map<String,Object> data=fields("lease",projection.get("lease"),"badges",projection.get("badges"),"operations",new ArrayList<Object>());
        StaffQueue q=new StaffQueue(storage,client.actor(),client.org(),client.event(),device,clock,data,true);
        if(!q.active())throw new IOException("Lease not active");q.save();return q;
    }
    public static StaffQueue reopen(StaffQueueStore storage,StaffClient client,String device,LongSupplier clock)throws IOException{
        return new StaffQueue(storage,client.actor(),client.org(),client.event(),device,clock,storage.read(),false);
    }
    private void validateLease()throws IOException{
        if(!lease.keySet().equals(LEASE_KEYS))throw bad();id(lease,"id");Map<String,Object> scope=object(lease.get("scope"));
        if(!scope.keySet().equals(SCOPE_KEYS)||!device.equals(scope.get("device_id"))||!actor.equals(scope.get("actor_id"))||
           !org.equals(scope.get("organization_id"))||!event.equals(scope.get("event_id"))||!Arrays.asList(ACTION).equals(lease.get("actions")))throw bad();
        long issue=number(lease,"issued_at"),expiry=number(lease,"expires_at");if(expiry<=issue||expiry-issue>28800)throw bad();
    }
    private boolean active()throws IOException{long now=clock.getAsLong();return number(lease,"issued_at")<=now&&now<number(lease,"expires_at");}
    public boolean scanEnabled()throws IOException{return scanEnabled&&active();}
    public int pending(){int n=0;for(Map<String,Object> op:operations)if("pending".equals(op.get("status")))n++;return n;}
    public int confirmed(){int n=0;for(Map<String,Object> op:operations)if("confirmed".equals(op.get("status")))n++;return n;}
    public int total(){return operations.size();}
    public Map<String,Object> scan(String credential)throws IOException{
        if(!scanEnabled()||credential==null||credential.isEmpty()||credential.length()>2048||!credential.matches("[A-Za-z0-9_.-]+"))throw new IOException("No active authorized offline lease or invalid test credential");
        String fingerprint=sha(credential);
        for(Map<String,Object> row:dataset)if(fingerprint.equals(row.get("token_sha256"))){
            String badge=id(row,"badge_id");
            for(Map<String,Object> op:operations)if(badge.equals(op.get("resource_id")))return new LinkedHashMap<>(op);
            if(operations.size()>=256)throw new IOException("Queue limit reached");
            long now=clock.getAsLong();if(now<number(lease,"issued_at")||now>=number(lease,"expires_at"))throw new IOException("Lease expired");
            Map<String,Object> op=fields("id",UUID.randomUUID().toString(),"resource_id",badge,"action",ACTION,"expected_revision",number(row,"revision"),
                "created_at",now,"status","pending","result_revision",null,"result_code",null);
            operations.add(op);try{save();}catch(IOException e){operations.remove(operations.size()-1);throw e;}
            return new LinkedHashMap<>(op);
        }
        throw new IOException("Credential absent from enrolled dataset; online verification required");
    }
    /** Reconcile exact persisted operation IDs. Unknown outcomes remain pending. */
    public int reconcile(StaffClient client)throws IOException{
        if(!actor.equals(client.actor())||!org.equals(client.org())||!event.equals(client.event()))throw bad();
        int attempted=0;
        for(Map<String,Object> op:operations){
            if(!"pending".equals(op.get("status")))continue;
            if(attempted++>=16)break;
            Map<String,Object> ack=client.sync(device,lease,op);
            exact(ack,"operation_id","status","code","revision");
            if(!op.get("id").equals(ack.get("operation_id")))throw bad();
            String state=string(ack,"status","confirmed|conflict|rejected");
            validateResult(state,ack.get("code"),ack.get("revision"));
            op.put("status",state);op.put("result_code",ack.get("code"));op.put("result_revision",ack.get("revision"));
            try{save();}catch(IOException e){op.put("status","pending");op.put("result_code",null);op.put("result_revision",null);throw e;}
        }
        return pending();
    }
    public void disableScans(){scanEnabled=false;}
    public void discardSettled()throws IOException{if(pending()!=0)throw new IOException("Pending operations must be reconciled");scanEnabled=false;storage.remove();}
    private void save()throws IOException{storage.write(fields("lease",lease,"badges",dataset,"operations",operations));}
    private static void validateResult(String state,Object code,Object revision)throws IOException{
        if(!(code instanceof String))throw bad();
        if("confirmed".equals(state)||"conflict".equals(state)){
            if(!("confirmed".equals(state)?"CONFIRMED":"REVISION_CONFLICT").equals(code)||!(revision instanceof Long)||((Long)revision)<0)throw bad();
        }else if(revision!=null||!Arrays.asList("LEASE_REVOKED","LEASE_EXPIRED","RESOURCE_DENIED","KEY_CONFLICT").contains(code))throw bad();
    }
    private static String sha(String value)throws IOException{
        try{byte[] hash=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));StringBuilder s=new StringBuilder();for(byte b:hash)s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return s.toString();}
        catch(Exception failure){throw new IOException("Fingerprint unavailable");}
    }
    private static IOException bad(){return new IOException("Invalid scoped queue data");}
    private static void exact(Map<?,?> row,String... fields)throws IOException{if(row==null||!row.keySet().equals(new HashSet<>(Arrays.asList(fields))))throw bad();}
    @SuppressWarnings("unchecked") private static Map<String,Object> object(Object value)throws IOException{if(!(value instanceof Map))throw bad();return new LinkedHashMap<>((Map<String,Object>)value);}
    private static List<Map<String,Object>> rows(Object value,int limit)throws IOException{
        if(!(value instanceof List)||((List<?>)value).size()>limit)throw bad();List<Map<String,Object>> out=new ArrayList<>();
        for(Object row:(List<?>)value)out.add(object(row));return out;
    }
    private static String string(Map<?,?> m,String key,String pattern)throws IOException{Object v=m.get(key);if(!(v instanceof String)||!((String)v).matches(pattern))throw bad();return (String)v;}
    private static String id(Map<?,?> m,String key)throws IOException{try{return RegistrationTransport.id((String)m.get(key));}catch(RuntimeException invalid){throw bad();}}
    private static long number(Map<?,?> row,String key)throws IOException{Object value=row.get(key);if(!(value instanceof Long)||((Long)value)<0||((Long)value)>9007199254740991L)throw bad();return (Long)value;}
    private static Map<String,Object> fields(Object... pairs){Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i<pairs.length;i+=2)m.put((String)pairs[i],pairs[i+1]);return m;}
}
