package lfc.android.api;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Exact checkout replay and final receipt projection, shared by actual Android flow. */
public final class Round4CheckoutReplayTest {
    private static final String ORDER="00000000-0000-4000-8000-000000000001";
    private static final String CART="00000000-0000-4000-8000-000000000002";
    private static final String OTHER="00000000-0000-4000-8000-000000000003";
    private static Map<String,Object> checkout(String state,long total){
        Map<String,Object> row=new LinkedHashMap<>();row.put("order_id",ORDER);row.put("cart_id",CART);
        row.put("state",state);row.put("currency","USD");row.put("total_minor",total);return row;
    }
    private static Map<String,Object> closed(String state){
        Map<String,Object> row=new LinkedHashMap<>();row.put("order_id",ORDER);row.put("status",state);
        row.put("currency","USD");row.put("total_minor",1000L);row.put("receipt_available",false);
        row.put("payment_status","unavailable");row.put("captured_minor",0L);row.put("refunded_minor",0L);row.put("net_paid_minor",0L);return row;
    }
    private static void require(boolean ok,String note){if(!ok)throw new AssertionError(note);}
    interface Check{void run()throws Exception;}
    private static void denied(Check check)throws Exception{try{check.run();}catch(IOException expected){return;}throw new AssertionError("Unexpected acceptance");}
    @SuppressWarnings("unchecked")
    public static void main(String[] args)throws Exception{
        if(args.length==2){
            Map<String,Object> row=(Map<String,Object>)Json.parse(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[0])));
            Map<String,Object> read=(Map<String,Object>)row.get("checkout"),receipt=(Map<String,Object>)row.get("receipt");
            AttendeeFlow.Review review=AttendeeFlow.Review.checkout(read,(String)read.get("order_id"),(String)read.get("cart_id"));
            require(args[1].equals(review.state),"Actual owning replay state");
            if("pending".equals(args[1])){
                require(review.paymentRequired(),"Pending review requires explicit payment");denied(()->AttendeeFlow.finalState(receipt,review));
            }else{
                require(!review.paymentRequired(),"Terminal replay never enables payment");
                require(args[1].equals(AttendeeFlow.finalState(receipt,review)),"Exact final receipt required");
            }
            System.out.println("PASS actual owning checkout replay "+args[1]);return;
        }
        int pass=0;
        Check[] checks=new Check[]{
            ()->{AttendeeFlow.Review r=AttendeeFlow.Review.checkout(checkout("expired",1000),ORDER,CART);require(!r.paymentRequired()&&r.nextStep().contains("expired"),"Expired replay visible, no payment");require("expired".equals(AttendeeFlow.finalState(closed("expired"),r)),"Exact expired receipt");},
            ()->{AttendeeFlow.Review r=AttendeeFlow.Review.checkout(checkout("cancelled",1000),ORDER,CART);require(!r.paymentRequired()&&r.nextStep().contains("cancelled"),"Cancelled replay visible, no payment");require("cancelled".equals(AttendeeFlow.finalState(closed("cancelled"),r)),"Exact cancelled receipt");},
            ()->{AttendeeFlow.Review r=AttendeeFlow.Review.checkout(checkout("expired",1000),ORDER,CART);denied(()->AttendeeFlow.finalState(closed("cancelled"),r));},
            ()->{AttendeeFlow.Review r=AttendeeFlow.Review.checkout(checkout("cancelled",1000),ORDER,CART);Map<String,Object> bad=closed("cancelled");bad.put("captured_minor",1L);bad.put("net_paid_minor",1L);denied(()->AttendeeFlow.finalState(bad,r));},
            ()->{denied(()->AttendeeFlow.Review.checkout(checkout("pending",1000),OTHER,CART));denied(()->AttendeeFlow.Review.checkout(checkout("pending",1000),ORDER,OTHER));},
            ()->{denied(()->AttendeeFlow.Review.checkout(checkout("pending",0),ORDER,CART));denied(()->AttendeeFlow.Review.checkout(checkout("conflict",1000),ORDER,CART));},
            ()->{AttendeeFlow.Review r=AttendeeFlow.Review.checkout(checkout("confirmed",1000),ORDER,CART);require(!r.paymentRequired()&&r.nextStep().contains("receipt"),"Already confirmed paid order needs receipt, not payment");},
            ()->{AttendeeFlow.Review r=AttendeeFlow.Review.checkout(checkout("pending",1000),ORDER,CART);require(r.paymentRequired()&&r.nextStep().contains("confirm synthetic payment"),"Pending checkout explicit confirmation");},
            ()->{AttendeeFlow.Review r=AttendeeFlow.Review.checkout(checkout("pending",1000),ORDER,CART);
                Map<String,Object> pending=closed("pending");pending.put("payment_status","pending");
                require(AttendeeFlow.Review.refreshed(pending,r).paymentRequired(),"Exact coherent pending receipt");
                pending.put("payment_status","captured");denied(()->AttendeeFlow.Review.refreshed(pending,r));
                pending.put("payment_status","pending");pending.put("captured_minor",1L);denied(()->AttendeeFlow.Review.refreshed(pending,r));},
            ()->{AttendeeFlow.Review r=AttendeeFlow.Review.checkout(checkout("pending",1000),ORDER,CART);
                AttendeeFlow.Review result=AttendeeFlow.Review.refreshed(closed("cancelled"),r);
                require(!result.paymentRequired()&&"cancelled".equals(result.state),"Final refresh");
                denied(()->AttendeeFlow.Review.refreshed(closed("expired"),result));
                Map<String,Object> wrong=closed("cancelled");wrong.put("order_id",OTHER);denied(()->AttendeeFlow.Review.refreshed(wrong,r));
                wrong.put("order_id",ORDER);wrong.put("total_minor",1001L);denied(()->AttendeeFlow.Review.refreshed(wrong,r));}
        };
        for(Check check:checks){check.run();pass++;}
        System.out.println(pass+"/"+checks.length+" checks");
    }
}
