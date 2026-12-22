package lfc.android;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.atomic.AtomicLong;
import lfc.android.api.AttendeeClient;
import lfc.android.api.StaffClient;
import lfc.android.api.BenchSession;
import lfc.bench.BenchProfile;
import lfc.update.NativeOfferSource;

public final class BenchSessionTest {
    private static void require(boolean v){if(!v)throw new IllegalStateException("Bench invariant failed");}
    public static void main(String[] args)throws Exception{
        long issued=Long.parseLong(args[2]);AtomicLong wall=new AtomicLong(issued),elapsed=new AtomicLong(1000);
        BenchProfile profile=BenchProfile.verify(Files.readAllBytes(Paths.get(args[0])),"attendee-staff-android",args[1],wall.get());
        BenchSession s=new BenchSession(profile,wall::get,elapsed::get);
        require(s.active()&&s.clock()==1800000000L);
        elapsed.addAndGet(5000);wall.addAndGet(5);require(s.clock()==1800000005L);
        AttendeeClient a=new AttendeeClient(s,s::active);
        StaffClient staff=new StaffClient(s,s::active);
        NativeOfferSource offers=null;
        if(profile.hasUpdate()){offers=new NativeOfferSource(profile,s::active);require(profile.origin("port_update").equals("https://192.168.1.25:17100"));}
        else try{new NativeOfferSource(profile,s::active);throw new IllegalStateException("V1 update accepted");}catch(java.security.GeneralSecurityException good){}

        require(staff.org().equals(profile.org())&&staff.event().equals(profile.event()));
        try{new AttendeeClient(profile.origin("port_attendee"),profile.org(),profile.event(),profile.certificateBase64());throw new IllegalStateException("Legacy private host accepted");}
        catch(IllegalArgumentException good){}
        wall.set(issued-1);require(!s.active());
        if(offers!=null)try{offers.checkBound();throw new IllegalStateException("Expired update request sent");}catch(java.io.IOException denied){require(denied.getMessage().contains("profile expired"));}

        try{a.catalog();throw new IllegalStateException("Expired attendee sent");}catch(java.io.IOException denied){require(denied.getMessage().equals("Bench profile expired"));}
        try{staff.connect("synthetic-staff","synthetic-reg");throw new IllegalStateException("Expired staff sent");}catch(java.io.IOException denied){require(denied.getMessage().equals("Bench profile expired"));}
        wall.set(issued+6);elapsed.set(7000L);require(!s.active());
        wall.set(issued);elapsed.set(1000);BenchSession expiry=new BenchSession(profile,wall::get,elapsed::get);
        elapsed.set(1000+900000L);require(!expiry.active());
        try{s.profile();throw new IllegalStateException("Expired profile reused");}catch(IllegalStateException denied){require(denied.getMessage().equals("Bench profile expired"));}
        a.close();staff.close();
        System.out.println("Verified profile audience, scoped clients, legacy private-host denial, monotonic expiry and clock rollback guard.");
    }
}
