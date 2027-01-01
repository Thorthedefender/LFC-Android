package lfc.android;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Base64;
import lfc.android.api.AttendeeClient;
import lfc.android.api.AttendeeFlow;
import lfc.android.api.WalletData;

/** Separate in-memory workspaces; no credentials or cart IDs survive a close. */
public final class Round4ReservationReconnectTest {
    static void require(boolean ok){if(!ok)throw new AssertionError("Reconnect invariant");}
    interface Call {void run()throws Exception;}
    static void denied(Call action)throws Exception{
        try{action.run();}catch(IOException expected){return;}throw new AssertionError("Unexpected success");
    }
    public static void main(String[] args)throws Exception{
        String ca=Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[3])));
        String proof=new String(Files.readAllBytes(Paths.get(args[4])),java.nio.charset.StandardCharsets.US_ASCII);
        try(AttendeeClient client=new AttendeeClient(args[0],args[1],args[2],ca);
            AttendeeFlow flow=new AttendeeFlow(client,()->true)){
            AttendeeFlow.Account account=flow.connect(proof);
            String tier=flow.catalog().get(0).id;
            switch(args[5]){
                case "reserve":
                    require(!account.registered&&flow.register("Synthetic attendee").registered);
                    AttendeeFlow.Reservation receipt=flow.reserveForReview(tier,1,null);
                    require(receipt.total==1000&&flow.catalog().get(0).remaining==4&&flow.history().isEmpty());
                    require(receipt.expiresAt.equals(args[6]));break;
                case "before-expiry":
                    require(account.registered&&flow.catalog().get(0).remaining==4&&flow.history().isEmpty());
                    denied(flow::removeReservation);denied(flow::checkoutReserved);break;
                case "after-expiry":
                    require(account.registered&&flow.catalog().get(0).remaining==5&&flow.history().isEmpty());
                    flow.reserveForReview(tier,1,null);denied(flow::removeReservation);
                    require(flow.catalog().get(0).remaining==5&&flow.history().isEmpty());break;
                case "after-removal":
                    require(account.registered&&flow.catalog().get(0).remaining==5&&flow.history().isEmpty());
                    flow.reserveForReview(tier,2,null);denied(flow::checkoutReserved);
                    require(flow.catalog().get(0).remaining==3&&flow.history().size()==1);break;
                case "after-checkout":
                    require(account.registered&&flow.catalog().get(0).remaining==3&&flow.history().size()==1);
                    require("pending".equals(WalletData.orders(flow.history()).get(0).state));
                    denied(()->flow.reserveForReview(tier,1,null));denied(flow::removeReservation);break;
                default:throw new AssertionError("Unknown fixture phase");
            }
        }
        System.out.println("PASS fresh portable session: "+args[5]);
    }
}
