package lfc.android.api;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

/** One in-memory online attempt. Only an exact terminal owning receipt releases it. */
public final class StaffAdmission {
    public static final class Attempt {
        public final String scan,operation;
        private final String credential;
        private Attempt(String credential){
            this.credential=credential;scan=UUID.randomUUID().toString();operation=UUID.randomUUID().toString();
        }
        public Map<String,Object> send(StaffClient client)throws IOException{return client.checkIn(scan,operation,credential);}
        public String references(){return "Scan reference: "+scan+"\nOperation reference: "+operation;}
    }
    public static final class Receipt {
        public final String delivery,state;
        private Receipt(String delivery,String state){this.delivery=delivery;this.state=state;}
        public boolean resolved(){
            return "confirmed".equals(state)||"already-confirmed".equals(state)||"invalid".equals(state)||
                "revoked-or-unknown".equals(state)||"not-admissible".equals(state);
        }
        public String describe(){
            if("confirmed".equals(state))return "Owning recorded confirmation for this scan; not permission for another admission.";
            if("already-confirmed".equals(state))return "No new admission; this badge was previously confirmed.";
            if(resolved())return "No new admission confirmed. Owning result: "+state+".";
            return "No new admission confirmed. "+(state==null?"Delivery: "+delivery:"Owning result: "+state)+". Retry the exact online scan.";
        }
    }
    private Attempt pending;
    public boolean pending(){return pending!=null;}
    public Attempt prepare(String credential){
        if(pending!=null)return pending;
        if(credential==null||!credential.matches("[A-Za-z0-9_.-]{1,2048}"))throw new IllegalArgumentException("Invalid credential");
        pending=new Attempt(credential);return pending;
    }
    public Receipt accept(Attempt attempt,Map<String,Object> reply)throws IOException{
        if(pending==null||pending!=attempt)throw new IOException("No matching online attempt");
        Receipt receipt=parse(reply);
        if(receipt.resolved())pending=null;
        return receipt;
    }
    public void clear(){pending=null;}
    public static Receipt parse(Map<String,Object> reply)throws IOException{
        if(reply==null)throw new IOException("Invalid check-in receipt");
        Object delivery=reply.get("delivery");
        if("responded".equals(delivery)){
            if(reply.size()!=2||!(reply.get("result") instanceof Map))throw new IOException("Invalid check-in receipt");
            Map<?,?> row=(Map<?,?>)reply.get("result");Object state=row.get("status");
            if(row.size()!=1||!(state instanceof String)||!(
                "confirmed".equals(state)||"already-confirmed".equals(state)||"invalid".equals(state)||
                "revoked-or-unknown".equals(state)||"not-admissible".equals(state)||"unavailable".equals(state)||"conflict".equals(state)))
                throw new IOException("Invalid owning check-in result");
            return new Receipt("responded",(String)state);
        }
        if(reply.size()!=1||!("pending".equals(delivery)||"unknown".equals(delivery)||"rejected".equals(delivery)||"conflict".equals(delivery)))
            throw new IOException("Invalid check-in delivery");
        return new Receipt((String)delivery,null);
    }
}
