package lfc.android.api;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** Actual exact host TLS probe; synthetic credential material only. */
public final class LocalStaffAccountProbe {
    private static final String PASSWORD="Synthetic-only portable Staff passphrase";
    private static final String REPLACEMENT="Synthetic-only portable Staff changed passphrase";
    private static void require(boolean value){if(!value)throw new AssertionError("Staff local account invariant failed");}
    private static void wiped(char[] data){for(char c:data)require(c=='\0');}
    private static String next(BufferedReader in,AtomicLong wall)throws Exception{
        String line=in.readLine();if(line==null)throw new AssertionError("Missing controlled fixture time/code");
        String[] parts=line.split(" ",-1);require(parts.length==2&&parts[1].matches("[0-9]{6}"));
        wall.set(Long.parseLong(parts[0]));return parts[1];
    }
    private static void denied(Throwing task)throws Exception{boolean blocked=false;try{task.run();}catch(Exception expected){blocked=true;}require(blocked);}
    @FunctionalInterface private interface Throwing{void run()throws Exception;}
    private static LocalStaffConnection login(String origin,String pin,String handle,String password,String otp,AtomicLong wall)throws Exception{
        char[] p=password.toCharArray(),o=otp.toCharArray();
        try{return LocalStaffConnection.login(origin,pin,handle,p,o,wall::get,()->System.nanoTime()/1000000L);}
        finally{wiped(p);wiped(o);}
    }
    public static void main(String[] args)throws Exception{
        Object parsed=Json.parse(Files.readAllBytes(Paths.get(args[0])));require(parsed instanceof Map);
        Map<?,?> r=(Map<?,?>)parsed;String origin=(String)r.get("origin"),pin=(String)r.get("pin");
        AtomicLong wall=new AtomicLong();BufferedReader in=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.US_ASCII));
        String first=next(in,wall);
        if(args.length==2){denied(()->login(origin,pin,"test-portable-volunteer",PASSWORD,first,wall));System.out.println("ABSENT_DENIED");return;}
        String wrong=(pin.charAt(0)=='0'?"1":"0")+pin.substring(1);
        denied(()->login(origin,wrong,"test-portable-volunteer",PASSWORD,first,wall));
        LocalStaffConnection c=login(origin,pin,"test-portable-volunteer",PASSWORD,first,wall);
        try{
            require(c.active()&&"test-portable-volunteer".equals(c.handle())&&"volunteer".equals(c.role())&&c.shiftAccess());
            denied(()->login(origin,pin,"test-portable-volunteer",PASSWORD,first,wall));
            StaffShifts.View view=c.shifts();require(!view.limited&&view.shifts.size()==1);
            StaffShifts.Request requested=c.apply(view.shifts.get(0));require("pending".equals(requested.state));
            require(requested.id.equals(c.apply(view.shifts.get(0)).id));
            System.out.println("READY_ROTATE");System.out.flush();
            char[] p=PASSWORD.toCharArray(),n=REPLACEMENT.toCharArray(),o=next(in,wall).toCharArray();
            c.changePassword(p,n,o);wiped(p);wiped(n);wiped(o);require(!c.active());
            denied(c::verify);
            System.out.println("READY_RELOGIN");System.out.flush();
            String fresh=next(in,wall);
            denied(()->login(origin,pin,"test-portable-volunteer",PASSWORD,fresh,wall));
            try(LocalStaffConnection returned=login(origin,pin,"test-portable-volunteer",REPLACEMENT,fresh,wall)){
                require(returned.shiftAccess()&&returned.apply(returned.shifts().shifts.get(0)).id.equals(requested.id));
            }
            System.out.println("READY_DESK");System.out.flush();
            String desk=next(in,wall);
            try(LocalStaffConnection restricted=login(origin,pin,"test-portable-desk",PASSWORD,desk,wall)){
                require("registration-desk".equals(restricted.role())&&!restricted.shiftAccess());
                denied(restricted::shifts);restricted.verify();
            }
        }finally{c.close();}
        System.out.println("PORTABLE_STAFF_PASSED");
    }
}
