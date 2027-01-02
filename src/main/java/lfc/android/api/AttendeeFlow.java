package lfc.android.api;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Shared native attendee workflow, all mutations owned by Reg, single worker only. */
public final class AttendeeFlow implements AutoCloseable {
    public static final class Tier {
        public final String id,name,eligibility; public final long price,remaining;
        Tier(Map<?,?> data)throws IOException{
            if(data.size()!=6)throw new IOException("Invalid catalog fields");
            try{id=RegistrationTransport.id(text(data,"tier_id",36));}
            catch(IllegalArgumentException invalid){throw new IOException("Invalid catalog identifier");}
            name=text(data,"name",100);eligibility=text(data,"eligibility",40);
            if(!("verified-attendee".equals(eligibility)||"terms-v1".equals(eligibility)))
                throw new IOException("Unknown catalog eligibility");
            price=number(data,"price_minor");remaining=number(data,"remaining");
            if(!"USD".equals(data.get("currency"))||price>9007199254740991L)throw new IOException("Invalid catalog price or currency");
        }
        /** Advisory limit from this returned catalog row; Reg still rechecks current availability. */
        public int displayedLimit(){return (int)Math.min(10L,remaining);}
        private String requirement(){return "verified-attendee".equals(eligibility)?"Verified attendee required":"Registration terms required";}
        public String quantityHint(){int limit=displayedLimit();return (limit==0
            ?"No tickets currently available in the displayed catalog. Refresh to check again."
            :"Up to "+limit+(limit==1?" ticket":" tickets")+" in this request. Registration-System rechecks current availability.")
            +" "+requirement()+". Registration-System checks eligibility.";}
        @Override public String toString(){return name+" — "+money(price)+" ("+remaining+" remaining) · "+id+" · "+requirement();}
    }
    /** Local catalog display only. Index zero is an explicit non-ticket choice. */
    public static final class CatalogPreview {
        public final List<Object> choices;
        public final int selectedIndex;
        public final String summary;
        public CatalogPreview(List<Tier> rows,String previousId){
            List<Object> options=new ArrayList<>();
            options.add("Choose a ticket tier");
            int available=0,selected=0,matches=0;
            for(Tier row:rows){
                options.add(row);
                if(row.displayedLimit()>0)available++;
                if(row.id.equals(previousId)){selected=options.size()-1;matches++;}
            }
            choices=Collections.unmodifiableList(options);
            selectedIndex=matches==1?selected:0;
            String counts=rows.isEmpty()?"No tiers are currently published.":
                "Ticket tiers shown: "+rows.size()+" · "+available+" with displayed availability.";
            summary=counts+(previousId!=null&&matches!=1?" Previous tier is not uniquely shown; choose a current tier.":"")+
                " Registration-System rechecks current availability.";
        }
    }
    public static final class Account {
        public final String name,attendeeId;public final boolean registered;
        Account(String name,String attendeeId,boolean registered){this.name=name;this.attendeeId=attendeeId;this.registered=registered;}
    }
    /** Exact owning hold receipt, not an order or a guarantee of current availability. */
    public static final class Reservation {
        public final String hold,expiresAt;
        public final long subtotal,discount,total;
        Reservation(Map<?,?> row,String expected)throws IOException{
            hold=text(row,"reservation_id",36);expiresAt=text(row,"expires_at",24);
            subtotal=number(row,"subtotal_minor");discount=number(row,"discount_minor");total=number(row,"total_minor");
            if(row.size()!=7||!expected.equals(hold)||!"held".equals(row.get("status"))||
                !"USD".equals(row.get("currency"))||subtotal>9007199254740991L||discount>subtotal||total!=subtotal-discount||
                !expiresAt.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{3}Z"))
                throw new IOException("Invalid reservation receipt");
            try{java.time.LocalDateTime.parse(expiresAt.substring(0,23));}
            catch(java.time.DateTimeException invalid){throw new IOException("Invalid reservation deadline");}
        }
        static void verifyExpired(Map<?,?> current,Reservation prior)throws IOException{
            if(prior==null||!"expired".equals(current.get("status")))throw new IOException("Owning expiry not confirmed");
            // Use the exact same shape and amount/deadline validation as a hold.
            // An expired response must not silently change immutable facts.
            Map<Object,Object> copy=new java.util.LinkedHashMap<>(current);
            copy.put("status","held");
            Reservation observed=new Reservation(copy,prior.hold);
            if(!prior.expiresAt.equals(observed.expiresAt)||prior.subtotal!=observed.subtotal||
               prior.discount!=observed.discount||prior.total!=observed.total)
                throw new IOException("Expiry receipt differs from reviewed reservation");
        }
        public String reviewText(){
            return "Reservation "+hold+"\nReserved ticket amount: "+money(total)+
                "\nProvider deadline (UTC): "+expiresAt+
                "\nNo order created yet. Registration-System rechecks expiry, eligibility and the final order amount. Taxes or fees may be added at checkout.";
        }
    }
    public static final class Review {
        public final String order,state; public final long total;
        Review(Map<?,?> data,String expected)throws IOException{
            order=text(data,"order_id",36);state=text(data,"state",40);total=number(data,"total_minor");
            if(!expected.equals(order)||!"USD".equals(data.get("currency"))||
                    !("pending".equals(state)||"confirmed".equals(state)||closedState(state))||total>9007199254740991L)
                throw new IOException("Order review unavailable");
        }
        static Review checkout(Map<?,?> data,String expectedOrder,String expectedCart)throws IOException{
            Review review=new Review(data,expectedOrder);
            if(!expectedCart.equals(data.get("cart_id"))||("pending".equals(review.state)&&review.total==0))
                throw new IOException("Order review does not match exact checkout");
            return review;
        }
        /** A reviewed order is refreshed through its scoped read-only receipt,
         * never by creating another checkout or changing its reviewed amount. */
        static Review refreshed(Map<?,?> receipt,Review previous)throws IOException{
            if(!previous.order.equals(receipt.get("order_id"))||!"USD".equals(receipt.get("currency"))||
                number(receipt,"total_minor")!=previous.total||!(receipt.get("receipt_available") instanceof Boolean))
                throw new IOException("Order refresh does not match exact review");
            String status=text(receipt,"status",40);
            if(!"pending".equals(previous.state)&&!previous.state.equals(status))throw new UnresolvedOrderException();
            if("pending".equals(status)){
                String payment=text(receipt,"payment_status",40);
                if(previous.total==0||!("pending".equals(payment)||"declined".equals(payment)||"unavailable".equals(payment)||"voided".equals(payment))||!Boolean.FALSE.equals(receipt.get("receipt_available"))||
                    number(receipt,"captured_minor")!=0||number(receipt,"refunded_minor")!=0||number(receipt,"net_paid_minor")!=0)
                    throw new IOException("Inconsistent pending order receipt");
            }else finalState(receipt,previous);
            Map<String,Object> values=new java.util.LinkedHashMap<>();
            values.put("order_id",previous.order);values.put("currency","USD");
            values.put("state",status);values.put("total_minor",previous.total);
            return new Review(values,previous.order);
        }
        private static boolean closedState(String state){return "cancelled".equals(state)||"expired".equals(state);}
        public boolean paymentRequired(){return "pending".equals(state)&&total>0;}
        public String nextStep(){
            if(paymentRequired())return "Review amount then confirm synthetic payment.";
            if(closedState(state))return "This order is "+state+". Verify the exact final receipt before starting another checkout.";
            return "Owning order already confirmed. Verify its final receipt before starting another checkout.";
        }
    }
    /** Bounded authoritative history, including whether the provider omitted rows. */
    public static final class History {
        public final List<Map<?,?>> orders;public final boolean truncated;
        private History(List<Map<?,?>> orders,boolean truncated){this.orders=orders;this.truncated=truncated;}
    }
    public static final class ExistingOrderException extends IOException {
        private static final long serialVersionUID=1L;
        public ExistingOrderException(){super("Resolve current owning order history before a new selection");}
    }
    /** Explicit checkout denial plus exact expired hold acknowledgement. */
    public static final class ExpiredReservationException extends IOException {
        private static final long serialVersionUID=1L;
        public ExpiredReservationException(){super("Reservation expired before checkout; choose a current ticket");}
    }
    public static final class UnresolvedOrderException extends IOException {
        private static final long serialVersionUID=1L;
        public UnresolvedOrderException(){super("Reviewed order is not authoritatively final");}
    }
    private static final class Attempt {
        final String tier,discount,hold=id(),cart=id(),order=id(),payment=id();
        final int count; int stage; boolean removing,checkoutStarted,reviewCurrent; Reservation reservation; Review review;
        Attempt(String tier,int count,String discount){this.tier=tier;this.count=count;this.discount=discount;}
        boolean matches(String t,int q,String d){return tier.equals(t)&&count==q&&java.util.Objects.equals(discount,d);}
    }

    private final AttendeeClient client; private final BooleanSupplier active;
    private Attempt attempt;private String profileId,profileName;
    public AttendeeFlow(AttendeeClient client,BooleanSupplier active){this.client=java.util.Objects.requireNonNull(client);this.active=java.util.Objects.requireNonNull(active);}
    private void guard()throws IOException{if(!active.getAsBoolean())throw new IOException("Screen closed");}
    private static String id(){return UUID.randomUUID().toString();}
    private static String text(Map<?,?> row,String key,int max)throws IOException{
        Object v=row.get(key);if(!(v instanceof String)||((String)v).isEmpty()||((String)v).length()>max)throw new IOException("Invalid response field");
        return (String)v;
    }
    private static long number(Map<?,?> row,String key)throws IOException{
        Object v=row.get(key);if(!(v instanceof Long)||((Long)v)<0)throw new IOException("Invalid response number");
        return (Long)v;
    }
    private static void state(Map<?,?> row,String field,String expected)throws IOException{
        if(!expected.equals(row.get(field)))throw new IOException("Registration action not accepted");
    }
    public static String money(long minor){if(minor<0)throw new IllegalArgumentException("Invalid amount");return String.format(java.util.Locale.ROOT,"USD %d.%02d",minor/100,minor%100);}
    public Account connect(String proof)throws IOException{guard();client.connect(proof);guard();return account();}
    public Account connectGateway()throws IOException{guard();client.connectGateway();guard();return account();}
    public Account account()throws IOException{
        guard();Object value=client.profile().get("profile");
        if(value==null)return new Account("","",false);
        if(!(value instanceof Map))throw new IOException("Invalid profile response");
        return new Account(text((Map<?,?>)value,"display_name",100),RegistrationTransport.id(text((Map<?,?>)value,"attendee_id",36)),true);
    }
    public Account register(String name)throws IOException{
        guard();Account existing=account(); if(existing.registered)return existing;
        if(name==null||name.trim().isEmpty()||name.length()>100)throw new IllegalArgumentException("Invalid name");
        if(profileId==null){profileId=id();profileName=name;}
        if(!java.util.Objects.equals(profileName,name))throw new IOException("Retry original profile name");
        guard();state(client.createProfile(profileId,name),"state","created");
        return account();
    }
    public List<Tier> catalog()throws IOException{
        guard();return catalogRows(client.catalog().get("tiers"));
    }
    /** The typed presentation projection, shared with offline catalog fixtures. */
    public static List<Tier> catalogRows(Object tiers)throws IOException{
        if(!(tiers instanceof List)||((List<?>)tiers).size()>500)throw new IOException("Invalid catalog response");
        List<Tier> result=new ArrayList<>();java.util.HashSet<String> seen=new java.util.HashSet<>();
        for(Object row:(List<?>)tiers){
            if(!(row instanceof Map))throw new IOException("Invalid catalog row");
            Tier tier=new Tier((Map<?,?>)row);
            if(!seen.add(tier.id))throw new IOException("Duplicate catalog tier");
            result.add(tier);
        }
        return Collections.unmodifiableList(result);
    }
    /** Reserve and add one exact selection, without starting any order. */
    public String reserveSelection(String tier,int count,String discount)throws IOException{
        return reserveForReview(tier,count,discount).hold;
    }
    public Reservation reserveForReview(String tier,int count,String discount)throws IOException{
        guard();
        if(count<1||count>10||(discount!=null&&discount.length()>32))throw new IllegalArgumentException("Invalid ticket selection");
        RegistrationTransport.id(tier);
        if(attempt==null){
            History current=orderHistory();
            if(current.truncated)throw new ExistingOrderException();
            for(WalletData.Order row:WalletData.orders(current.orders))if("pending".equals(row.state))throw new ExistingOrderException();
            guard();attempt=new Attempt(tier,count,discount);
        }
        if(!attempt.matches(tier,count,discount))throw new IOException("Retry original ticket selection");
        Attempt a=attempt;
        if(a.removing||a.checkoutStarted)throw new IOException("Resolve the current cart action first");
        if(a.stage==0){guard();Map<String,Object> held=client.reserve(a.hold,a.tier,a.count,a.discount);a.reservation=new Reservation(held,a.hold);a.stage=1;}
        if(a.stage==1){guard();state(client.createCart(a.cart),"state","created");a.stage=2;}
        if(a.stage==2){guard();state(client.addHold(a.cart,a.hold),"state","added");a.stage=3;}
        return a.reservation;
    }
    /** Retry the exact removal until Reg confirms the release. A failed
     * response never clears the selection or permits a checkout. */
    public String removeReservation()throws IOException{
        guard();Attempt a=attempt;
        if(a==null||a.stage!=3||a.checkoutStarted)throw new IOException("No removable reservation");
        a.removing=true;
        Map<String,Object> result=client.removeHold(a.cart,a.hold);
        if(result.size()!=1||!"removed".equals(result.get("state")))throw new IOException("Removal not confirmed");
        guard();attempt=null;return "removed";
    }
    /** Once checkout is attempted, do not offer cart removal: a lost
     * response may have committed an order. Only retry the exact IDs. */
    public Review checkoutReserved()throws IOException{
        guard();Attempt a=attempt;
        if(a==null||a.stage<3||a.removing)throw new IOException("Reserve or resolve removal first");
        a.checkoutStarted=true;
        a.reviewCurrent=false;
        if(a.stage==3){
            Map<String,Object> outcome=client.checkout(a.cart,a.order);
            // Only explicit owning denial with no order may enter expiry
            // reconciliation. An unknown checkout response retains all IDs.
            if(outcome.size()==1&&"hold-unavailable".equals(outcome.get("state"))){
                guard();
                Reservation.verifyExpired(client.reserve(a.hold,a.tier,a.count,a.discount),a.reservation);
                guard();attempt=null;throw new ExpiredReservationException();
            }
            a.review=Review.checkout(outcome,a.order,a.cart);a.stage=4;
        }else a.review=Review.refreshed(client.receipt(a.order),a.review);
        guard();a.reviewCurrent=true;
        return a.review;
    }
    /** Portable compatibility path, keeps exact replay of pre-existing orders. */
    public Review prepare(String tier,int count,String discount)throws IOException{
        guard();
        if(attempt!=null&&attempt.checkoutStarted){
            if(!attempt.matches(tier,count,discount))throw new IOException("Retry original ticket selection");
        }else reserveSelection(tier,count,discount);
        return checkoutReserved();
    }
    /** No caller can initiate synthetic payment without the reviewed order and explicit confirmation. */
    public String confirmPayment(String reviewedOrder,boolean confirmed)throws IOException{
        guard();Attempt a=attempt;
        if(!confirmed||a==null||a.review==null||!a.reviewCurrent||!a.review.order.equals(reviewedOrder)||!a.review.paymentRequired())
            throw new IOException("Explicit synthetic checkout confirmation required");
        Object value=client.syntheticPayment(a.order,a.payment).get("state");
        if("captured".equals(value)||"pending".equals(value)||"declined".equals(value)||"unavailable".equals(value)||"conflict".equals(value))return (String)value;
        throw new IOException("Unrecognized settlement status; refresh history");
    }
    /** A new checkout is never started merely because the client believes payment finished.
     * Reconcile the exact owning receipt and its monetary state before dropping stable IDs.
     */
    public String finishOrder()throws IOException{
        guard();Attempt a=attempt;
        if(a==null||a.review==null)throw new UnresolvedOrderException();
        String status=finalState(client.receipt(a.order),a.review);
        guard();attempt=null;return status;
    }
    static String finalState(Map<?,?> row,Review review)throws IOException{
        if(!review.order.equals(row.get("order_id"))||!"USD".equals(row.get("currency"))||number(row,"total_minor")!=review.total||
                !(row.get("receipt_available") instanceof Boolean))throw new IOException("Invalid final order receipt");
        String status=text(row,"status",40),payment=text(row,"payment_status",40);
        if(Review.closedState(review.state)&&!review.state.equals(status))throw new UnresolvedOrderException();
        long total=review.total,captured=number(row,"captured_minor"),refunded=number(row,"refunded_minor"),net=number(row,"net_paid_minor");
        if(captured>total||refunded>captured||net!=captured-refunded)throw new IOException("Inconsistent owning payment amounts");
        boolean confirmed="confirmed".equals(status)&&Boolean.TRUE.equals(row.get("receipt_available"));
        // Use the same owning receipt consistency checks as the Wallet before
        // releasing stable checkout IDs. A partial refund is still captured;
        // only a complete refund has refunded state. No new payment is made.
        if(confirmed)WalletData.receipt(row,review.order);
        boolean closed=("cancelled".equals(status)||"expired".equals(status))&&Boolean.FALSE.equals(row.get("receipt_available"))&&captured==0&&refunded==0&&
                ("unavailable".equals(payment)||"declined".equals(payment)||"voided".equals(payment));
        if(!confirmed&&!closed)throw new UnresolvedOrderException();
        return status;
    }
    public History orderHistory()throws IOException{
        guard();Map<String,Object> value=client.history();Object orders=value.get("orders"),limited=value.get("truncated");
        if(!(orders instanceof List)||((List<?>)orders).size()>100||!(limited instanceof Boolean)||value.size()!=2)throw new IOException("Invalid history response");
        List<Map<?,?>> safe=new ArrayList<>();for(Object row:(List<?>)orders){if(!(row instanceof Map))throw new IOException("Invalid history row");safe.add((Map<?,?>)row);}
        WalletData.orders(safe); // validate scoped IDs, amounts, state and duplicate records before display or new order
        return new History(Collections.unmodifiableList(safe),((Boolean)limited).booleanValue());
    }
    public List<Map<?,?>> history()throws IOException{return orderHistory().orders;}
    public Map<String,Object> receipt(String order)throws IOException{guard();return client.receipt(order);}
    public WalletData.ReviewedReceipt walletReceipt(String order)throws IOException{
        guard();Map<String,Object> receipt=client.receipt(order);
        // Validate the owning receipt before requesting separate ticket lines.
        WalletData.receipt(receipt,order);
        Map<String,Object> lines=Boolean.TRUE.equals(receipt.get("receipt_available"))?client.orderLines(order):null;
        return WalletData.reviewedReceipt(receipt,order,lines);
    }
    public List<Map<?,?>> lines(String order)throws IOException{
        guard();Object rows=client.orderLines(order).get("lines");
        if(!(rows instanceof List)||((List<?>)rows).size()>20)throw new IOException("Invalid order lines");
        List<Map<?,?>> safe=new ArrayList<>();for(Object row:(List<?>)rows){if(!(row instanceof Map))throw new IOException("Invalid order line");safe.add((Map<?,?>)row);}
        return Collections.unmodifiableList(safe);
    }
    public String badge(String order,String hold,int slot)throws IOException{
        guard();Map<String,Object> body=client.badge(order,hold,slot);return text(body,"credential",2048);
    }
    @Override public void close(){attempt=null;profileId=null;profileName=null;client.logout();}
}
