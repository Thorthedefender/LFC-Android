package lfc.android.api;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.LongSupplier;

/** Actual reviewed signed-host native synthetic account and registration lifecycle. */
public final class LocalAttendeeAccountProbe {
    private static final LongSupplier WALL=()->System.currentTimeMillis()/1000L;
    private static final LongSupplier TICK=()->System.nanoTime()/1_000_000L;
    private static final String PASSWORD="synthetic native passphrase alpha";
    private static final String NEXT="synthetic native passphrase bravo";
    private static void wiped(char[] pass){for(char c:pass)if(c!='\0')throw new AssertionError("Password retained");}
    private static AccountConnection login(String origin,String pin,String handle,String password)throws Exception{
        char[] raw=password.toCharArray();
        try{return AccountConnection.loginLocalAttendee(origin,pin,handle,raw,WALL,TICK);}
        finally{wiped(raw);}
    }
    private static void create(String origin,String pin,String handle)throws Exception{
        char[] raw=PASSWORD.toCharArray();
        try{AccountConnection.createLocalAttendee(origin,pin,handle,raw,WALL,TICK);}
        finally{wiped(raw);}
    }
    public static void main(String[] args)throws Exception{
        Map<?,?> cfg=(Map<?,?>)Json.parse(Files.readAllBytes(Path.of(args[0])));
        String origin=(String)cfg.get("origin"),pin=(String)cfg.get("pin");
        if(args.length>1&&"disabled".equals(args[1])){
            try{create(origin,pin,"test-native-android");throw new AssertionError("Unknown host admitted local signup");}
            catch(IOException denied){}
            System.out.println("Historical pairing-only host refused local account mode.");return;
        }
        try{create(origin,"0".repeat(64),"test-native-android");throw new AssertionError("Unreviewed CA accepted");}
        catch(IOException denied){}
        try{login(origin,pin,"test-native-android",PASSWORD);throw new AssertionError("Wrong CA request created an account");}
        catch(IOException denied){}
        create(origin,pin,"test-native-android");create(origin,pin,"test-native-other");
        java.util.concurrent.atomic.AtomicLong frozenTick=new java.util.concurrent.atomic.AtomicLong(-1);
        LongSupplier boundaryTick=()->frozenTick.get()<0?TICK.getAsLong():frozenTick.get();
        char[] boundaryPass=PASSWORD.toCharArray();
        AccountConnection a=AccountConnection.loginLocalAttendee(origin,pin,"test-native-android",boundaryPass,WALL,boundaryTick);
        wiped(boundaryPass);
        AccountConnection a2=login(origin,pin,"test-native-android",PASSWORD);
        AccountConnection b=login(origin,pin,"test-native-other",PASSWORD);
        if(!a.active()||!a.localAttendee()||!a.localHandle().equals("test-native-android")||!a.actor().equals(a2.actor())||a.actor().equals(b.actor())
           ||a.lane("android-staff")||a.device()!=null)throw new AssertionError("Wrong attendee scope");
        a.verifyLocalAccount();
        AttendeeClient ca=new AttendeeClient(a),cb=new AttendeeClient(b);
        AttendeeFlow fa=new AttendeeFlow(ca,a::active),fb=new AttendeeFlow(cb,b::active);
        if(fa.connectGateway().registered||fb.connectGateway().registered)throw new AssertionError("Unexpected attendee registration profile");
        AttendeeFlow.Account identity=fa.register("Synthetic Android local attendee");
        if(!identity.registered||fb.account().registered)throw new AssertionError("Cross-account profile");
        List<AttendeeFlow.Tier> tiers=fa.catalog();
        if(tiers.isEmpty())throw new AssertionError("Missing public ticket catalog");
        AttendeeFlow.Review review=fa.prepare(tiers.get(0).id,1,null);
        if(!review.paymentRequired())throw new AssertionError("Expected reviewed synthetic order");
        try{fa.confirmPayment(review.order,false);throw new AssertionError("Unconfirmed payment accepted");}
        catch(IOException denied){}
        if(!"captured".equals(fa.confirmPayment(review.order,true)))throw new AssertionError("Synthetic payment not captured");
        if(!"confirmed".equals(fa.finishOrder())||!Boolean.TRUE.equals(fa.receipt(review.order).get("receipt_available")))throw new AssertionError("Confirmed receipt missing");
        Map<?,?> line=fa.lines(review.order).get(0);String hold=(String)line.get("hold_id");
        // Hold the client tick at the preceding second across a real provider
        // issue boundary. Exact authenticated post-issue account sampling must
        // advance it before the strict verifier accepts this new badge.
        frozenTick.set(TICK.getAsLong());
        a.verifyLocalAccount();long before=a.fixtureClock();
        Thread.sleep(1250);
        String credential=fa.badge(review.order,hold,1);
        if(a.fixtureClock()<=before)throw new AssertionError("Post-issue owning clock did not advance");
        new BadgeDisplay(a.org(),a.event(),a.badgeKey(),a::fixtureClock).verify(credential);
        frozenTick.set(-1);
        try{fb.receipt(review.order);throw new AssertionError("Cross-account receipt");}catch(IOException denied){}
        if(!fb.orderHistory().orders.isEmpty())throw new AssertionError("Cross-account history");
        try{ca.beginRecovery();throw new AssertionError("Local route used unrelated provider recovery");}catch(IOException denied){}
        char[] current=PASSWORD.toCharArray(),next=NEXT.toCharArray();
        a.changeLocalPassword(current,next);wiped(current);wiped(next);
        if(a.active())throw new AssertionError("Rotated local proof active");
        try{a2.verifyLocalAccount();throw new AssertionError("Other old login still authorized");}catch(IOException denied){}
        a2.close();
        try{login(origin,pin,"test-native-android",PASSWORD);throw new AssertionError("Old passphrase accepted");}catch(IOException denied){}
        AccountConnection fresh=login(origin,pin,"test-native-android",NEXT);
        AttendeeFlow recovered=new AttendeeFlow(new AttendeeClient(fresh),fresh::active);
        if(!recovered.connectGateway().attendeeId.equals(identity.attendeeId)||!Boolean.TRUE.equals(recovered.receipt(review.order).get("receipt_available")))
            throw new AssertionError("Account or receipt lost after rotation");
        recovered.close();if(fresh.active())throw new AssertionError("Logout retained proof");
        b.verifyLocalAccount();fb.close();fa.close();
        if(b.active()||a.active())throw new AssertionError("Logout failed");
        System.out.println("Android portable native local account: pinned TLS creation/sign-in, profile, synthetic reviewed checkout, receipt and valid badge, cross-account isolation, all-session password rotation, relogin and logout passed.");
    }
}
