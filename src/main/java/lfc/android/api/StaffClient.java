package lfc.android.api;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Staff-native proof realm and exact scope. Credentials remain memory-only. */
public final class StaffClient implements AutoCloseable {
    private final StaffTransport console,offline;
    private final String org,event;
    private String staff,reg,actor;
    private AccountConnection gateway;
    public StaffClient(String consoleOrigin,String offlineOrigin,String org,String event,String ca)throws Exception{
        this.org=RegistrationTransport.id(org);this.event=RegistrationTransport.id(event);
        console=new StaffTransport(consoleOrigin,org,event,ca);offline=new StaffTransport(offlineOrigin,org,event,ca);
    }
    public StaffClient(BenchSession scope,java.util.function.BooleanSupplier valid)throws Exception{
        lfc.bench.BenchProfile p=scope.profile();org=p.org();event=p.event();
        console=new StaffTransport(p.origin("port_console"),org,event,p.certificateBase64(),true,valid);
        offline=new StaffTransport(p.origin("port_offline"),org,event,p.certificateBase64(),true,valid);
    }
    public StaffClient(AccountConnection connection){
        gateway=connection;org=connection.org();event=connection.event();
        console=new StaffTransport(connection);offline=new StaffTransport(connection);
    }
    private static Map<String,Object> fields(Object... pairs){
        Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i<pairs.length;i+=2)m.put((String)pairs[i],pairs[i+1]);return m;
    }
    public synchronized boolean connected(){return actor!=null&&(gateway!=null?gateway.active():staff!=null&&reg!=null);}
    public synchronized String actor(){if(!connected())throw new IllegalStateException("Staff not verified");return actor;}
    public String org(){return org;}public String event(){return event;}
    public synchronized Map<String,Object> connect(String staffProof,String regProof)throws IOException{
        if(gateway!=null)throw new IOException("Use the verified account connection.");
        close();return establish(RegistrationTransport.proof(staffProof),RegistrationTransport.proof(regProof));
    }
    public synchronized Map<String,Object> connectGateway()throws IOException{
        if(gateway==null||!gateway.active()||actor!=null)throw new IOException("Fresh verified staff connection required.");
        return establish(null,null);
    }
    private Map<String,Object> establish(String st,String rt)throws IOException{
        Map<String,Object> response=console.console("session-info",st,null,Collections.<String,Object>emptyMap());
        if(!Boolean.TRUE.equals(response.get("staff_mfa"))||!org.equals(response.get("org_id"))||!event.equals(response.get("event_id"))||
            !(response.get("scope_hints") instanceof List)||!(response.get("actor_id") instanceof String))throw new IOException("Staff proof/scope unavailable");
        String who=RegistrationTransport.id((String)response.get("actor_id"));
        if(gateway!=null&&!who.equals(gateway.actor()))throw new IOException("Owning staff actor mismatch.");
        staff=st;reg=rt;actor=who;return response;
    }
    private void guard()throws IOException{if(!connected())throw new IOException("Connect with verified native staff proof");}
    public synchronized Map<String,Object> session()throws IOException{guard();return console.console("session-info",staff,null,Collections.<String,Object>emptyMap());}
    public synchronized Workboard.View workboard()throws IOException{guard();return Workboard.parse(console.console("operations-dashboard",staff,null,Collections.<String,Object>emptyMap()),event);}
    public synchronized String advanceTask(Workboard.Task task,String target,boolean manager)throws IOException{
        return advanceTask(task,target,manager,()->true);
    }
    public synchronized String advanceTask(Workboard.Task task,String target,boolean manager,java.util.function.BooleanSupplier stillCurrent)throws IOException{
        guard();if(task==null||!task.permits(target,manager))throw new IllegalArgumentException("Invalid current task transition");
        if(stillCurrent==null||!stillCurrent.getAsBoolean())throw new IOException("Current task review required");
        Workboard.View current=workboard();
        if(!current.matches(task))throw new IOException("Owning task changed or workboard limited");
        guard();if(!stillCurrent.getAsBoolean())throw new IOException("Task review expired before dispatch");
        return Workboard.confirmed(console.console("task-advance",staff,null,fields("task",task.id,"expected",task.revision,"target",target)),target);
    }
    public synchronized StaffOperations.Program program()throws IOException{guard();return StaffOperations.program(console.console("program-admin",staff,null,Collections.<String,Object>emptyMap()));}
    public synchronized StaffOperations.Vendors vendors()throws IOException{guard();return StaffOperations.vendors(console.console("vendor-admin",staff,null,Collections.<String,Object>emptyMap()));}
    public synchronized Map<String,Object> shifts()throws IOException{guard();return console.console("shifts",staff,null,Collections.<String,Object>emptyMap());}
    public synchronized Map<String,Object> applyShift(String shift)throws IOException{guard();return console.console("shift-apply",staff,null,fields("shift",RegistrationTransport.id(shift)));}
    public synchronized StaffShifts.View shiftView()throws IOException{return StaffShifts.parse(shifts());}
    public synchronized StaffShifts.Request requestShift(StaffShifts.Shift reviewed,boolean confirmed)throws IOException{
        return requestShift(reviewed,confirmed,new java.util.function.BooleanSupplier(){public boolean getAsBoolean(){return true;}});
    }
    public synchronized StaffShifts.Request requestShift(StaffShifts.Shift reviewed,boolean confirmed,java.util.function.BooleanSupplier stillCurrent)throws IOException{
        guard();if(!confirmed||reviewed==null||stillCurrent==null||!stillCurrent.getAsBoolean())throw new IOException("Explicit current shift review required");
        StaffShifts.View current=shiftView();if(!current.matches(reviewed))throw new IOException("Owning shift changed or limited");
        guard();if(!stillCurrent.getAsBoolean())throw new IOException("Shift review expired before dispatch");return StaffShifts.confirmed(applyShift(reviewed.id));
    }
    private Map<String,Object> desk(String action,String resource,Map<String,Object> body,String operation)throws IOException{
        guard();return console.console("desk",staff,reg,fields("action",action,"resource",RegistrationTransport.id(resource),"body",body,"operation_id",RegistrationTransport.id(operation)));
    }
    public synchronized Map<String,Object> checkIn(String scanId,String operationId,String credential)throws IOException{
        if(credential==null||credential.isEmpty()||credential.length()>2048||!credential.matches("[A-Za-z0-9_.-]+"))throw new IllegalArgumentException("Invalid credential");
        Map<String,Object> reply=desk("checkin",scanId,fields("credential",credential),operationId);
        StaffAdmission.parse(reply);return reply;
    }
    public synchronized Map<String,Object> lookup(String attendee,String operation)throws IOException{return desk("lookup",attendee,Collections.<String,Object>emptyMap(),operation);}
    public synchronized Map<String,Object> reissue(String badge,String request,String operation)throws IOException{return desk("reissue",badge,fields("request_id",RegistrationTransport.id(request)),operation);}
    public synchronized Map<String,Object> enroll(String device)throws IOException{guard();return offline.offline(device,"enroll",staff,reg,Collections.<String,Object>emptyMap());}
    public synchronized Map<String,Object> lease(String device,int ttl)throws IOException{
        guard();if(ttl<1||ttl>28800)throw new IllegalArgumentException("Invalid lease TTL");
        return offline.offline(device,"lease",staff,reg,fields("ttl",ttl));
    }
    public synchronized Map<String,Object> sync(String device,Map<String,Object> lease,Map<String,Object> operation)throws IOException{
        guard();return offline.offline(device,"sync",staff,reg,fields("lease",lease,"operation",operation));
    }
    public synchronized Map<String,Object> revoke(String device)throws IOException{guard();return offline.offline(device,"revoke",staff,reg,Collections.<String,Object>emptyMap());}
    @Override public synchronized void close(){staff=null;reg=null;actor=null;if(gateway!=null)gateway.close();}
}
