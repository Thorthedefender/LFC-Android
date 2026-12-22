package lfc.android;

import lfc.android.api.AttendeeClient;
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
            client.connect(proof);check(client.connected());
            check(client.profile().get("profile")==null);
            String account=id();check("created".equals(client.createProfile(account,"Synthetic Android attendee").get("state")));
            check(account.equals(((Map<?,?>)client.profile().get("profile")).get("attendee_id")));
            List<?> tiers=(List<?>)client.catalog().get("tiers");check(tiers.size()==1);
            String tier=(String)((Map<?,?>)tiers.get(0)).get("tier_id");
            String hold=id(),cart=id(),order=id(),payment=id();
            check("held".equals(client.reserve(hold,tier,1,null).get("status")));
            check("created".equals(client.createCart(cart).get("state")));
            check("added".equals(client.addHold(cart,hold).get("state")));
            check("pending".equals(client.checkout(cart,order).get("state")));
            check("captured".equals(client.syntheticPayment(order,payment).get("state")));
            List<?> orders=(List<?>)client.history().get("orders");check(orders.size()==1);
            check(order.equals(((Map<?,?>)orders.get(0)).get("order_id")));
            Map<?,?> line=(Map<?,?>)((List<?>)client.orderLines(order).get("lines")).get(0);
            check(hold.equals(line.get("hold_id")));
            check(client.badge(order,hold,1).get("credential") instanceof String);
            second.connect(other);
            check(((List<?>)second.history().get("orders")).isEmpty());
            try{second.orderLines(order);throw new AssertionError("Cross-user order accepted");}catch(IOException expected){}
            try{second.badge(order,hold,1);throw new AssertionError("Cross-user badge accepted");}catch(IOException expected){}
            client.logout();check(!client.connected());
            try{client.history();throw new AssertionError("Closed session accepted");}catch(IOException expected){}
        }
        System.out.println("Actual Android Java attendee TLS, isolated web proof, own profile, catalog, synthetic checkout, history, badge and cross-user denial passed.");
    }
}
