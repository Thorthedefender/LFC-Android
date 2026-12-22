package lfc.android;

import lfc.android.api.AttendeeClient;
import lfc.android.api.AttendeeFlow;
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
            check(flow.register("Synthetic Android attendee").registered);
            check(flow.account().name.equals("Synthetic Android attendee"));
            List<AttendeeFlow.Tier> tiers=flow.catalog();check(tiers.size()==1);
            String tier=tiers.get(0).id;
            AttendeeFlow.Review review=flow.prepare(tier,1,null);
            check(review.paymentRequired()&&review.total>0);
            check(review.order.equals(flow.prepare(tier,1,null).order));
            try{flow.prepare(tier,2,null);throw new AssertionError("Selection changed after review");}catch(IOException expected){}
            String order=review.order;
            try{flow.confirmPayment(order,false);throw new AssertionError("Unconfirmed payment");}catch(IOException expected){}
            List<Map<?,?>> pending=flow.history();check(pending.size()==1&&"pending".equals(pending.get(0).get("state")));
            check("captured".equals(flow.confirmPayment(order,true)));
            check("captured".equals(flow.confirmPayment(order,true))); // exact idempotent retry
            List<Map<?,?>> orders=flow.history();check(orders.size()==1&&order.equals(orders.get(0).get("order_id")));
            Map<?,?> line=(Map<?,?>)((List<?>)client.orderLines(order).get("lines")).get(0);
            String hold=(String)line.get("hold_id");
            check(client.badge(order,hold,1).get("credential") instanceof String);
            open.set(false);
            try{flow.confirmPayment(order,true);throw new AssertionError("Closed screen mutation");}catch(IOException expected){}
            second.connect(other);
            check(((List<?>)second.history().get("orders")).isEmpty());
            try{second.orderLines(order);throw new AssertionError("Cross-user order accepted");}catch(IOException expected){}
            try{second.badge(order,hold,1);throw new AssertionError("Cross-user badge accepted");}catch(IOException expected){}
            flow.close();check(!client.connected());
            try{client.history();throw new AssertionError("Closed session accepted");}catch(IOException expected){}
        }
        System.out.println("Actual Android Java attendee TLS, isolated web proof, own profile, catalog, synthetic checkout, history, badge and cross-user denial passed.");
    }
}
