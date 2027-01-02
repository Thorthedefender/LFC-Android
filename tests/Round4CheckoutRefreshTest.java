package lfc.android;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Base64;
import lfc.android.api.AttendeeClient;
import lfc.android.api.AttendeeFlow;
import lfc.android.api.WalletData;

/** The same in-memory order review remains open while the owning order is cancelled in a second session. */
public final class Round4CheckoutRefreshTest {
    interface Call { void run() throws Exception; }
    static void require(boolean ok,String note){if(!ok)throw new AssertionError(note);}
    static void denied(Call call)throws Exception{
        try{call.run();}catch(IOException expected){return;}throw new AssertionError("Unverified refresh accepted");
    }
    public static void main(String[] args)throws Exception{
        String ca=Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[3])));
        String proof=new String(Files.readAllBytes(Paths.get(args[4])),java.nio.charset.StandardCharsets.US_ASCII);
        try(AttendeeClient client=new AttendeeClient(args[0],args[1],args[2],ca);
            AttendeeFlow flow=new AttendeeFlow(client,()->true)){
            require(!flow.connect(proof).registered,"Fresh account");
            require(flow.register("Synthetic attendee").registered,"Profile created");
            String tier=flow.catalog().get(0).id;
            flow.reserveForReview(tier,1,null);
            AttendeeFlow.Review initial=flow.checkoutReserved();
            require(initial.paymentRequired()&&initial.total==1000,"Initial owning review pending");
            require("cancelled".equals(WalletData.orders(flow.history()).get(0).state),"Owning cancellation visible");
            denied(flow::checkoutReserved); // actual receipt with mismatched total
            denied(()->flow.confirmPayment(initial.order,true));
            denied(flow::checkoutReserved); // explicitly unavailable refresh
            denied(()->flow.confirmPayment(initial.order,true));
            AttendeeFlow.Review current=flow.checkoutReserved();
            require(current.order.equals(initial.order)&&current.total==initial.total,"Exact existing order and amount");
            require("cancelled".equals(current.state)&&!current.paymentRequired(),"Cancelled review no longer offers payment");
            denied(()->flow.confirmPayment(current.order,true));
            require("cancelled".equals(flow.finishOrder()),"Only verified final receipt clears attempt");
            require(flow.history().size()==1&&flow.catalog().get(0).remaining==5,"Original order retained, capacity restored");
            flow.reserveForReview(tier,1,null);
            require(flow.catalog().get(0).remaining==4,"Fresh selection possible after exact receipt");
        }
        System.out.println("PASS same-session checkout review cancellation, two failed observations, exact final receipt, fresh reservation");
    }
}
