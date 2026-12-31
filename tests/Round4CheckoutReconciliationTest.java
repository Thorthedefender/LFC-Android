package lfc.android.api;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** The same final-receipt check used before AttendeeFlow releases stable checkout IDs. */
public final class Round4CheckoutReconciliationTest {
    private static AttendeeFlow.Review review(Map<?,?> receipt)throws IOException{
        Map<String,Object> values=new LinkedHashMap<>();
        values.put("order_id",receipt.get("order_id")); values.put("currency","USD");
        values.put("state","pending");values.put("total_minor",receipt.get("total_minor"));
        return new AttendeeFlow.Review(values,(String)receipt.get("order_id"));
    }
    private static void allowed(Map<?,?> row,AttendeeFlow.Review review,String expected,String note)throws Exception{
        if(!expected.equals(AttendeeFlow.finalState(row,review)))throw new AssertionError(note);
        System.out.println("PASS "+note);
    }
    private static void denied(Map<?,?> row,AttendeeFlow.Review review,String note)throws Exception{
        try{AttendeeFlow.finalState(row,review);}catch(IOException expected){System.out.println("PASS "+note);return;}
        throw new AssertionError(note);
    }
    @SuppressWarnings("unchecked")
    public static void main(String[] args)throws Exception{
        Object raw=Json.parse(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[0])));
        if(!(raw instanceof Map))throw new IOException("Expected owning TEST receipt");
        Map<String,Object> row=new LinkedHashMap<>((Map<String,Object>)raw);
        AttendeeFlow.Review review=review(row);
        if(!Boolean.TRUE.equals(row.get("receipt_available"))){
            denied(row,review,"pending attempt remains unresolved");
            for(String state:new String[]{"cancelled","expired"}){
                Map<String,Object> closed=new LinkedHashMap<>(row);
                closed.put("status",state);closed.put("payment_status","unavailable");
                allowed(closed,review,state,"closed "+state);
                closed.put("captured_minor",1L);closed.put("net_paid_minor",1L);
                denied(closed,review,"closed order claiming money denied");
            }
            return;
        }
        allowed(row,review,"confirmed","actual owning "+args[1]+" receipt final");
        Map<String,Object> mismatch=new LinkedHashMap<>(row);
        mismatch.put("order_id","11111111-1111-4111-8111-111111111111");denied(mismatch,review,"wrong order denied");
        mismatch=new LinkedHashMap<>(row);mismatch.put("total_minor",review.total+1);denied(mismatch,review,"wrong reviewed total denied");
        mismatch=new LinkedHashMap<>(row);mismatch.put("subtotal_minor",((Long)row.get("subtotal_minor"))+1);denied(mismatch,review,"inconsistent subtotal denied");
        if("partial-refund".equals(args[1])){
            mismatch=new LinkedHashMap<>(row);mismatch.put("payment_status","refunded");
            denied(mismatch,review,"partial refund mislabeled fully refunded denied");
        }
        if("full-refund".equals(args[1])){
            mismatch=new LinkedHashMap<>(row);mismatch.put("payment_status","captured");
            denied(mismatch,review,"full refund mislabeled captured denied");
            mismatch=new LinkedHashMap<>(row);mismatch.put("refunded_minor",review.total-1);mismatch.put("net_paid_minor",1L);
            denied(mismatch,review,"partial refund with fully refunded label denied");
        }
    }
}
