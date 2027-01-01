package lfc.android;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Base64;
import lfc.android.api.AttendeeClient;
import lfc.android.api.AttendeeFlow;

/** Portable flow through actual TEST Registration HTTPS with lost replies. */
public final class Round4CartRemovalTest {
    interface Check { void run() throws Exception; }
    private static void denied(Check check)throws Exception{
        try{check.run();}catch(IOException expected){return;}throw new AssertionError("Unexpected success");
    }
    private static void require(boolean ok){if(!ok)throw new AssertionError("Cart invariant failed");}
    public static void main(String[] args)throws Exception{
        String ca=Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[3])));
        String proof=new String(Files.readAllBytes(Paths.get(args[4])),java.nio.charset.StandardCharsets.US_ASCII);
        try(AttendeeClient client=new AttendeeClient(args[0],args[1],args[2],ca);
            AttendeeFlow flow=new AttendeeFlow(client,()->true)){
            require(!flow.connect(proof).registered);
            require(flow.register("Synthetic attendee").registered);
            String tier=flow.catalog().get(0).id;
            require(flow.catalog().get(0).remaining==5);
            String hold=flow.reserveSelection(tier,1,null);
            require(flow.reserveSelection(tier,1,null).equals(hold));
            require(flow.history().isEmpty()&&flow.catalog().get(0).remaining==4);
            denied(flow::removeReservation); // actual provider committed then lost reply
            require(flow.catalog().get(0).remaining==5&&flow.history().isEmpty());
            denied(flow::checkoutReserved);
            denied(()->flow.reserveSelection(tier,1,null));
            require("removed".equals(flow.removeReservation()));
            require(flow.catalog().get(0).remaining==5&&flow.history().isEmpty());
            String next=flow.reserveSelection(tier,2,null);
            require(!hold.equals(next)&&flow.catalog().get(0).remaining==3);
            denied(flow::checkoutReserved); // actual provider committed then lost reply
            denied(flow::removeReservation);
            require(flow.history().size()==1);
            AttendeeFlow.Review review=flow.checkoutReserved();
            require(review.paymentRequired()&&review.total==2000);
            require(flow.prepare(tier,2,null).order.equals(review.order));
            denied(()->flow.confirmPayment(review.order,false));
            require(flow.history().size()==1&&flow.catalog().get(0).remaining==3);
        }
        System.out.println("PASS reserve/remove exact retry; lost checkout retains owning order and denies removal");
    }
}
