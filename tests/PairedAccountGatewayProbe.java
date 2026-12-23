package lfc.android;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import javax.crypto.KeyGenerator;
import lfc.android.api.AccountConnection;
import lfc.android.api.AttendeeClient;
import lfc.android.api.AttendeeFlow;
import lfc.android.api.BadgeDisplay;
import lfc.android.api.Json;
import lfc.android.api.StaffClient;
import lfc.android.api.StaffDesk;
import lfc.android.api.StaffDeskStore;

/** Actual paired account-mode native client, same owning event, no provider proof files. */
public final class PairedAccountGatewayProbe {
    private static String text(Map<?,?> row,String key){return (String)row.get(key);}
    private static void require(boolean value){if(!value)throw new IllegalStateException("Paired account invariant");}
    private static String id(){return UUID.randomUUID().toString();}
    public static void main(String[] args)throws Exception{
        Map<?,?> fixture=(Map<?,?>)Json.parse(Files.readAllBytes(Path.of(args[0])));
        LongSupplier wall=()->System.currentTimeMillis()/1000L,tick=()->System.nanoTime()/1000000L;
        String endpoint=text(fixture,"origin"),pin=text(fixture,"fingerprint"),attendee=text(fixture,"attendee_ref");
        try(AccountConnection a=AccountConnection.pair(endpoint,pin,"android-attendee",text(fixture,"attendee_code"),wall,tick);
            AttendeeClient client=new AttendeeClient(a)){
            PublicFeed feed=new PublicFeed(a);
            require(feed.vendors().contains("Synthetic artist")&&feed.published().eventId.equals(a.event()));
            try(AttendeeFlow flow=new AttendeeFlow(client,()->true)){
                AttendeeFlow.Account current=flow.connectGateway();require(current.registered&&attendee.equals(current.attendeeId));
                require(flow.orderHistory().orders.size()==1&&!flow.orderHistory().truncated&&flow.catalog().size()==1);
            }
            require(!a.active());
        }
        try(AccountConnection s=AccountConnection.pair(endpoint,pin,"android-staff",text(fixture,"staff_code"),wall,tick);
            StaffClient staff=new StaffClient(s)){
            Map<String,Object> context=staff.connectGateway();
            require(text(fixture,"staff_actor").equals(staff.actor())&&s.lane("android-offline")&&s.device().equals(text(fixture,"android_device")));
            require(staff.workboard().tasks.size()==2&&staff.shiftView().shifts.size()==1);
            BadgeDisplay verifier=new BadgeDisplay(s.org(),s.event(),s.badgeKey(),s::fixtureClock);
            String credential=text(fixture,"first_credential");BadgeDisplay.Verified original=verifier.verify(credential);
            require("already-confirmed".equals(((Map<?,?>)staff.checkIn(id(),id(),credential).get("result")).get("status")));
            Path root=Files.createTempDirectory("lfc-paired-journal-"),journalFile=root.resolve("replacement.lfc");
            try{
                KeyGenerator generator=KeyGenerator.getInstance("AES");generator.init(256);
                StaffDeskStore journal=new StaffDeskStore(journalFile,generator.generateKey(),s.actor(),s.org(),s.event(),s.device());
                try(StaffDesk desk=new StaffDesk(staff,context,verifier,()->true,s::fixtureClock,journal)){
                    StaffDesk.Lookup lookup=desk.lookup(attendee);require(lookup.badges.size()==2&&attendee.equals(lookup.attendee));
                    StaffDesk.Badge selected=null;
                    for(StaffDesk.Badge badge:lookup.badges)if(badge.id.equals(original.badgeId))selected=badge;
                    require(selected!=null&&selected.checkedIn);
                    desk.prepare(selected);BadgeDisplay.Verified replacement=desk.submit();
                    require(replacement.badgeId.equals(original.badgeId)&&replacement.revision==original.revision+1);
                    require("revoked-or-unknown".equals(((Map<?,?>)staff.checkIn(id(),id(),credential).get("result")).get("status")));
                    require(!Files.exists(journalFile));
                }
            }finally{Files.deleteIfExists(journalFile);Files.deleteIfExists(root);}
            require("enrolled".equals(staff.enroll(s.device()).get("state")));
            Map<String,Object> lease=staff.lease(s.device(),300);
            require(lease.containsKey("lease")&&((List<?>)lease.get("badges")).size()==1);
            require(text(fixture,"second_badge").equals(((Map<?,?>)((List<?>)lease.get("badges")).get(0)).get("badge_id")));
            boolean denied=false;try{staff.enroll(text(fixture,"windows_device"));}catch(java.io.IOException expected){denied=true;}
            require(denied);
        }
        System.out.println("Actual Android paired account returning attendee, public Website/vendors, signed badge replacement/duplicate, exact offline device lease and cross-device denial passed.");
    }
}
