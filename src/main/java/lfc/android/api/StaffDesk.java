package lfc.android.api;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Staff-only registration-desk state. The owning Reg service authorizes and
 * commits every mutation; local scope hints only guide navigation.
 * No private lookup or returned credential is stored on disk.
 */
public final class StaffDesk implements AutoCloseable {
    private final StaffClient client;
    private final BadgeDisplay verifier;
    private final StaffDeskStore journal;
    private final boolean journalReady;
    private final BooleanSupplier active;
    private final LongSupplier clock;
    private final long expires;
    private final boolean lookupAllowed,reissueAllowed;
    private final Set<String> navigationHints;
    private volatile Lookup current;
    private volatile StaffDeskStore.Record pending;
    private volatile boolean closed;

    public StaffDesk(StaffClient client,Map<String,Object> session,BadgeDisplay verifier,
                     BooleanSupplier active,LongSupplier clock)throws IOException{
        this(client,session,verifier,active,clock,null);
    }
    public StaffDesk(StaffClient client,Map<String,Object> session,BadgeDisplay verifier,
                     BooleanSupplier active,LongSupplier clock,StaffDeskStore journal)throws IOException{
        if(client==null||session==null||active==null||clock==null||
                !client.connected()||!client.actor().equals(session.get("actor_id"))||
                !client.org().equals(session.get("org_id"))||!client.event().equals(session.get("event_id"))||
                !Boolean.TRUE.equals(session.get("staff_mfa")))throw new IOException("Unverified staff workspace");
        this.client=client;this.verifier=verifier;this.active=active;this.clock=clock;this.journal=journal;
        long issued=number(session,"issued_at_epoch"),until=number(session,"expires_at_epoch"),now=clock.getAsLong();
        if(issued<0||issued>now||until<=now||until<=issued)throw new IOException("Staff workspace expired");
        expires=until;
        Object raw=session.get("scope_hints");
        if(!(raw instanceof List)||((List<?>)raw).size()>100)throw new IOException("Invalid staff navigation hints");
        Set<String> hints=new HashSet<>();
        for(Object hint:(List<?>)raw){if(!(hint instanceof String)||!((String)hint).matches("[a-z][a-z0-9.-]{1,79}")||!hints.add((String)hint))throw new IOException("Invalid staff navigation hints");}
        navigationHints=Collections.unmodifiableSet(hints);lookupAllowed=hints.contains("reg.attendee.lookup");
        boolean readable=false;
        if(journal!=null)try{pending=journal.read();readable=true;}catch(IOException unavailable){/* Preserve unreadable journal. */}
        journalReady=readable;
        reissueAllowed=lookupAllowed&&hints.contains("reg.badge.reprint")&&verifier!=null&&journalReady;
    }

    public boolean valid(){try{return !closed&&active.getAsBoolean()&&client.connected()&&clock.getAsLong()<expires;}catch(RuntimeException unavailable){return false;}}
    /** Display hints only. Staff and Reg services still enforce every permission. */
    public boolean hint(String action){return navigationHints.contains(action);}
    public boolean canLookup(){return lookupAllowed&&valid()&&pending==null;}
    public boolean canReissue(){return reissueAllowed&&valid()&&current!=null&&pending==null;}
    public boolean canRetry(){return reissueAllowed&&valid()&&pending!=null;}
    public boolean hasPending(){return pending!=null;}
    public String pendingReference(){StaffDeskStore.Record value=pending;return value==null?"":"Badge "+value.badge+"\nRequest "+value.request+"\nOperation "+value.operation;}
    public String limitation(){return !lookupAllowed?"Registration lookup is not in this staff role.":!journalReady?"Replacement disabled: encrypted recovery journal unavailable.":verifier==null?"Replacement disabled: trusted badge verifier unavailable.":!reissueAllowed?"Replacement is not in this staff role.":"";}
    public long displayMillis(){try{return valid()?Math.min(30L,Math.max(0L,expires-clock.getAsLong()))*1000L:0;}catch(RuntimeException unavailable){return 0;}}

    public static final class Order {
        public final String id,state;public final long total;
        Order(Map<?,?> row)throws IOException{
            keys(row,"order_id","state","total_minor","currency");
            id=identifier(row,"order_id");state=text(row,"state",40);total=number(row,"total_minor");
            if(!"USD".equals(row.get("currency"))||total<0||!Arrays.asList("pending","confirmed","expired","cancelled").contains(state))throw new IOException("Invalid order row");
        }
        @Override public String toString(){return state+" • "+AttendeeFlow.money(total)+"\n"+id;}
    }
    public static final class Badge {
        public final String id;public final long revision;public final boolean checkedIn;
        Badge(Map<?,?> row)throws IOException{
            keys(row,"badge_id","revision","checked_in");id=identifier(row,"badge_id");revision=number(row,"revision");
            if(revision<1||revision>10000||!(row.get("checked_in") instanceof Boolean))throw new IOException("Invalid badge row");
            checkedIn=(Boolean)row.get("checked_in");
        }
        @Override public String toString(){return id+" • rev "+revision+(checkedIn?" • admitted":" • not admitted");}
    }
    public static final class Lookup {
        public final String attendee,name;public final List<Order> orders;public final List<Badge> badges;
        Lookup(String attendee,String name,List<Order> orders,List<Badge> badges){
            this.attendee=attendee;this.name=name;this.orders=Collections.unmodifiableList(orders);this.badges=Collections.unmodifiableList(badges);
        }
        public String details(){
            StringBuilder out=new StringBuilder(name+"\nRegistration reference: "+attendee+"\n"+orders.size()+" order(s) · "+badges.size()+" badge(s)");
            for(Order order:orders)out.append("\n").append(order);
            return out.toString();
        }
    }
    public Lookup lookup(String reference)throws IOException{
        if(!canLookup())throw new IOException("Desk lookup unavailable");
        current=null;String attendee=RegistrationTransport.id(reference);
        Map<String,Object> response=client.lookup(attendee,UUID.randomUUID().toString());
        if(!valid())throw new IOException("Staff workspace expired");
        current=parseLookup(response,attendee);
        return current;
    }

    /** Freeze selected badge and stable IDs before sending any new reissue. */
    public void prepare(Badge badge)throws IOException{
        if(!canReissue()||badge==null||!current.badges.contains(badge))throw new IOException("Verified badge selection required");
        pending=new StaffDeskStore.Record(badge.id,badge.revision,UUID.randomUUID().toString(),UUID.randomUUID().toString());
    }

    /**
     * First explicit confirmation and every retry use exactly the same provider
     * request and delivery IDs. Any failure retains the pending IDs; fresh
     * replacement needs reconciliation rather than an automatic new mutation.
     */
    public BadgeDisplay.Verified submit()throws IOException{
        if(!canRetry())throw new IOException("No verified pending replacement");
        StaffDeskStore.Record attempt=pending;
        journal.ensure(attempt);
        if(!valid())throw new IOException("Staff workspace expired");
        Map<String,Object> envelope=client.reissue(attempt.badge,attempt.request,attempt.operation);
        if(!valid())throw new IOException("Staff workspace expired");
        BadgeDisplay.Verified result=parseReplacement(envelope,attempt.badge,attempt.revision,verifier,this::valid);
        if(!valid())throw new IOException("Staff workspace expired");
        journal.settled(attempt);pending=null;current=null;
        return result;
    }

    public static Lookup parseLookup(Map<String,Object> envelope,String expected)throws IOException{
        Map<?,?> row=responded(envelope);keys(row,"attendee_id","display_name","orders","badges");
        String attendee=identifier(row,"attendee_id");if(!attendee.equals(expected))throw new IOException("Wrong attendee reference");
        List<Order> orders=new ArrayList<>();List<Badge> badges=new ArrayList<>();Set<String> identifiers=new HashSet<>();
        for(Map<?,?> item:rows(row,"orders")){Order order=new Order(item);if(!identifiers.add(order.id))throw new IOException("Duplicate order");orders.add(order);}
        identifiers.clear();
        for(Map<?,?> item:rows(row,"badges")){Badge badge=new Badge(item);if(!identifiers.add(badge.id))throw new IOException("Duplicate badge");badges.add(badge);}
        return new Lookup(attendee,text(row,"display_name",100),orders,badges);
    }

    static BadgeDisplay.Verified parseReplacement(Map<String,Object> envelope,String priorId,long priorRevision,BadgeDisplay verifier)throws IOException{
        return parseReplacement(envelope,priorId,priorRevision,verifier,null);
    }
    static BadgeDisplay.Verified parseReplacement(Map<String,Object> envelope,String priorId,long priorRevision,BadgeDisplay verifier,BooleanSupplier active)throws IOException{
        Map<?,?> row=responded(envelope);keys(row,"badge_id","revision","credential");
        if(verifier==null||priorId==null||!identifier(row,"badge_id").equals(priorId)||number(row,"revision")<=priorRevision)
            throw new IOException("Replacement identity or revision mismatch");
        String credential=text(row,"credential",2048);
        BadgeDisplay.Verified result=active==null?verifier.verify(credential):verifier.verifyReplacement(credential,priorId,number(row,"revision"),active);
        if(!result.badgeId.equals(priorId)||result.revision!=number(row,"revision"))throw new IOException("Signed replacement mismatch");
        return result;
    }
    private static Map<?,?> responded(Map<String,Object> envelope)throws IOException{
        if(envelope==null||!"responded".equals(envelope.get("delivery"))||!(envelope.get("result") instanceof Map)||envelope.size()!=2)
            throw new IOException("Owning provider did not confirm a result");
        return (Map<?,?>)envelope.get("result");
    }
    private static List<Map<?,?>> rows(Map<?,?> row,String field)throws IOException{
        Object raw=row.get(field);if(!(raw instanceof List)||((List<?>)raw).size()>100)throw new IOException("Invalid desk rows");
        List<Map<?,?>> out=new ArrayList<>();
        for(Object item:(List<?>)raw){if(!(item instanceof Map))throw new IOException("Invalid desk row");out.add((Map<?,?>)item);}
        return out;
    }
    private static void keys(Map<?,?> row,String... fields)throws IOException{
        if(!row.keySet().equals(new HashSet<>(Arrays.asList(fields))))throw new IOException("Invalid desk response fields");
    }
    private static String text(Map<?,?> row,String key,int max)throws IOException{
        Object raw=row.get(key);
        if(!(raw instanceof String)||((String)raw).isEmpty()||((String)raw).length()>max)throw new IOException("Invalid desk text");
        String value=(String)raw;for(int i=0;i<value.length();i++)if(Character.isISOControl(value.charAt(i)))throw new IOException("Invalid desk text");
        return value;
    }
    private static String identifier(Map<?,?> row,String key)throws IOException{
        String value=text(row,key,36);
        if(!value.matches("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}"))throw new IOException("Invalid desk ID");
        return value;
    }
    private static long number(Map<?,?> row,String key)throws IOException{
        Object value=row.get(key);if(!(value instanceof Long))throw new IOException("Invalid desk number");return (Long)value;
    }
    @Override public void close(){closed=true;pending=null;current=null;}
}
