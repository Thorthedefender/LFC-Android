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
    }
}
