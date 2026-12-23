package lfc.android;

import lfc.android.api.StaffClient;
import lfc.android.api.StaffOperations;
import lfc.android.api.Workboard;
import lfc.android.api.StaffShifts;
import lfc.android.api.StaffDesk;
import lfc.android.api.StaffDeskStore;
import lfc.android.api.BadgeDisplay;
import lfc.android.api.CameraCredential;
import io.nayuki.qrcodegen.QrCode;
import java.nio.ByteBuffer;
import java.util.Arrays;
import lfc.android.api.StaffQueue;
import lfc.android.api.StaffQueueStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.Map;
import java.util.List;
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
    private static byte[] render(String token,int scale,int[] dimensions){
        QrCode qr=QrCode.encodeText(token,QrCode.Ecc.MEDIUM);int size=(qr.size+8)*scale;dimensions[0]=size;
        byte[] image=new byte[size*size];Arrays.fill(image,(byte)255);
        for(int y=0;y<qr.size;y++)for(int x=0;x<qr.size;x++)if(qr.getModule(x,y))
            for(int dy=0;dy<scale;dy++)for(int dx=0;dx<scale;dx++)image[((y+4)*scale+dy)*size+(x+4)*scale+dx]=0;
        return image;
    }
    private static String cameraDecode(String token,boolean rotate){
        int[] dims={0};byte[] image=render(token,5,dims);int size=dims[0],stride=(size+6)*2+13,base=11;
        ByteBuffer plane=ByteBuffer.allocate(base+(size+4)*stride);plane.position(base);
        for(int y=0;y<size;y++)for(int x=0;x<size;x++){
            byte value=rotate?image[(size-1-x)*size+y]:image[y*size+x];plane.put(base+(y+2)*stride+(x+3)*2,value);
        }
        byte[] copied=CameraCredential.copyLuma(plane,stride,2,3,2,size,size);
        String result=CameraCredential.decode(copied,size,size);check(token.equals(result));
        try{CameraCredential.copyLuma(ByteBuffer.allocate(2),stride,2,3,2,size,size);throw new AssertionError("Truncated camera frame accepted");}catch(IllegalArgumentException expected){}
        return result;
    }
    public static void main(String[] args)throws Exception{
        String ca=Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[4]))),
               staff=read(args[5]),reg=read(args[6]),otherStaff=read(args[7]),otherReg=read(args[8]),legacy=read(args[9]),badge1=read(args[10]),badge2=read(args[11]);
        // Independent decoder observes actual rendered, padded/rotated Reg-issued credentials.
        badge1=cameraDecode(badge1,false);badge2=cameraDecode(badge2,true);
        int[] dims={0};byte[] unrelated=render("https://example.invalid",5,dims);
        check(CameraCredential.decode(unrelated,dims[0],dims[0])==null);
        byte[] blank=new byte[64*64];Arrays.fill(blank,(byte)255);check(CameraCredential.decode(blank,64,64)==null);
        Path root=Paths.get(args[12]);
        try(StaffClient client=new StaffClient(args[0],args[1],args[2],args[3],ca);
            StaffClient other=new StaffClient(args[0],args[1],args[2],args[3],ca)){
            try{client.connect(legacy,reg);throw new AssertionError("Legacy proof accepted");}catch(IOException expected){}
            client.connect(staff,otherReg);
            String device=id();
            try{client.enroll(device);throw new AssertionError("Mismatched actor accepted");}catch(IOException expected){}
            client.connect(staff,reg);check(client.connected());
            check(Boolean.TRUE.equals(client.session().get("staff_mfa")));
            StaffOperations.Program program=client.program();check(program.rooms.size()==1&&program.panels.size()==1&&program.items.size()==1&&!program.limited);
            check("Synthetic room".equals(program.rooms.get(0).name)&&"published".equals(program.items.get(0).state));
            check(StaffOperations.names(program).get(program.items.get(0).application).equals("Synthetic panel"));
            StaffOperations.Vendors vendors=client.vendors();check(vendors.applications.size()==1&&!vendors.limited);
            check("Synthetic artist".equals(vendors.applications.get(0).name)&&"published".equals(vendors.applications.get(0).allocation)&&vendors.applications.get(0).feeMinor==0);
            Workboard.View board=client.workboard();check(board.tasks.size()==2&&board.announcements.size()==1&&board.inventory.size()==1&&!board.limited);
            Workboard.Task own=null,otherTask=null;
            for(Workboard.Task task:board.tasks){if(task.title.equals("Synthetic assigned task"))own=task;else if(task.title.equals("Synthetic other task"))otherTask=task;}
            check(own!=null&&otherTask!=null&&board.inventory.get(0).available==2);
            client.connect(read(args[15]),reg);
            Workboard.View scoped=client.workboard();check(scoped.tasks.size()==1&&scoped.tasks.get(0).id.equals(own.id)&&scoped.inventory.isEmpty());
            try{client.advanceTask(otherTask,"in-progress",false);throw new AssertionError("Wrong assignee accepted");}catch(IOException expected){}
            try{client.advanceTask(own,"cancelled",true);throw new AssertionError("Ungrant manager cancellation accepted");}catch(IOException expected){}
            check("in-progress".equals(client.advanceTask(own,"in-progress",false)));
            try{client.advanceTask(own,"in-progress",false);throw new AssertionError("Stale task revision accepted");}catch(IOException expected){}
            Workboard.Task started=client.workboard().tasks.get(0);check(started.revision==own.revision+1);
            check("completed".equals(client.advanceTask(started,"completed",false)));

            try{client.program();throw new AssertionError("Ungrant program accepted");}catch(IOException expected){}
            try{client.vendors();throw new AssertionError("Ungrant vendor accepted");}catch(IOException expected){}
            client.connect(staff,reg);
            check("cancelled".equals(client.advanceTask(otherTask,"cancelled",true)));
            for(String malformedBoard:new String[]{"{}","{\"event_id\":\"bad\",\"tasks\":[],\"announcements\":[],\"inventory\":[],\"truncated\":false}"}){
                try{Workboard.parse(lfc.android.api.Json.parse(malformedBoard.getBytes(java.nio.charset.StandardCharsets.UTF_8)),args[3]);throw new AssertionError("Invalid workboard accepted");}catch(IOException expected){}
            }
            for(String malformed:new String[]{"{}","{\"applications\":[],\"truncated\":1}","{\"applications\":[{}],\"truncated\":false}"}){
                try{StaffOperations.vendors(lfc.android.api.Json.parse(malformed.getBytes(java.nio.charset.StandardCharsets.UTF_8)));throw new AssertionError("Invalid vendor projection accepted");}catch(IOException expected){}
            }

            StaffShifts.View shifts=client.shiftView();check(shifts.shifts.size()==1&&!shifts.limited);
            StaffShifts.Shift selected=shifts.shifts.get(0);check(selected.name.equals("Synthetic shift")&&selected.capacity==2&&selected.detail().contains("not open places"));
            try{client.requestShift(selected,false);throw new AssertionError("Unconfirmed shift accepted");}catch(IOException expected){}
            Map<?,?> raw=(Map<?,?>)((List<?>)client.shifts().get("items")).get(0);
            Map<Object,Object> badRow=new java.util.LinkedHashMap<>(raw);badRow.put("id",id());StaffShifts.Shift wrong=StaffShifts.parse(java.util.Collections.singletonMap("items",java.util.Collections.singletonList(badRow))).shifts.get(0);
            try{client.requestShift(wrong,true);throw new AssertionError("Unknown shift accepted");}catch(IOException expected){}
            badRow=new java.util.LinkedHashMap<>(raw);badRow.put("ends_at","2027-02-30T10:00:00.000Z");
            try{StaffShifts.parse(java.util.Collections.singletonMap("items",java.util.Collections.singletonList(badRow)));throw new AssertionError("Malformed shift accepted");}catch(IOException expected){}
            java.util.concurrent.atomic.AtomicInteger checks=new java.util.concurrent.atomic.AtomicInteger();
            try{client.requestShift(selected,true,()->checks.getAndIncrement()==0);throw new AssertionError("Expired shift review dispatched");}catch(IOException expected){}
            StaffShifts.Request application=client.requestShift(selected,true);check("pending".equals(application.state));
            StaffShifts.Request replay=client.requestShift(selected,true);check(application.id.equals(replay.id)&&application.state.equals(replay.state));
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

            // Actual Reg lookup and staff-initiated replacement. Exact selected badge,
            // two stable identifiers and signature verification with the cohort issuer key.
            BadgeDisplay verifier=new BadgeDisplay(args[2],args[3],Base64.getDecoder().decode(args[14]),clock);
            BadgeDisplay.Verified oldBadge=verifier.verify(badge1);
            client.connect(staff,otherReg);
            try(StaffDesk badDesk=new StaffDesk(client,client.session(),verifier,()->true,clock)){
                try{badDesk.lookup(args[13]);throw new AssertionError("Mismatched Reg actor read lookup");}catch(IOException expected){}
            }
            client.connect(staff,reg);
            try(StaffDesk noVerifier=new StaffDesk(client,client.session(),null,()->true,clock)){
                check(noVerifier.canLookup());noVerifier.lookup(args[13]);check(!noVerifier.canReissue());
            }
            Path replacementFile=root.resolve("replacement.lfc");
            SecretKey replacementKey=gen.generateKey();
            StaffDeskStore journal=new StaffDeskStore(replacementFile,replacementKey,client.actor(),args[2],args[3],device);
            byte[] wrongDer=java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic().getEncoded();
            BadgeDisplay wrongVerifier=new BadgeDisplay(args[2],args[3],Arrays.copyOfRange(wrongDer,wrongDer.length-32,wrongDer.length),clock);
            String references;long priorRevision;
            try(StaffDesk desk=new StaffDesk(client,client.session(),wrongVerifier,()->true,clock,journal)){
                check(desk.canLookup()&&!desk.canReissue());
                try{desk.lookup(id());throw new AssertionError("Unknown attendee lookup accepted");}catch(IOException expected){}
                StaffDesk.Lookup found=desk.lookup(args[13]);check(found.attendee.equals(args[13])&&found.name.equals("Synthetic attendee"));
                check(found.orders.size()==1&&found.orders.get(0).total==2000&&found.badges.size()==2);
                StaffDesk.Badge chosen=null;for(StaffDesk.Badge badge:found.badges)if(badge.id.equals(oldBadge.badgeId))chosen=badge;
                check(chosen!=null&&chosen.checkedIn&&chosen.revision==oldBadge.revision);priorRevision=chosen.revision;
                Map<String,Object> good=client.lookup(args[13],id());
                try{StaffDesk.parseLookup(good,id());throw new AssertionError("Wrong returned attendee accepted");}catch(IOException expected){}
                Map<String,Object> incomplete=new java.util.LinkedHashMap<>();incomplete.put("delivery","responded");
                try{StaffDesk.parseLookup(incomplete,args[13]);throw new AssertionError("Unacknowledged read accepted");}catch(IOException expected){}
                desk.prepare(chosen);check(desk.hasPending()&&desk.canRetry()&&!desk.canLookup()&&!desk.canReissue());
                references=desk.pendingReference();
                try{desk.prepare(chosen);throw new AssertionError("Unresolved replacement overwritten");}catch(IOException expected){}
                check(references.equals(desk.pendingReference()));
                // Actual provider commits, but returned credential cannot be verified locally.
                // Encrypted journal must survive a new StaffDesk instance after signout.
                try{desk.submit();throw new AssertionError("Wrong badge key accepted");}catch(IOException expected){}
                check(desk.hasPending()&&Files.exists(replacementFile)&&references.equals(desk.pendingReference()));
            }
            String[] lines=references.split("\n");String request=lines[1].substring(8),delivery=lines[2].substring(10);
            byte[] sealedReplacement=Files.readAllBytes(replacementFile);
            String ciphertext=new String(sealedReplacement,java.nio.charset.StandardCharsets.ISO_8859_1);
            check(!ciphertext.contains(request)&&!ciphertext.contains(delivery)&&!ciphertext.contains(oldBadge.badgeId)&&!ciphertext.contains(badge1));
            byte[] damagedReplacement=sealedReplacement.clone();damagedReplacement[damagedReplacement.length-1]^=1;Files.write(replacementFile,damagedReplacement);
            try(StaffDesk tampered=new StaffDesk(client,client.session(),verifier,()->true,clock,journal)){
                StaffDesk.Lookup stillReadable=tampered.lookup(args[13]);check(stillReadable.badges.size()==2&&!tampered.canReissue()&&!tampered.canRetry());
            }
            check(Arrays.equals(damagedReplacement,Files.readAllBytes(replacementFile)));Files.write(replacementFile,sealedReplacement);
            StaffDeskStore wrongActorJournal=new StaffDeskStore(replacementFile,replacementKey,other.actor(),args[2],args[3],device);
            try(StaffDesk wrongActor=new StaffDesk(other,other.session(),verifier,()->true,clock,wrongActorJournal)){
                wrongActor.lookup(args[13]);check(!wrongActor.canReissue()&&!wrongActor.canRetry());
            }
            check(Arrays.equals(sealedReplacement,Files.readAllBytes(replacementFile)));
            // Fresh verified login, same actor and device, exact encrypted replay.
            client.connect(staff,reg);
            try(StaffDesk resumed=new StaffDesk(client,client.session(),verifier,()->true,clock,journal)){
                check(resumed.canRetry()&&!resumed.canLookup()&&references.equals(resumed.pendingReference()));
                BadgeDisplay.Verified replacement=resumed.submit();
                check(replacement.badgeId.equals(oldBadge.badgeId)&&replacement.revision==priorRevision+1&&!resumed.hasPending()&&!resumed.canReissue()&&!Files.exists(replacementFile));
                Map<String,Object> committed=client.reissue(oldBadge.badgeId,request,delivery);
                check("responded".equals(committed.get("delivery")));
                String replacementToken=(String)((Map<?,?>)committed.get("result")).get("credential");
                check(verifier.verify(replacementToken).revision==replacement.revision);
                check("revoked-or-unknown".equals(((Map<?,?>)client.checkIn(id(),id(),badge1).get("result")).get("status")));
                check("already-confirmed".equals(((Map<?,?>)client.checkIn(id(),id(),replacementToken).get("result")).get("status")));
                StaffDesk.Lookup updated=resumed.lookup(args[13]);check(updated.badges.stream().anyMatch(b->b.id.equals(replacement.badgeId)&&b.revision==replacement.revision&&b.checkedIn));
                now.set(1800001001L);check(!resumed.canLookup()&&!resumed.canReissue()&&!resumed.canRetry());now.set(1800000000L);
            }
        }
        System.out.println("Actual Android staff TLS paired proofs, actual decoded camera QR scan, duplicate, native enrollment, encrypted pending queue, tamper/actor denial, lost-ack reconciliation, revoke, exact registration lookup, signed badge replacement and replay without duplicate revision passed.");
    }
}
