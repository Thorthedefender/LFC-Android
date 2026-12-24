package lfc.android.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Arrays;
import java.util.function.LongSupplier;

/** Actual portable native client through independently pinned TEST HTTPS relay. */
public final class LocalRecoveryProbe {
    private static LongSupplier WALL=()->System.currentTimeMillis()/1000L;
    private static final LongSupplier TICK=()->System.nanoTime()/1_000_000L;
    private static String OLD="Synthetic Android recovery original 43!";
    private static String NEW="Synthetic Android recovery replacement 44!";
    private static String HANDLE="test-android-recovery";
    private static void wiped(char[] value){for(char c:value)if(c!='\0')throw new AssertionError("Secret buffer retained");}
    private static AccountConnection login(String origin,String pin,String pass)throws Exception{
        char[] p=pass.toCharArray();try{return AccountConnection.loginLocalAttendee(origin,pin,HANDLE,p,WALL,TICK);}finally{wiped(p);}
    }
    private static char[] issue(AccountConnection session)throws Exception{
        char[] p=OLD.toCharArray();try{return session.issueLocalRecovery(p);}finally{wiped(p);}
    }
    private static void recover(String origin,String pin,char[] code,String next)throws Exception{
        char[] pass=next.toCharArray();
        try{AccountConnection.recoverLocalAttendee(origin,pin,HANDLE,code,pass,WALL,TICK);}
        finally{wiped(pass);wiped(code);}
    }
    public static void main(String[] args)throws Exception{
        Map<?,?> cfg=(Map<?,?>)Json.parse(Files.readAllBytes(Path.of(args[0])));
        String origin=(String)cfg.get("origin"),pin=(String)cfg.get("pin");
        if("selected".equals(args[1])){
            HANDLE=(String)cfg.get("handle");OLD=(String)cfg.get("old_password");NEW=(String)cfg.get("new_password");
            if(!"test-selected-witness".equals(HANDLE)||!OLD.startsWith("Synthetic ")||!NEW.startsWith("Synthetic ")||OLD.equals(NEW))throw new AssertionError("Selected synthetic fixture only");
            long epoch=((Number)cfg.get("epoch")).longValue();WALL=()->epoch;
        }
        char[] pass=OLD.toCharArray();
        try{if("disabled".equals(args[1]))AccountConnection.createLocalAttendee(origin,pin,HANDLE,pass,WALL,TICK);else Arrays.fill(pass,'\0');}finally{wiped(pass);}
        AccountConnection a=login(origin,pin,OLD);
        if("disabled".equals(args[1])){
            try{issue(a);throw new AssertionError("Default host allowed recovery");}catch(IOException denied){}
            try{recover(origin,pin,"X".repeat(43).toCharArray(),NEW);throw new AssertionError("Default host allowed reset");}catch(IOException denied){}
            a.verifyLocalAccount();a.close();return;
        }
        AccountConnection b=login(origin,pin,OLD);
        String actor=a.actor();
        if("selected".equals(args[1])&&!actor.equals(cfg.get("actor_id")))throw new AssertionError("Selected actor mismatch");
        AttendeeFlow flow=new AttendeeFlow(new AttendeeClient(a),a::active);
        AttendeeFlow.Account identity=flow.connectGateway();
        if(!identity.registered||!identity.attendeeId.equals(cfg.get("attendee_id")))throw new AssertionError("Existing owning profile unavailable");
        char[] first=issue(a),second=issue(a);
        if(first.length!=43||second.length!=43||Arrays.equals(first,second))throw new AssertionError("Code not rotated");
        // Copy only inside disposable test to check replay after the real reset.
        char[] replay=second.clone(),badPin=second.clone();
        flow.close();
        try{recover(origin,"0".repeat(64),badPin,NEW);throw new AssertionError("Wrong trust accepted");}catch(IOException denied){}
        try{recover(origin,pin,first,NEW);throw new AssertionError("Replaced recovery accepted");}catch(IOException denied){}
        recover(origin,pin,second,NEW);
        try{recover(origin,pin,replay,NEW);throw new AssertionError("Recovery replay accepted");}catch(IOException denied){}
        try{b.verifyLocalAccount();throw new AssertionError("Other session retained");}catch(IOException denied){}
        b.close();
        try{login(origin,pin,OLD);throw new AssertionError("Old passphrase accepted");}catch(IOException denied){}
        AccountConnection recovered=login(origin,pin,NEW);
        if(!actor.equals(recovered.actor()))throw new AssertionError("Account changed");
        AttendeeFlow fresh=new AttendeeFlow(new AttendeeClient(recovered),recovered::active);
        if(!identity.attendeeId.equals(fresh.connectGateway().attendeeId))throw new AssertionError("Existing registration profile lost");
        fresh.close();
        System.out.println("PASS Android portable recovery with exact TEST TLS, replacement/replay, trust denial, zeroed arrays, old proof revoke and same attendee profile.");
    }
}
