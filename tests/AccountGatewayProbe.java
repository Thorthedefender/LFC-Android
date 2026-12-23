package lfc.android;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.List;
import lfc.android.api.CameraCredential;
import lfc.android.api.PairingEnvelope;
import lfc.android.api.AccountConnection;
import lfc.android.api.AttendeeClient;
import lfc.android.api.StaffClient;
import lfc.android.api.Json;

/** Actual portable app connection against independent Staff/Reg provider gateway. */
public final class AccountGatewayProbe {
    private static String text(Map<?,?> m,String k){return (String)m.get(k);}
    private static String challenge(Map<?,?> row,String label,String client){
        if(!row.containsKey(label+"_qr"))return text(row,label+"_code");
        List<?> matrix=(List<?>)row.get(label+"_qr");int n=matrix.size();
        if(n<29||n>85)throw new IllegalArgumentException("QR witness matrix");
        int width=n*4;byte[] luma=new byte[width*width];
        for(int y=0;y<width;y++){
            String pixels=(String)matrix.get(y/4);
            if(pixels.length()!=n||!pixels.matches("[01]+"))throw new IllegalArgumentException("QR witness row");
            for(int x=0;x<width;x++)luma[y*width+x]=(byte)(pixels.charAt(x/4)=='1'?0:255);
        }
        PairingEnvelope envelope;
        try{envelope=PairingEnvelope.parse(CameraCredential.decodePairing(luma,width,width));}
        finally{java.util.Arrays.fill(luma,(byte)0);}
        if(!client.equals(envelope.client)||!text(row,"origin").equals(envelope.origin)||!text(row,"fingerprint").equals(envelope.fingerprint)){
            envelope.discard();throw new IllegalStateException("QR review binding mismatch");
        }
        return envelope.takeCode();
    }
    public static void main(String[] args)throws Exception{
        Map<?,?> m=(Map<?,?>)Json.parse(Files.readAllBytes(Path.of(args[0])));
        java.util.function.LongSupplier wall=()->System.currentTimeMillis()/1000L,tick=()->System.nanoTime()/1000000L;
        String endpoint=text(m,"origin"),pin=text(m,"fingerprint"),attendeeCode=challenge(m,"attendee","android-attendee"),staffCode=challenge(m,"staff","android-staff");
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
        System.out.println("Actual Android one-address gateway (manual/legacy/QR as fixture selected): independent certificate pin, account pairing/profile, owning attendee and staff scope, logout and realm denial passed.");
    }
}
