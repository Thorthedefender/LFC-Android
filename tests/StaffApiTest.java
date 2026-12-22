package lfc.android;

import lfc.android.api.StaffClient;
import lfc.android.api.StaffQueue;
import lfc.android.api.StaffQueueStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** Actual independent Staff19 and Reg19 native TLS gateway and encrypted pending queue workflow. */
public final class StaffApiTest {
    private static String id(){return UUID.randomUUID().toString();}
    private static void check(boolean yes){if(!yes)throw new AssertionError("Staff integration invariant");}
    private static String read(String p)throws Exception{return new String(Files.readAllBytes(Paths.get(p)),java.nio.charset.StandardCharsets.US_ASCII);}
    public static void main(String[] args)throws Exception{
        String ca=Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[4]))),
               staff=read(args[5]),reg=read(args[6]),otherStaff=read(args[7]),otherReg=read(args[8]),legacy=read(args[9]),badge1=read(args[10]),badge2=read(args[11]);
        Path root=Paths.get(args[12]);
        try(StaffClient client=new StaffClient(args[0],args[1],args[2],args[3],ca);
            StaffClient other=new StaffClient(args[0],args[1],args[2],args[3],ca)){
            try{client.connect(legacy,reg);throw new AssertionError("Legacy proof accepted");}catch(IOException expected){}
            client.connect(staff,otherReg);
            String device=id();
            try{client.enroll(device);throw new AssertionError("Mismatched actor accepted");}catch(IOException expected){}
            client.connect(staff,reg);check(client.connected());
            check(Boolean.TRUE.equals(client.session().get("staff_mfa")));
            java.util.List<?> shifts=(java.util.List<?>)client.shifts().get("items");check(shifts.size()==1);
            String shift=(String)((Map<?,?>)shifts.get(0)).get("id");
            Map<String,Object> application=client.applyShift(shift);check("pending".equals(application.get("state")));check(application.equals(client.applyShift(shift)));
            String operation=id(),scan=id();
            Map<String,Object> first=client.checkIn(scan,operation,badge1);
            check("responded".equals(first.get("delivery")));
            check("confirmed".equals(((Map<?,?>)first.get("result")).get("status")));
            check(first.equals(client.checkIn(scan,operation,badge1)));
            check("already-confirmed".equals(((Map<?,?>)client.checkIn(id(),id(),badge1).get("result")).get("status")));
            check("enrolled".equals(client.enroll(device).get("state")));
            Map<String,Object> projection=client.lease(device,300);
            AtomicLong now=new AtomicLong(1800000000L);
            LongSupplier clock=new LongSupplier(){public long getAsLong(){return now.get();}};
            KeyGenerator gen=KeyGenerator.getInstance("AES");gen.init(256);SecretKey key=gen.generateKey();
            Path path=root.resolve("queue.lfc");
            StaffQueueStore storage=new StaffQueueStore(path,key,client.actor(),args[2],args[3],device);
            StaffQueue q=StaffQueue.create(storage,client,device,clock,projection);
            check(q.scanEnabled()&&q.pending()==0);
            now.set(1800000300L);try{q.scan(badge2);throw new AssertionError("Expired lease allowed scan");}catch(IOException expected){}
            now.set(1800000000L);
            try{q.scan(badge1);throw new AssertionError("Already admitted credential queued");}catch(IOException expected){}
            Map<String,Object> op=q.scan(badge2);check(q.pending()==1&&q.total()==1);
            check(op.get("id").equals(q.scan(badge2).get("id")));
            byte[] bytes=Files.readAllBytes(path);
            check(!new String(bytes,java.nio.charset.StandardCharsets.ISO_8859_1).contains(badge2));
            byte[] damaged=bytes.clone();damaged[damaged.length-1]^=1;Files.write(path,damaged);
            try{StaffQueue.reopen(storage,client,device,clock);throw new AssertionError("Tampered queue accepted");}catch(IOException expected){}
            Files.write(path,bytes);
            other.connect(otherStaff,otherReg);
            try{StaffQueue.reopen(new StaffQueueStore(path,key,other.actor(),args[2],args[3],device),other,device,clock);throw new AssertionError("Cross-actor queue accepted");}catch(IOException expected){}
            // Provider commits, client loses acknowledgement. Persisted op remains pending.
            @SuppressWarnings("unchecked") Map<String,Object> lease=(Map<String,Object>)projection.get("lease");
            check("confirmed".equals(client.sync(device,lease,op).get("status")));
            q=StaffQueue.reopen(storage,client,device,clock);check(q.pending()==1&&!q.scanEnabled());
            try{q.discardSettled();throw new AssertionError("Pending operation discarded");}catch(IOException expected){}
            check(q.reconcile(client)==0&&q.confirmed()==1);
            q=StaffQueue.reopen(storage,client,device,clock);check(q.confirmed()==1&&q.pending()==0);
            check("revoked".equals(client.revoke(device).get("state")));
            q.disableScans();q.discardSettled();check(!storage.exists());
        }
        System.out.println("Actual Android staff TLS paired proofs, scan, duplicate, native enrollment, encrypted pending queue, tamper/actor denial, lost-ack reconciliation and revoke passed.");
    }
}
