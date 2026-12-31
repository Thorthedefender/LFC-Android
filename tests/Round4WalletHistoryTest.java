package lfc.android.api;

import java.util.*;

/** Portable presentation-only checks using synthetic owning history rows. */
public final class Round4WalletHistoryTest {
    static Map<String,Object> row(String id,String state,long total){
        Map<String,Object> r=new LinkedHashMap<>();
        r.put("order_id",id);r.put("state",state);r.put("total_minor",total);return r;
    }
    static String id(int n){return String.format(Locale.ROOT,"%08x-0000-4000-8000-000000000001",n);}
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);System.out.println("PASS "+label);}
    public static void main(String[] args)throws Exception{
        List<WalletData.Order> rows=WalletData.orders(Arrays.asList(row(id(1),"confirmed",2500),row(id(2),"confirmed",2500),row(id(3),"pending",0),row(id(4),"expired",0),row(id(5),"cancelled",0)));
        check(rows.get(0).toString().contains(id(1))&&rows.get(1).toString().contains(id(2))&&!rows.get(0).toString().equals(rows.get(1).toString()),"same suffix and price remain distinguishable");
        check(rows.get(0).toString().contains("USD 25.00")&&rows.get(0).toString().contains("Confirmed"),"retains amount and recorded status");
        String s=WalletData.historySummary(rows,false);
        check(s.contains("5 orders")&&s.contains("2 confirmed")&&s.contains("1 pending")&&s.contains("1 expired")&&s.contains("1 cancelled"),"complete history counts");
        check(WalletData.historySummary(rows,true).contains("Limited")&&WalletData.historySummary(rows,true).contains("shown"),"partial history is not an account total");
        check(WalletData.historySummary(Collections.emptyList(),false).contains("No own orders"),"empty complete history");
        check(WalletData.historySummary(Collections.emptyList(),true).contains("Limited"),"empty limited history is not claimed complete");
        check(WalletData.orderIndex(rows,id(2))==1&&WalletData.orderIndex(rows,id(9))==-1&&WalletData.orderIndex(rows,null)==-1,"refresh preserves only exact available selection");
        check(rows.get(0).id.equals(id(1))&&rows.get(4).id.equals(id(5)),"display keeps provider order");
        String first="12345678-0000-4000-8000-000000000001",second="12345678-0000-4000-8000-000000000002";
        Map<String,Object> firstHold=new LinkedHashMap<>(),secondHold=new LinkedHashMap<>();
        firstHold.put("hold_id",first); firstHold.put("quantity",2L);
        secondHold.put("hold_id",second); secondHold.put("quantity",1L);
        List<WalletData.Slot> slots=WalletData.slots(Arrays.asList(firstHold,secondHold));
        check(!slots.get(0).toString().equals(slots.get(2).toString()),"same-prefix ticket slots distinguishable");
        check(slots.get(0).toString().contains(first)&&slots.get(2).toString().contains(second),"full existing hold references shown");
        check(slots.get(0).toString().startsWith("Slot 1")&&slots.get(1).toString().startsWith("Slot 2")&&slots.get(2).toString().startsWith("Slot 3"),"visible position unique within returned list");
        check(slots.get(0).hold.equals(first)&&slots.get(0).number==1&&slots.get(1).hold.equals(first)&&slots.get(1).number==2&&slots.get(2).hold.equals(second)&&slots.get(2).number==1,"original hold and ticket number preserved");
        check(WalletData.slots(Collections.emptyList()).isEmpty(),"empty ticket slot list remains empty");
        try{WalletData.slots(Arrays.asList(firstHold,firstHold));throw new AssertionError("Duplicate owning hold accepted");}
        catch(java.io.IOException expected){System.out.println("PASS duplicate owning hold denied");}
        Map<String,Object> receipt=new LinkedHashMap<>();
        receipt.put("order_id",id(1));receipt.put("currency","USD");
        receipt.put("receipt_available",true);receipt.put("status","confirmed");receipt.put("status_label","Confirmed");receipt.put("payment_status","captured");
        for(String field:new String[]{"subtotal_minor","discount_minor","tax_minor","fee_minor","total_minor","captured_minor","refunded_minor","net_paid_minor"})receipt.put(field,0L);
        receipt.put("subtotal_minor",3000L);receipt.put("discount_minor",500L);
        receipt.put("total_minor",2500L);receipt.put("captured_minor",2500L);receipt.put("net_paid_minor",2500L);
        Map<String,Object> line=new LinkedHashMap<>();
        line.put("label","Fixture weekend ticket");line.put("quantity",2L);
        line.put("subtotal_minor",3000L);line.put("discount_minor",500L);line.put("total_minor",2500L);
        receipt.put("items",Arrays.asList(line));
        String rendered=WalletData.receipt(receipt,id(1));
        check(rendered.contains("Line subtotal: USD 30.00")&&rendered.contains("Discount: USD 5.00")&&rendered.contains("Line total: USD 25.00"),"recorded line amounts visible separately");
        receipt.put("items",Collections.emptyList());
        check(WalletData.receipt(receipt,id(1)).contains("No recorded receipt line items."),"empty receipt lines explicit");
        receipt.put("receipt_available",false);
        String pending=WalletData.receipt(receipt,id(1));
        check(pending.contains("Receipt not yet available.")&&!pending.contains("No recorded receipt line items.")&&!pending.contains("Authoritative TEST receipt"),"unavailable receipt does not claim line or amount evidence");

    }
}
