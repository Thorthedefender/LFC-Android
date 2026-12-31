package lfc.android.api;

import java.io.IOException;
import java.util.*;

/** Presentation-only, actual wallet formatter; no payment calls or authority changes. */
public final class Round4ReceiptConsistencyTest {
    private static final String ID="11111111-1111-4111-8111-111111111111";
    private static Map<String,Object> receipt(){
        Map<String,Object> r=new LinkedHashMap<>();
        r.put("order_id",ID);r.put("currency","USD");r.put("status","confirmed");
        r.put("status_label","Registration confirmed");r.put("payment_status","captured");
        r.put("receipt_available",true);
        r.put("subtotal_minor",3000L);r.put("discount_minor",500L);r.put("tax_minor",250L);
        r.put("fee_minor",50L);r.put("total_minor",2800L);r.put("captured_minor",2800L);
        r.put("refunded_minor",0L);r.put("net_paid_minor",2800L);
        Map<String,Object> line=new LinkedHashMap<>();
        line.put("label","Weekend ticket");line.put("quantity",1L);line.put("subtotal_minor",3000L);
        line.put("discount_minor",500L);line.put("total_minor",2500L);
        r.put("items",Collections.singletonList(line));return r;
    }
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);System.out.println("PASS "+label);}
    private static void deny(Map<String,Object> row,String label)throws Exception{
        try{WalletData.receipt(row,ID);}catch(IOException denied){System.out.println("PASS "+label);return;}
        throw new AssertionError(label);
    }
    @SuppressWarnings("unchecked")
    private static Map<String,Object> line(Map<String,Object> r){return ((List<Map<String,Object>>)r.get("items")).get(0);}
    public static void main(String[] args)throws Exception{
        if(args.length==1){
            Object value=Json.parse(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[0])));
            if(!(value instanceof Map))throw new IOException("Expected owning test receipt");
            Map<?,?> row=(Map<?,?>)value;
            String rendered=WalletData.receipt(row,(String)row.get("order_id"));
            check(Boolean.TRUE.equals(row.get("receipt_available"))==rendered.contains("Authoritative TEST receipt"),"actual owning receipt rendered");
            return;
        }
        Map<String,Object> r=receipt();
        check(WalletData.receipt(r,ID).contains("Authoritative TEST receipt"),"consistent paid receipt");
        r=receipt();r.put("status","pending");r.put("status_label","Awaiting payment confirmation");deny(r,"pending cannot claim final receipt");
        r=receipt();r.put("total_minor",2801L);deny(r,"order amount mismatch denied");
        r=receipt();r.put("net_paid_minor",2799L);deny(r,"net paid mismatch denied");
        r=receipt();line(r).put("total_minor",2501L);deny(r,"line amount mismatch denied");
        r=receipt();line(r).put("quantity",0L);deny(r,"zero quantity denied");
        r=receipt();r.put("captured_minor",2799L);r.put("net_paid_minor",2799L);deny(r,"incomplete capture denied");
        r=receipt();r.put("payment_status","refunded");r.put("refunded_minor",100L);r.put("net_paid_minor",2700L);deny(r,"partial refund cannot claim fully refunded state");
        r=receipt();r.put("refunded_minor",100L);r.put("net_paid_minor",2700L);
        check(WalletData.receipt(r,ID).contains("net paid: USD 27.00"),"valid partially refunded capture");
        r=receipt();r.put("payment_status","refunded");r.put("refunded_minor",2800L);r.put("net_paid_minor",0L);
        check(WalletData.receipt(r,ID).contains("net paid: USD 0.00"),"valid full refund");
        r=receipt();r.put("receipt_available",false);r.put("status","pending");r.put("payment_status","pending");
        check(!WalletData.receipt(r,ID).contains("Authoritative TEST receipt"),"unavailable still withholds amounts");
    }
}
