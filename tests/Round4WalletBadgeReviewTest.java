package lfc.android.api;

import java.util.*;

/** Portable wallet projection checks. No credential fetch or payment operation. */
public final class Round4WalletBadgeReviewTest {
    private static final String ID="11111111-1111-4111-8111-111111111111",
        HOLD="22222222-2222-4222-8222-222222222222",
        OTHER="33333333-3333-4333-8333-333333333333";
    private static Map<String,Object> map(Object... values){
        Map<String,Object> r=new LinkedHashMap<>();
        for(int i=0;i<values.length;i+=2)r.put((String)values[i],values[i+1]);
        return r;
    }
    private static Map<String,Object> receipt(){
        return map("order_id",ID,"currency","USD","status","confirmed","status_label","Registration confirmed",
            "payment_status","captured","receipt_available",true,"subtotal_minor",2000L,"discount_minor",0L,
            "tax_minor",0L,"fee_minor",0L,"total_minor",2000L,"captured_minor",2000L,"refunded_minor",0L,
            "net_paid_minor",2000L,"items",Collections.singletonList(map("label","Fixture ticket","quantity",2L,
                "subtotal_minor",2000L,"discount_minor",0L,"total_minor",2000L)));
    }
    private static Map<String,Object> lines(String order,String state,Object... rows){
        return map("order_id",order,"state",state,"lines",Arrays.asList(rows));
    }
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);System.out.println("PASS "+label);}
    private static void hold(Map<String,Object> r,Map<String,Object> lines,String label)throws Exception{
        WalletData.ReviewedReceipt view=WalletData.reviewedReceipt(r,ID,lines);
        check(view.slots.isEmpty()&&view.text.contains("Authoritative TEST receipt")&&
            view.text.contains("Badge choices unavailable; refresh this order."),label);
    }
    public static void main(String[] args)throws Exception{
        if(args.length==2){
            Object value=Json.parse(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[0])));
            if(!(value instanceof Map))throw new AssertionError("Expected receipt and lines");
            Map<?,?> m=(Map<?,?>)value;
            Map<?,?> receipt=(Map<?,?>)m.get("receipt"),lines=(Map<?,?>)m.get("lines");
            WalletData.ReviewedReceipt read=WalletData.reviewedReceipt(receipt,(String)receipt.get("order_id"),lines);
            int count=("free".equals(args[1])||"paid".equals(args[1]))?1:0;
            check(read.slots.size()==count,"actual owning receipt and badge choices: "+args[1]);
            if(args[1].contains("refund"))check(read.text.contains("review admission after a refund"),"actual refund explanation");
            return;
        }
        Map<String,Object> r=receipt(),one=map("hold_id",HOLD,"quantity",2L);
        WalletData.ReviewedReceipt ok=WalletData.reviewedReceipt(r,ID,lines(ID,"confirmed",one));
        check(ok.slots.size()==2&&ok.slots.get(1).hold.equals(HOLD)&&ok.slots.get(1).number==2,"exact slot references preserved");
        hold(r,lines(OTHER,"confirmed",one),"different order held");
        hold(r,lines(ID,"pending",one),"changed order state held");
        hold(r,lines(ID,"confirmed",map("hold_id",HOLD,"quantity",1L)),"changed quantity held");
        hold(r,lines(ID,"confirmed",map("hold_id",HOLD,"quantity",1L),map("hold_id",HOLD,"quantity",1L)),"duplicate hold held");
        hold(r,lines(ID,"confirmed",map("hold_id",HOLD,"quantity",true)),"invalid quantity held");
        hold(r,lines(ID,"confirmed",map("hold_id","not-an-id","quantity",2L)),"invalid reference held");
        hold(r,lines(ID,"confirmed"),"missing ticket lines held");
        hold(r,null,"missing owning observation held");
        r=receipt();r.put("refunded_minor",200L);r.put("net_paid_minor",1800L);
        WalletData.ReviewedReceipt partial=WalletData.reviewedReceipt(r,ID,lines(ID,"confirmed",one));
        check(partial.slots.isEmpty()&&partial.text.contains("review admission after a refund"),"partial refund held");
        r=receipt();r.put("refunded_minor",2000L);r.put("net_paid_minor",0L);r.put("payment_status","refunded");
        WalletData.ReviewedReceipt full=WalletData.reviewedReceipt(r,ID,lines(ID,"confirmed",one));
        check(full.slots.isEmpty()&&full.text.contains("review admission after a refund"),"full refund held");
        r=receipt();r.put("receipt_available",false);r.put("status","pending");r.put("payment_status","pending");
        WalletData.ReviewedReceipt pending=WalletData.reviewedReceipt(r,ID,lines(ID,"confirmed",one));
        check(pending.slots.isEmpty()&&pending.text.contains("Receipt not yet available"),"pending receipt cannot acquire badge choices");
    }
}
