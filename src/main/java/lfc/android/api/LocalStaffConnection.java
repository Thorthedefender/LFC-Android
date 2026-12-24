package lfc.android.api;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.function.LongSupplier;

/** Invitation-only disposable native Staff session. No paired or Registration proof. */
public final class LocalStaffConnection implements AutoCloseable {
    private final AccountConnection transport;
    private final LongSupplier wall,tick;
    private String org,event,actor,handle,role,token;
    private Set<String> hints=Collections.emptySet();
    private long expiry,start,deadline;

    private LocalStaffConnection(String endpoint,String pin,LongSupplier wall,LongSupplier tick)throws Exception{
        this.wall=wall;this.tick=tick;
        transport=AccountConnection.localStaffTransport(endpoint,pin,wall,tick);
    }

    public static LocalStaffConnection login(String endpoint,String pin,String handle,char[] password,char[] otp,
            LongSupplier wall,LongSupplier tick)throws Exception{
        LocalStaffConnection c=null;boolean success=false;
        try{
            if(handle==null||!handle.toLowerCase(Locale.ROOT).matches("test-[a-z0-9][a-z0-9._-]{2,31}"))
                throw new IOException("Synthetic test handle required.");
            c=new LocalStaffConnection(endpoint,pin,wall,tick);c.status();
            Map<String,Object> data=new LinkedHashMap<>();
            data.put("handle",handle.toLowerCase(Locale.ROOT));
            data.put("password",AccountConnection.passphrase(password));data.put("otp",code(otp));
            Map<String,Object> reply=c.call("login",null,data);
            String proof=text(reply,"access_token");
            if(!proof.matches("[A-Za-z0-9_-]{43}"))throw denied();
            c.token=proof;c.accept(reply,true);
            if(!c.handle.equals(handle.toLowerCase(Locale.ROOT)))throw denied();
            c.verify();success=true;return c;
        }finally{
            wipe(password);wipe(otp);if(!success&&c!=null)c.close();
        }
    }

    private static String code(char[] value)throws IOException{
        if(value==null||value.length!=6)throw new IOException("Six-digit authenticator code required.");
        for(char c:value)if(c<'0'||c>'9')throw new IOException("Six-digit authenticator code required.");
        return new String(value);
    }
    private static void wipe(char[] value){if(value!=null)Arrays.fill(value,'\0');}
    private static IOException denied(){return new IOException("Verified synthetic Staff context denied.");}
    private static String text(Map<?,?> row,String name)throws IOException{
        Object v=row.get(name);if(!(v instanceof String))throw denied();return (String)v;
    }
    private static long number(Map<?,?> row,String name)throws IOException{
        Object v=row.get(name);if(!(v instanceof Long))throw denied();return (Long)v;
    }
    private static void exact(Map<?,?> row,String... fields)throws IOException{
        if(!row.keySet().equals(new HashSet<String>(Arrays.asList(fields))))throw denied();
    }
    private static String id(Map<?,?> row,String field)throws IOException{
        String s=text(row,field);if(!s.matches("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}"))throw denied();return s;
    }
    private static Set<String> scopes(Object raw)throws IOException{
        if(!(raw instanceof List)||((List<?>)raw).size()>128)throw denied();
        Set<String> values=new HashSet<>();
        for(Object v:(List<?>)raw)
            if(!(v instanceof String)||!((String)v).matches("[a-z][a-z0-9.-]{1,99}")||!values.add((String)v))throw denied();
        return Collections.unmodifiableSet(values);
    }
    private Map<String,Object> call(String route,String proof,Map<String,Object> data)throws IOException{
        return transport.localStaffRequest(route,proof,data==null?null:CanonicalRequest.encode(data,4096));
    }
    private void status()throws IOException{
        Map<String,Object> r=call("status",null,null);
        exact(r,"profile","client","realm","account_login","invitation_only","mfa","scope","session_persistent","production_authorized");
        if(!"synthetic-test".equals(r.get("profile"))||!"android-staff".equals(r.get("client"))||!"staff".equals(r.get("realm"))||
            !Boolean.TRUE.equals(r.get("account_login"))||!Boolean.TRUE.equals(r.get("invitation_only"))||!"totp".equals(r.get("mfa"))||
            !Boolean.FALSE.equals(r.get("session_persistent"))||!Boolean.FALSE.equals(r.get("production_authorized"))||
            !(r.get("scope") instanceof Map))throw denied();
        Map<?,?> s=(Map<?,?>)r.get("scope");exact(s,"org","event");org=id(s,"org");event=id(s,"event");
    }
    private void accept(Map<String,Object> r,boolean first)throws IOException{
        Set<String> fields=new HashSet<>(Arrays.asList("actor_id","handle","client","realm","org","event","role","staff_mfa","scope_hints","expires_at_epoch","remaining_seconds"));
        if(first)fields.add("access_token");
        if(!r.keySet().equals(fields)||!"android-staff".equals(r.get("client"))||!"staff".equals(r.get("realm"))||
            !org.equals(id(r,"org"))||!event.equals(id(r,"event"))||!Boolean.TRUE.equals(r.get("staff_mfa")))throw denied();
        String a=id(r,"actor_id"),h=text(r,"handle"),ro=text(r,"role");
        if(!h.matches("test-[a-z0-9][a-z0-9._-]{2,31}")||!ro.matches("volunteer|registration-desk|badge-operator"))throw denied();
        Set<String> hs=scopes(r.get("scope_hints"));
        long limit=number(r,"expires_at_epoch"),remaining=number(r,"remaining_seconds"),now=wall.getAsLong(),t=tick.getAsLong();
        if(remaining<1||remaining>900||limit<=now||limit-now>905||t<0)throw denied();
        if(first){
            actor=a;handle=h;role=ro;hints=hs;expiry=limit;start=t;deadline=t+Math.min(remaining,limit-now)*1000;
        }else{
            if(!a.equals(actor)||!h.equals(handle)||!ro.equals(role)||!hs.equals(hints)||limit!=expiry||t<start)throw denied();
            deadline=Math.min(deadline,t+Math.min(remaining,limit-now)*1000);
        }
    }
    public synchronized boolean active(){long t=tick.getAsLong();return token!=null&&wall.getAsLong()<expiry&&t>=start&&t<deadline;}
    public synchronized String handle(){return active()?handle:"";}
    public synchronized String role(){return active()?role:"";}
    public synchronized boolean shiftAccess(){return active()&&hints.contains("staff.shift.read");}
    public synchronized void verify()throws IOException{
        if(!active())throw denied();
        try{accept(call("account",token,Collections.emptyMap()),false);}
        catch(IOException ex){close();throw ex;}
    }
    public synchronized StaffShifts.View shifts()throws IOException{
        verify();if(!shiftAccess())throw denied();
        return StaffShifts.parse(call("console/shifts",token,Collections.emptyMap()));
    }
    public synchronized StaffShifts.Request apply(StaffShifts.Shift selected)throws IOException{
        StaffShifts.View current=shifts();
        if(!current.matches(selected))throw new IOException("Shift changed. Refresh and select again.");
        return StaffShifts.confirmed(call("console/shift-apply",token,Collections.singletonMap("shift",selected.id)));
    }
    public synchronized void changePassword(char[] current,char[] next,char[] otp)throws IOException{
        try{
            verify();Map<String,Object> data=new LinkedHashMap<>();
            data.put("current_password",AccountConnection.passphrase(current));data.put("new_password",AccountConnection.passphrase(next));data.put("otp",code(otp));
            Map<String,Object> r=call("change-password",token,data);exact(r,"state","login_required");
            if(!"password-changed".equals(r.get("state"))||!Boolean.TRUE.equals(r.get("login_required")))throw denied();
        }finally{wipe(current);wipe(next);wipe(otp);close();}
    }
    private static final String RECOVERY_CONTRACT="973af2af24e53a80f518fb2d9186def4fde897fe1670a1acc8f2c9cd8bc472f0";
    private Map<String,Object> recovery(String route,String proof,Map<String,Object> fields)throws IOException{
        return transport.localStaffRecoveryRequest(route,proof,fields==null?null:CanonicalRequest.encode(fields,4096));
    }
    private void recoveryStatus()throws IOException{
        Map<String,Object> row=recovery("status",null,null);
        exact(row,"profile","client","realm","contract_sha256","scope","mfa","mfa_reset","production_authorized");
        if(!"synthetic-test".equals(row.get("profile"))||!"android-staff".equals(row.get("client"))||
            !"staff".equals(row.get("realm"))||!RECOVERY_CONTRACT.equals(row.get("contract_sha256"))||
            !"totp".equals(row.get("mfa"))||!Boolean.FALSE.equals(row.get("mfa_reset"))||
            !Boolean.FALSE.equals(row.get("production_authorized"))||!(row.get("scope") instanceof Map))throw denied();
        Map<?,?> scope=(Map<?,?>)row.get("scope");exact(scope,"org","event");
        if(!org.equals(id(scope,"org"))||!event.equals(id(scope,"event")))throw denied();
    }
    /** Caller must clear the single-display code. No credential is persisted. */
    public synchronized char[] issueRecovery(char[] password,char[] otp)throws IOException{
        try{
            verify();recoveryStatus();Map<String,Object> fields=new LinkedHashMap<>();
            fields.put("current_password",AccountConnection.passphrase(password));fields.put("otp",code(otp));
            Map<String,Object> reply=recovery("issue",token,fields);exact(reply,"client","recovery_code","expires_at_epoch");
            String value=text(reply,"recovery_code");long expiry=number(reply,"expires_at_epoch"),now=wall.getAsLong();
            if(!"android-staff".equals(reply.get("client"))||!value.matches("[A-Za-z0-9_-]{43}")||expiry<=now||expiry-now>86405)
                throw denied();
            return value.toCharArray();
        }finally{wipe(password);wipe(otp);}
    }
    public static void recover(String endpoint,String pin,String handle,char[] recoveryCode,char[] password,char[] otp,
            LongSupplier wall,LongSupplier tick)throws Exception{
        LocalStaffConnection c=null;
        try{
            if(handle==null||!handle.toLowerCase(Locale.ROOT).matches("test-[a-z0-9][a-z0-9._-]{2,31}")||
               recoveryCode==null||!new String(recoveryCode).matches("[A-Za-z0-9_-]{43}"))throw denied();
            c=new LocalStaffConnection(endpoint,pin,wall,tick);c.status();c.recoveryStatus();
            Map<String,Object> fields=new LinkedHashMap<>();fields.put("handle",handle.toLowerCase(Locale.ROOT));
            fields.put("recovery_code",new String(recoveryCode));fields.put("new_password",AccountConnection.passphrase(password));
            fields.put("otp",code(otp));
            Map<String,Object> reply=c.recovery("recover",null,fields);exact(reply,"state","login_required");
            if(!"password-recovered".equals(reply.get("state"))||!Boolean.TRUE.equals(reply.get("login_required")))throw denied();
        }finally{wipe(recoveryCode);wipe(password);wipe(otp);if(c!=null)c.close();}
    }
    @Override public synchronized void close(){
        String proof=token;token=null;actor=handle=role=null;hints=Collections.emptySet();expiry=deadline=start=0;
        if(proof!=null)try{call("logout",proof,Collections.emptyMap());}catch(IOException ignored){/* Local proof cleared. */}
        transport.close();
    }
}
