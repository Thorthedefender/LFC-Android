package lfc.android;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Base64;
import lfc.android.api.AttendeeClient;
import lfc.android.api.AttendeeFlow;

/** An exact hold expires while checkout is submitted; no app restart needed. */
public final class Round4ReservationExpiryTest {
    interface Call {void run()throws Exception;}
    static void require(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    static void denied(Call action)throws Exception{
        try{action.run();}catch(IOException expected){return;}throw new AssertionError("Unexpected success");
    }
    public static void main(String[] args)throws Exception{
        String ca=Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[3])));
        String proof=new String(Files.readAllBytes(Paths.get(args[4])),java.nio.charset.StandardCharsets.US_ASCII);
        try(AttendeeClient client=new AttendeeClient(args[0],args[1],args[2],ca);
            AttendeeFlow flow=new AttendeeFlow(client,()->true)){
            require(!flow.connect(proof).registered&&flow.register("Synthetic attendee").registered,"Profile");
            String old=flow.catalog().stream().filter(t->t.name.equals("Short synthetic tier")).findFirst().get().id;
            String next=flow.catalog().stream().filter(t->t.name.equals("Synthetic weekend pass")).findFirst().get().id;
            String hold=flow.reserveSelection(old,1,null);
            // First checkout expires at its authoritative sale deadline; first
            // expiry observation is contradictory, so the exact attempt stays.
            denied(flow::checkoutReserved);
            denied(()->flow.reserveSelection(next,1,null));
            require(flow.history().isEmpty(),"No order on expired checkout");
            try{flow.checkoutReserved();throw new AssertionError("Expected expiry");}
            catch(AttendeeFlow.ExpiredReservationException expired){/* Only exact receipt unlocks selection. */}
            require(flow.history().isEmpty(),"No order after exact expiry receipt");
            require(!flow.reserveSelection(next,1,null).equals(hold),"Fresh selection without reconnect");
            AttendeeFlow.Review review=flow.checkoutReserved();
            require(review.paymentRequired()&&review.total==1000&&flow.history().size()==1,"Only new order exists");
        }
        System.out.println("PASS exact expiry resolves old checkout without creating a replacement until selected");
    }
}
