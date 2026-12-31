package lfc.android.api;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Bounded owner-returned receipt and credential slot display rows. */
public final class WalletData {
    private WalletData(){}
    public static final class Order {
        public final String id,state;public final long total;
        Order(Map<?,?> row)throws IOException{id=RegistrationTransport.id(text(row,"order_id",36));state=text(row,"state",40);total=amount(row,"total_minor");if(!("pending".equals(state)||"confirmed".equals(state)||"cancelled".equals(state)||"expired".equals(state)))throw new IOException("Invalid order state");}
        @Override public String toString(){return state.substring(0,1).toUpperCase(java.util.Locale.ROOT)+state.substring(1)+" • "+AttendeeFlow.money(total)+" • "+id;}
    }
    public static final class Slot {
        public final String hold;public final int number;
        private final int displayPosition;
        Slot(String h,int n,int position){hold=h;number=n;displayPosition=position;}
        /** Position within the returned list is presentation only; never changes the ticket reference. */
        @Override public String toString(){return "Slot "+displayPosition+" • Ticket "+number+" • "+hold;}
    }
    public static List<Order> orders(List<Map<?,?>> rows)throws IOException{
        List<Order> out=new ArrayList<>();java.util.HashSet<String> seen=new java.util.HashSet<>();if(rows.size()>100)throw new IOException("Too many orders");for(Map<?,?> row:rows){Order order=new Order(row);if(!seen.add(order.id))throw new IOException("Duplicate order");out.add(order);}return java.util.Collections.unmodifiableList(out);
    }
    /** Presentation only: count the returned rows, never infer unseen orders. */
    public static String historySummary(List<Order> rows,boolean truncated){
        if(rows.isEmpty())return truncated?"Limited provider history: no orders shown.":"No own orders found in last returned history.";
        int pending=0,confirmed=0,cancelled=0,expired=0;
        for(Order order:rows){
            switch(order.state){
                case "pending":pending++;break;
                case "confirmed":confirmed++;break;
                case "cancelled":cancelled++;break;
                case "expired":expired++;break;
                default:throw new IllegalArgumentException("Unknown order state");
            }
        }
        return (truncated?"Limited provider history: ":"Last returned history: ")+rows.size()+(rows.size()==1?" order":" orders")+
            (truncated?" shown":"")+" — "+confirmed+" confirmed, "+pending+" pending, "+cancelled+" cancelled, "+expired+" expired."+
            "\nSelect an order to view its receipt.";
    }
    public static int orderIndex(List<Order> rows,String id){
        if(id!=null)for(int i=0;i<rows.size();i++)if(id.equals(rows.get(i).id))return i;
        return -1;
    }
    public static List<Slot> slots(List<Map<?,?>> rows)throws IOException{
        if(rows.size()>20)throw new IOException("Invalid ticket rows");
        List<Slot> out=new ArrayList<>();java.util.HashSet<String> seen=new java.util.HashSet<>();
        for(Map<?,?> row:rows){String hold=RegistrationTransport.id(text(row,"hold_id",36));long quantity=amount(row,"quantity");
            if(!seen.add(hold))throw new IOException("Duplicate owning hold");
            if(quantity<1||quantity>10)throw new IOException("Invalid ticket slots");
            for(int n=1;n<=quantity;n++)out.add(new Slot(hold,n,out.size()+1));}
        return out;
    }
    public static final class ReviewedReceipt {
        public final String text;
        public final List<Slot> slots;
        private ReviewedReceipt(String text,List<Slot> slots){
            this.text=text;this.slots=java.util.Collections.unmodifiableList(new ArrayList<>(slots));
        }
    }
    /** Keep a valid receipt visible but hold ticket choices when the two
     * owning projections disagree. The receipt does not contain hold IDs;
     * both providers return lines in hold-ID order. Compare quantity sequence
     * and exact order/state; final admission remains Registration's decision. */
    public static ReviewedReceipt reviewedReceipt(Map<?,?> receipt,String order,Map<?,?> lines)throws IOException{
        String rendered=receipt(receipt,order);
        List<Slot> empty=java.util.Collections.emptyList();
        if(!Boolean.TRUE.equals(receipt.get("receipt_available")))return new ReviewedReceipt(rendered,empty);
        try{
            if(lines==null||lines.size()!=3||!order.equals(lines.get("order_id"))||
                    !receipt.get("status").equals(lines.get("state")))throw new IOException("Inconsistent order lines");
            Object rows=lines.get("lines"),items=receipt.get("items");
            if(!(rows instanceof List)||!(items instanceof List)||((List<?>)rows).size()!=((List<?>)items).size()
                    ||((List<?>)rows).size()>20)throw new IOException("Inconsistent order lines");
            List<Map<?,?>> exact=new ArrayList<>();
            String previous=null;
            for(int i=0;i<((List<?>)rows).size();i++){
                Object raw=((List<?>)rows).get(i),item=((List<?>)items).get(i);
                if(!(raw instanceof Map)||!(item instanceof Map))throw new IOException("Invalid order lines");
                Map<?,?> row=(Map<?,?>)raw;
                String hold=RegistrationTransport.id(text(row,"hold_id",36));
                if(row.size()!=2||(previous!=null&&previous.compareTo(hold)>=0)||
                        amount(row,"quantity")!=amount((Map<?,?>)item,"quantity"))
                    throw new IOException("Inconsistent order lines");
                previous=hold;exact.add(row);
            }
            List<Slot> choices=slots(exact);
            if(receiptAmount(receipt,"refunded_minor")>0)
                return new ReviewedReceipt(rendered+"\nRegistration-System must review admission after a refund.",empty);
            return new ReviewedReceipt(rendered,choices);
        }catch(IOException|IllegalArgumentException invalid){
            return new ReviewedReceipt(rendered+"\nBadge choices unavailable; refresh this order.",empty);
        }
    }

    private static String text(Map<?,?> values,String key,int max)throws IOException{
        Object v=values.get(key);if(!(v instanceof String)||((String)v).isEmpty()||((String)v).length()>max)throw new IOException("Invalid wallet information");return (String)v;
    }
    private static long amount(Map<?,?> row,String field)throws IOException{
        Object v=row.get(field);if(!(v instanceof Long)||((Long)v)<0)throw new IOException("Invalid receipt amount");return (Long)v;
    }
    private static long receiptAmount(Map<?,?> row,String field)throws IOException{
        long value=amount(row,field);
        if(value>9007199254740991L)throw new IOException("Receipt amount outside supported bound");
        return value;
    }
    private static long add(long a,long b)throws IOException{
        try{return Math.addExact(a,b);}catch(ArithmeticException overflow){throw new IOException("Receipt amount overflow");}
    }
    /** Render only coherent owning amounts; never calculate a replacement for
     * an invalid receipt or change the owning payment or order state. */
    public static String receipt(Map<?,?> row,String order)throws IOException{
        if(!order.equals(row.get("order_id"))||!"USD".equals(row.get("currency"))||!(row.get("receipt_available") instanceof Boolean))throw new IOException("Wrong receipt scope");
        String result="Order "+order+"\n"+text(row,"status_label",100)+" • "+text(row,"payment_status",40);
        if(!Boolean.TRUE.equals(row.get("receipt_available")))return result+"\nReceipt not yet available.";
        String payment=text(row,"payment_status",40);
        long subtotal=receiptAmount(row,"subtotal_minor"),discount=receiptAmount(row,"discount_minor"),
            tax=receiptAmount(row,"tax_minor"),fee=receiptAmount(row,"fee_minor"),total=receiptAmount(row,"total_minor"),
            captured=receiptAmount(row,"captured_minor"),refunded=receiptAmount(row,"refunded_minor"),net=receiptAmount(row,"net_paid_minor");
        boolean coherentPayment=("not-required".equals(payment)&&total==0&&captured==0&&refunded==0)
            ||("captured".equals(payment)&&total>0&&captured==total&&refunded<captured)
            ||("refunded".equals(payment)&&total>0&&captured==total&&refunded==captured);
        if(!"confirmed".equals(row.get("status"))||discount>subtotal||add(add(subtotal-discount,tax),fee)!=total
            ||captured>total||refunded>captured||captured-refunded!=net||!coherentPayment)
            throw new IOException("Inconsistent owning receipt");
        StringBuilder s=new StringBuilder(result+"\nAuthoritative TEST receipt\n");
        Object items=row.get("items");if(!(items instanceof List)||((List<?>)items).size()>20)throw new IOException("Invalid receipt lines");
        long lineSubtotals=0,lineDiscounts=0;
        if(((List<?>)items).isEmpty())s.append("No recorded receipt line items.\n");
        for(Object item:(List<?>)items){
            if(!(item instanceof Map))throw new IOException("Invalid receipt item");
            Map<?,?> r=(Map<?,?>)item;
            long quantity=amount(r,"quantity"),lineSubtotal=receiptAmount(r,"subtotal_minor"),lineDiscount=receiptAmount(r,"discount_minor"),lineTotal=receiptAmount(r,"total_minor");
            if(quantity<1||quantity>10||lineDiscount>lineSubtotal||lineSubtotal-lineDiscount!=lineTotal)
                throw new IOException("Inconsistent owning receipt line");
            lineSubtotals=add(lineSubtotals,lineSubtotal);lineDiscounts=add(lineDiscounts,lineDiscount);
            s.append(text(r,"label",100)).append(" × ").append(quantity).append('\n')
                .append("Line subtotal: ").append(AttendeeFlow.money(lineSubtotal)).append('\n')
                .append("Discount: ").append(AttendeeFlow.money(lineDiscount)).append('\n')
                .append("Line total: ").append(AttendeeFlow.money(lineTotal)).append('\n');
        }
        if(!((List<?>)items).isEmpty()&&(lineSubtotals!=subtotal||lineDiscounts!=discount))
            throw new IOException("Receipt lines do not match owning totals");
        for(String field:new String[]{"subtotal_minor","discount_minor","tax_minor","fee_minor","total_minor","captured_minor","refunded_minor","net_paid_minor"}){
            s.append(field.replace("_minor","").replace('_',' ')).append(": ").append(AttendeeFlow.money(receiptAmount(row,field))).append('\n');
        }
        return s.toString();
    }
}
