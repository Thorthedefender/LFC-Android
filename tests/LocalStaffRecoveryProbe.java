package lfc.android.api;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** Actual independently pinned TEST ordinary Android Staff recovery. */
public final class LocalStaffRecoveryProbe {
    private static String HANDLE="test-native-staff-recovery",OLD="Synthetic native Staff original 74!",NEW="Synthetic native Staff replacement 75!";
    private static void checked(boolean value){if(!value)throw new AssertionError("Staff recovery invariant");}
    private static void wiped(char[] a){for(char c:a)checked(c=='\0');}
    private static String next(BufferedReader in,AtomicLong wall)throws Exception{
        System.out.println("ADVANCE");System.out.flush();String[] values=in.readLine().split(" ");
        wall.set(Long.parseLong(values[0]));return values[1];
    }
    private static LocalStaffConnection login(String origin,String pin,String password,String otp,AtomicLong wall)throws Exception{
        char[] p=password.toCharArray(),o=otp.toCharArray();
        try{return LocalStaffConnection.login(origin,pin,HANDLE,p,o,wall::get,()->System.nanoTime()/1_000_000L);}
        finally{wiped(p);wiped(o);}
    }
    private static char[] issue(LocalStaffConnection c,String otp)throws Exception{
        char[] p=OLD.toCharArray(),o=otp.toCharArray();try{return c.issueRecovery(p,o);}finally{wiped(p);wiped(o);}
    }
    private static void recover(String origin,String pin,char[] recovery,String otp,AtomicLong wall)throws Exception{
        char[] p=NEW.toCharArray(),o=otp.toCharArray();
        try{LocalStaffConnection.recover(origin,pin,HANDLE,recovery,p,o,wall::get,()->System.nanoTime()/1_000_000L);}
        finally{wiped(recovery);wiped(p);wiped(o);}
    }
    public static void main(String[] args)throws Exception{
        Map<?,?> cfg=(Map<?,?>)Json.parse(Files.readAllBytes(Path.of(args[0])));
        String origin=(String)cfg.get("origin"),pin=(String)cfg.get("pin");
        if("selected".equals(args[1])){
            HANDLE=(String)cfg.get("handle");OLD=(String)cfg.get("old_password");NEW=(String)cfg.get("new_password");
            checked("test-selected-witness".equals(HANDLE)&&OLD.startsWith("Synthetic ")&&NEW.startsWith("Synthetic ")&&!OLD.equals(NEW));
        }
        AtomicLong wall=new AtomicLong();BufferedReader in=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.US_ASCII));
        LocalStaffConnection a=login(origin,pin,OLD,next(in,wall),wall);
        if("disabled".equals(args[1])){
            String otp=next(in,wall);
            try{issue(a,otp);throw new AssertionError("Default recovery accepted");}catch(IOException denied){}
            try{recover(origin,pin,"X".repeat(43).toCharArray(),otp,wall);throw new AssertionError("Default reset accepted");}catch(IOException denied){}
            a.verify();a.close();System.out.println("PORTABLE_STAFF_RECOVERY_DISABLED");return;
        }
        LocalStaffConnection b=login(origin,pin,OLD,next(in,wall),wall);
        checked(a.role().equals("volunteer")&&b.shiftAccess());
        char[] first=issue(a,next(in,wall)),second=issue(a,next(in,wall));
        checked(first.length==43&&second.length==43&&!Arrays.equals(first,second));
        char[] replay=second.clone(),wrongTrust=second.clone(),wrongOtp=second.clone();
        a.close();String fresh=next(in,wall);
        try{recover(origin,"0".repeat(64),wrongTrust,fresh,wall);throw new AssertionError("Wrong trust");}catch(IOException denied){}
        try{recover(origin,pin,first,fresh,wall);throw new AssertionError("Replaced code");}catch(IOException denied){}
        try{recover(origin,pin,wrongOtp,fresh.equals("000000")?"111111":"000000",wall);throw new AssertionError("MFA bypassed");}catch(IOException denied){}
        recover(origin,pin,second,fresh,wall);
        try{recover(origin,pin,replay,fresh,wall);throw new AssertionError("Replay accepted");}catch(IOException denied){}
        try{b.verify();throw new AssertionError("Old Staff proof accepted");}catch(IOException denied){}
        b.close();fresh=next(in,wall);
        try{login(origin,pin,OLD,fresh,wall);throw new AssertionError("Old passphrase accepted");}catch(IOException denied){}
        try(LocalStaffConnection c=login(origin,pin,NEW,fresh,wall)){
            checked(c.role().equals("volunteer")&&c.handle().equals(HANDLE));c.verify();
        }
        System.out.println("PORTABLE_STAFF_RECOVERY_PASSED");
    }
}
