package lfc.android;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import lfc.android.api.AccountConnection;
import lfc.android.api.AttendeeClient;
import lfc.android.api.StaffClient;
import lfc.android.api.Json;

/** Actual portable app connection against independent Staff/Reg provider gateway. */
public final class AccountGatewayProbe {
    private static String text(Map<?,?> m,String k){return (String)m.get(k);}
    public static void main(String[] args)throws Exception{
        Map<?,?> m=(Map<?,?>)Json.parse(Files.readAllBytes(Path.of(args[0])));
        java.util.function.LongSupplier wall=()->System.currentTimeMillis()/1000L,tick=()->System.nanoTime()/1000000L;
        String endpoint=text(m,"origin"),pin=text(m,"fingerprint"),attendeeCode=text(m,"attendee_code"),staffCode=text(m,"staff_code");
        boolean denied=false;
        try{AccountConnection.pair(endpoint,"0000000000000000000000000000000000000000000000000000000000000000","android-attendee",attendeeCode,wall,tick);}
        catch(Exception expected){denied=true;}
        if(!denied)throw new IllegalStateException("Untrusted fingerprint allowed.");
        try(AccountConnection a=AccountConnection.pair(endpoint,pin,"android-attendee",attendeeCode,wall,tick)){
            if(!a.active()||!a.org().equals(text(m,"org"))||!a.event().equals(text(m,"event"))||a.badgeKey()==null)
                throw new IllegalStateException("Wrong automatic profile.");
            denied=false;try{new StaffClient(a);}catch(IllegalArgumentException expected){denied=true;}
            if(!denied)throw new IllegalStateException("Attendee connection allowed staff client.");
            try(AttendeeClient client=new AttendeeClient(a)){
                client.connectGateway();
                if(!client.connected()||!(client.history().get("orders") instanceof java.util.List)||
                        !(client.catalog().get("tiers") instanceof java.util.List))throw new IllegalStateException("Owning attendee workflow denied.");
            }
            if(a.active())throw new IllegalStateException("Attendee gateway token not cleared at logout.");
        }
        try(AccountConnection s=AccountConnection.pair(endpoint,pin,"android-staff",staffCode,wall,tick);
            StaffClient client=new StaffClient(s)){
            Map<String,Object> session=client.connectGateway();
            if(!text(m,"staff_actor").equals(session.get("actor_id"))||!client.connected()||!client.actor().equals(s.actor()))
                throw new IllegalStateException("Wrong owning staff account.");
            client.session();client.shifts();
        }
        System.out.println("Actual Android one-address gateway: independent certificate pin, account pairing/profile, owning attendee and staff scope, logout and realm denial passed.");
    }
}
