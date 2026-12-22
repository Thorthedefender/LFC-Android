package lfc.android;

import android.os.SystemClock;
import java.util.function.LongSupplier;
import lfc.android.api.AttendeeClient;
import lfc.android.api.StaffClient;
import lfc.android.api.BadgeDisplay;
import lfc.android.api.BenchSession;
import lfc.bench.BenchProfile;

/** Main-process-only explicit profile. No profile file, proof or global CA is persisted. */
final class RuntimeBench {
    private static volatile BenchSession selection;
    private RuntimeBench(){}
    static void select(byte[] file,String independentFingerprint)throws Exception{
        long now=System.currentTimeMillis()/1000L;
        BenchProfile verified=BenchProfile.verify(file,"attendee-staff-android",independentFingerprint,now);
        selection=new BenchSession(verified,new LongSupplier(){public long getAsLong(){return System.currentTimeMillis()/1000L;}},new LongSupplier(){public long getAsLong(){return SystemClock.elapsedRealtime();}});
    }
    static void clear(){selection=null;}
    static boolean hasSelection(){return selection!=null;}
    static BenchSession current(){BenchSession s=selection;return s!=null&&s.active()?s:null;}
    static boolean valid(BenchSession s){return s!=null&&s==selection&&s.active();}
    static boolean attendeeEnabled(){return current()!=null||(selection==null&&FixtureAttendeeConfig.enabled());}
    static boolean staffEnabled(){return current()!=null||(selection==null&&FixtureStaffConfig.enabled());}
    private static BenchSession selected(){BenchSession s=selection;if(s!=null&&!s.active())throw new IllegalStateException("Bench expired");return s;}
    static AttendeeClient attendee()throws Exception{BenchSession s=selected();return s==null?FixtureAttendeeConfig.open():new AttendeeClient(s,guard(s));}
    static StaffClient staff()throws Exception{BenchSession s=selected();return s==null?FixtureStaffConfig.open():new StaffClient(s,guard(s));}
    static LongSupplier staffClock(){BenchSession s=selected();return s==null?FixtureStaffConfig.clock():clock(s);}
    static String staffDevice(){BenchSession s=selected();return s==null?null:s.profile().device();}
    static boolean badgeEnabled(){return current()!=null||(selection==null&&FixtureAttendeeConfig.badgeEnabled());}
    static BadgeDisplay badge()throws Exception{
        BenchSession s=selected();if(s==null)return FixtureAttendeeConfig.badge();
        BenchProfile p=s.profile();return new BadgeDisplay(p.org(),p.event(),p.badgePublicKey(),clock(s));
    }
    private static java.util.function.BooleanSupplier guard(final BenchSession s){return new java.util.function.BooleanSupplier(){public boolean getAsBoolean(){return valid(s);}};}
    private static LongSupplier clock(final BenchSession s){return new LongSupplier(){public long getAsLong(){if(!valid(s))throw new IllegalStateException("Bench expired");return s.clock();}};}
    static PublicFeed feed()throws Exception{BenchSession s=selected();return s==null?FixtureFeedConfig.open():new PublicFeed(s,guard(s));}
}
