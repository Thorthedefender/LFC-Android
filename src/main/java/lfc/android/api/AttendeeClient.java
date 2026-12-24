package lfc.android.api;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Native attendee operations against Reg only. Proof and short-lived session are in memory. */
public final class AttendeeClient implements AutoCloseable {
    private final RegistrationTransport transport;
    private String proof,session;
    private boolean localSession;
    private AccountConnection gateway;
    public AttendeeClient(String origin,String org,String event,String ca)throws Exception{
        transport=new RegistrationTransport(origin,org,event,ca);
    }
    public AttendeeClient(BenchSession scope,java.util.function.BooleanSupplier valid)throws Exception{
        lfc.bench.BenchProfile p=scope.profile();
        transport=new RegistrationTransport(p.origin("port_attendee"),p.org(),p.event(),p.certificateBase64(),true,valid);
    }
    public AttendeeClient(AccountConnection connection){
        gateway=connection;transport=new RegistrationTransport(connection);
    }
    private static Map<String,Object> fields(Object... pairs){
        Map<String,Object> out=new LinkedHashMap<>();
        for(int i=0;i<pairs.length;i+=2)out.put((String)pairs[i],pairs[i+1]);
        return out;
    }
    private Map<String,Object> call(String operation,Object... pairs)throws IOException{
        if(!connected())throw new IOException("Connect with a verified test proof first");
        Map<String,Object> body=fields(pairs);if(!localSession)body.put("session",session);
        return transport.post(operation,proof,body);
    }
    public synchronized boolean connected(){return localSession?gateway!=null&&gateway.localAttendee()&&gateway.active():session!=null&&(gateway!=null?gateway.active():proof!=null);}
    public synchronized void connect(String syntheticProof)throws IOException{
        if(gateway!=null)throw new IOException("Use the already verified account connection.");
        logout();
        establish(RegistrationTransport.proof(syntheticProof));
    }
    public synchronized void connectGateway()throws IOException{
        if(gateway==null||!gateway.active()||session!=null||localSession)throw new IOException("Fresh verified account connection required.");
        if(gateway.localAttendee()){gateway.verifyLocalAccount();localSession=true;return;}
        establish(null);
    }
    private void establish(String p)throws IOException{
        if(!"verified".equals(transport.post("onboard",p,Collections.<String,Object>emptyMap()).get("state")))throw new IOException("Verification failed");
        Map<String,Object> result=transport.post("session-open",p,Collections.<String,Object>emptyMap());
        Object secret=result.get("session"),expiry=result.get("expires_at_epoch");
        if(!(secret instanceof String)||!((String)secret).matches("[A-Za-z0-9_-]{43}")||!(expiry instanceof Long)||((Long)expiry)<=0)throw new IOException("Invalid session result");
        proof=p;session=(String)secret;
    }
    public synchronized Map<String,Object> catalog()throws IOException{return transport.catalog();}
    public synchronized Map<String,Object> profile()throws IOException{return call("profile-current");}
    public synchronized Map<String,Object> createProfile(String id,String name)throws IOException{
        if(name==null||name.trim().isEmpty()||name.length()>100)throw new IllegalArgumentException("Invalid display name");
        return call("profile-create","attendee_id",RegistrationTransport.id(id),"display_name",name);
    }
    public synchronized Map<String,Object> reserve(String id,String tier,int count,String discount)throws IOException{
        if(count<1||count>10)throw new IllegalArgumentException("Invalid quantity");
        return call("reserve","request_id",RegistrationTransport.id(id),"tier_id",RegistrationTransport.id(tier),"quantity",count,"discount_code",discount);
    }
    public synchronized Map<String,Object> createCart(String cart)throws IOException{return call("cart-create","cart_id",RegistrationTransport.id(cart));}
    public synchronized Map<String,Object> addHold(String cart,String hold)throws IOException{return call("cart-add","cart_id",RegistrationTransport.id(cart),"hold_id",RegistrationTransport.id(hold));}
    public synchronized Map<String,Object> removeHold(String cart,String hold)throws IOException{return call("cart-remove","cart_id",RegistrationTransport.id(cart),"hold_id",RegistrationTransport.id(hold));}
    public synchronized Map<String,Object> checkout(String cart,String order)throws IOException{return call("checkout","cart_id",RegistrationTransport.id(cart),"order_id",RegistrationTransport.id(order));}
    public synchronized Map<String,Object> syntheticPayment(String order,String payment)throws IOException{return call("test-payment","order_id",RegistrationTransport.id(order),"payment_id",RegistrationTransport.id(payment));}
    public synchronized Map<String,Object> history()throws IOException{return call("history");}
    public synchronized Map<String,Object> receipt(String order)throws IOException{return call("receipt","order_id",RegistrationTransport.id(order));}
    public synchronized Map<String,Object> orderLines(String order)throws IOException{return call("order-lines","order_id",RegistrationTransport.id(order));}
    public synchronized Map<String,Object> badge(String order,String hold,int slot)throws IOException{
        if(slot<1)throw new IllegalArgumentException("Invalid badge slot");
        return call("badge-issue","order_id",RegistrationTransport.id(order),"hold_id",RegistrationTransport.id(hold),"slot",slot);
    }
    public synchronized String beginRecovery()throws IOException{
        if(localSession)throw new IOException("Local attendee account recovery requires the owning account flow.");
        if(!connected())throw new IOException("Connect with a verified test proof first");
        Object result=transport.post("recovery-begin",proof,Collections.<String,Object>emptyMap()).get("challenge");
        if(!(result instanceof String)||!((String)result).matches("[A-Za-z0-9_-]{43}"))throw new IOException("Invalid recovery challenge");
        return (String)result;
    }
    public synchronized void finishRecovery(String challenge,String independentlyVerifiedProof)throws IOException{
        if(gateway!=null)throw new IOException("Reconnect through local account recovery; no provider proof entry.");
        if(challenge==null||!challenge.matches("[A-Za-z0-9_-]{43}"))throw new IllegalArgumentException("Invalid recovery challenge");
        String next=RegistrationTransport.proof(independentlyVerifiedProof);
        if(!"recovered".equals(transport.post("recovery-complete",next,fields("challenge",challenge)).get("state")))throw new IOException("Recovery denied");
        proof=null;session=null;
        connect(next);
    }
    /** Clear local credentials even if TLS logout is unavailable; server expiry remains bounded. */
    public synchronized void logout(){
        try{if(connected()&&!localSession)call("session-close");}catch(IOException ignored){}
        finally{proof=null;session=null;localSession=false;if(gateway!=null)gateway.close();}
    }
    @Override public void close(){logout();}
}
