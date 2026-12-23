package lfc.android;

import lfc.android.api.AttendeeClient;
import lfc.android.api.AttendeeFlow;
import lfc.android.api.BadgeCache;
import lfc.android.api.BadgeDisplay;
import lfc.android.api.WalletData;
import javax.crypto.KeyGenerator;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Execute the same portable attendee client against actual independent test Reg TLS. */
public final class AttendeeApiTest {
    private static String id(){return UUID.randomUUID().toString();}
    private static void check(boolean b){if(!b)throw new AssertionError("Attendee API invariant failed");}
    private static String read(String p)throws Exception{return new String(Files.readAllBytes(Paths.get(p)),java.nio.charset.StandardCharsets.US_ASCII);}
    public static void main(String[] args)throws Exception{
        String ca=Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[3])));
        String proof=read(args[4]),other=read(args[5]),web=read(args[6]);
        try(AttendeeClient client=new AttendeeClient(args[0],args[1],args[2],ca);
            AttendeeClient second=new AttendeeClient(args[0],args[1],args[2],ca)){
            check(!client.connected());
            try{client.connect(web);throw new AssertionError("Browser proof accepted");}catch(IOException expected){}
            AtomicBoolean open=new AtomicBoolean(true);
            AttendeeFlow flow=new AttendeeFlow(client,new BooleanSupplier(){public boolean getAsBoolean(){return open.get();}});
            check(!flow.connect(proof).registered);
            AttendeeFlow.Account registered=flow.register("Synthetic Android attendee");check(registered.registered&&registered.attendeeId.matches("[a-f0-9-]{36}"));check(registered.attendeeId.equals(flow.account().attendeeId));
            check(flow.account().name.equals("Synthetic Android attendee"));
            List<AttendeeFlow.Tier> tiers=flow.catalog();check(tiers.size()==1);
            String tier=tiers.get(0).id;
            try{flow.finishOrder();throw new AssertionError("Unreviewed order cleared");}catch(AttendeeFlow.UnresolvedOrderException expected){}
            AttendeeFlow.Review review=flow.prepare(tier,1,null);
            check(review.paymentRequired()&&review.total>0);
            check(review.order.equals(flow.prepare(tier,1,null).order));
            try{flow.prepare(tier,2,null);throw new AssertionError("Selection changed after review");}catch(IOException expected){}
            String order=review.order;
            try{flow.confirmPayment(order,false);throw new AssertionError("Unconfirmed payment");}catch(IOException expected){}
            List<Map<?,?>> pending=flow.history();check(pending.size()==1&&"pending".equals(pending.get(0).get("state")));
            check(WalletData.receipt(flow.receipt(order),order).contains("Receipt not yet available"));
            try{flow.finishOrder();throw new AssertionError("Pending review cleared");}catch(AttendeeFlow.UnresolvedOrderException expected){}
            check(review.order.equals(flow.prepare(tier,1,null).order));
            check("captured".equals(flow.confirmPayment(order,true)));
            check("captured".equals(flow.confirmPayment(order,true))); // exact idempotent retry
            List<Map<?,?>> orders=flow.history();check(orders.size()==1&&order.equals(orders.get(0).get("order_id")));
            Map<?,?> line=(Map<?,?>)((List<?>)client.orderLines(order).get("lines")).get(0);
            String hold=(String)line.get("hold_id");
            check(WalletData.receipt(flow.receipt(order),order).contains("Authoritative TEST receipt"));
            check(WalletData.slots(flow.lines(order)).size()==1);
            String credential=flow.badge(order,hold,1);
            byte[] key=Files.readAllBytes(Paths.get(args[7]));
            AtomicLong epoch=new AtomicLong(1800000000L),elapsed=new AtomicLong(1000);
            LongSupplier time=new LongSupplier(){public long getAsLong(){return epoch.get();}};
            BadgeDisplay verifier=new BadgeDisplay(args[1],args[2],key,time);
            BadgeDisplay.Verified qr=verifier.verify(credential);
            String bad=credential.substring(0,credential.length()-2)+(credential.charAt(credential.length()-2)=='A'?'B':'A')+credential.substring(credential.length()-1);
            try{verifier.verify(bad);throw new AssertionError("Tampered badge");}catch(IOException expected){}
            try{new BadgeDisplay(id(),args[2],key,time).verify(credential);throw new AssertionError("Wrong event scope");}catch(IOException expected){}
            epoch.set(qr.expires);try{verifier.verify(credential);throw new AssertionError("Expired badge");}catch(IOException expected){}epoch.set(1800000000L);
            int scale=6,side=(qr.modules()+8)*scale;
            int[] pixels=qr.pixels(scale);check(pixels.length==side*side);
            ByteArrayOutputStream pgm=new ByteArrayOutputStream();
            pgm.write(("P5\n"+side+" "+side+"\n255\n").getBytes(StandardCharsets.US_ASCII));
            for(int pixel:pixels)pgm.write(pixel&255);
            Files.write(Paths.get(args[8]),pgm.toByteArray());Files.write(Paths.get(args[9]),credential.getBytes(StandardCharsets.US_ASCII));
            KeyGenerator gen=KeyGenerator.getInstance("AES");gen.init(256);
            try(BadgeCache cache=new BadgeCache(gen.generateKey(),verifier,new LongSupplier(){public long getAsLong(){return elapsed.get();}})){
                check(qr.badgeId.equals(cache.store(credential).badgeId));check(qr.badgeId.equals(cache.offline().badgeId));
                java.lang.reflect.Field ciphertext=BadgeCache.class.getDeclaredField("encrypted");ciphertext.setAccessible(true);
                ((byte[])ciphertext.get(cache))[0]^=1;
                try{cache.offline();throw new AssertionError("Tampered offline cache");}catch(IOException expected){}
                cache.store(credential);elapsed.addAndGet(300000L);
                try{cache.offline();throw new AssertionError("Expired offline cache");}catch(IOException expected){}
                cache.store(credential);cache.clear();
                try{cache.offline();throw new AssertionError("Cleared offline cache");}catch(IOException expected){}
            }
            // Once the owning receipt is final, an intentional new order uses fresh IDs
            // without losing the prior order, receipt or badge.
            check("confirmed".equals(flow.finishOrder()));
            try{flow.confirmPayment(order,true);throw new AssertionError("Prior attempt replayed after settlement reconciliation");}catch(IOException expected){}
            AttendeeFlow.Review next=flow.prepare(tier,2,null);
            check(!order.equals(next.order)&&next.total==review.total*2&&next.paymentRequired());
            check(flow.orderHistory().orders.size()==2&&!flow.orderHistory().truncated);
            // A new/reopened session with an existing pending owning order cannot
            // create a third order by dropping the in-memory operation IDs.
            AttendeeFlow reopened=new AttendeeFlow(second,new BooleanSupplier(){public boolean getAsBoolean(){return true;}});
            check(reopened.connect(proof).registered);
            try{reopened.prepare(tier,1,null);throw new AssertionError("Another order started while existing owning order pending");}catch(AttendeeFlow.ExistingOrderException expected){}
            check(reopened.history().size()==2);
            reopened.close();
            check("captured".equals(flow.confirmPayment(next.order,true)));
            check("confirmed".equals(flow.finishOrder()));
            check(flow.history().size()==2&&WalletData.receipt(flow.receipt(order),order).contains("Authoritative TEST receipt"));
            open.set(false);
            try{flow.confirmPayment(order,true);throw new AssertionError("Closed screen mutation");}catch(IOException expected){}
            second.connect(other);
            check(((List<?>)second.history().get("orders")).isEmpty());
            try{second.receipt(order);throw new AssertionError("Cross-user receipt accepted");}catch(IOException expected){}
            try{second.orderLines(order);throw new AssertionError("Cross-user order accepted");}catch(IOException expected){}
            try{second.badge(order,hold,1);throw new AssertionError("Cross-user badge accepted");}catch(IOException expected){}
            flow.close();check(!client.connected());
            try{client.history();throw new AssertionError("Closed session accepted");}catch(IOException expected){}
        }
        System.out.println("Actual Android Java attendee TLS, native receipt, signature/expiry/scope, encrypted advisory cache, synthetic checkout and same-session second order, pending-reentry denial, exact final receipt reconciliation, history and cross-user denial passed.");
    }
}
