package lfc.android;

import android.os.SystemClock;
import java.util.function.LongSupplier;
import lfc.android.api.AttendeeClient;
import lfc.android.api.AccountConnection;
import lfc.android.api.StaffClient;
import lfc.android.api.BadgeDisplay;
import lfc.android.api.BenchSession;
import lfc.android.api.LaunchUpdateNotice;
import lfc.bench.BenchProfile;
import lfc.update.NativeOfferSource;
import lfc.update.NativeOffer;

/** Main-process-only explicit profile. No profile file, proof or global CA is persisted. */
final class RuntimeBench {
    private static volatile BenchSession selection;
    private static volatile AccountConnection account;
    private RuntimeBench(){}
    static synchronized void select(byte[] file,String independentFingerprint)throws Exception{
        long now=System.currentTimeMillis()/1000L;
        BenchProfile verified=BenchProfile.verify(file,"attendee-staff-android",independentFingerprint,now);
        dropAccount();selection=new BenchSession(verified,new LongSupplier(){public long getAsLong(){return System.currentTimeMillis()/1000L;}},new LongSupplier(){public long getAsLong(){return SystemClock.elapsedRealtime();}});
    }
    private static void dropAccount(){AccountConnection prev=account;account=null;if(prev!=null)new Thread(prev::close,"lfc-account-logout").start();}
    static synchronized void selectAccount(AccountConnection next){if(next==null||!next.active())throw new IllegalArgumentException("Verified account required.");dropAccount();selection=null;account=next;}
    static synchronized void clear(){selection=null;dropAccount();}
    static boolean hasSelection(){return selection!=null||account!=null;}
    static boolean accountSelected(){return account!=null;}
    static boolean localAttendeeSelected(){AccountConnection c=account;return c!=null&&c.active()&&c.localAttendee();}
    static String localAttendeeHandle(){AccountConnection c=account;return c==null?"":c.localHandle();}
    static char[] issueAttendeeRecovery(char[] current)throws Exception{
        AccountConnection c=account;
        try{if(c==null||!c.localAttendee()||!c.active())throw new IllegalStateException("Fresh attendee account required.");
            char[] result=c.issueLocalRecovery(current);
            if(c!=account||!c.active()){java.util.Arrays.fill(result,'\0');throw new IllegalStateException("Account connection changed.");}
            return result;
        }finally{if(current!=null)java.util.Arrays.fill(current,'\0');}
    }
    static void changeAttendeePassword(char[] current,char[] next)throws Exception{
        AccountConnection c=account;
        try {if(c==null||!c.localAttendee()||!c.active())throw new IllegalStateException("Fresh attendee account required.");c.changeLocalPassword(current,next);}
        finally{
            if(current!=null)java.util.Arrays.fill(current,'\0');if(next!=null)java.util.Arrays.fill(next,'\0');
            synchronized(RuntimeBench.class){if(c!=null&&c.localAttendee()&&account==c)dropAccount();}
        }
    }
    static boolean selectionActive(){return account!=null?account.active():current()!=null;}
    static String accountRole(){AccountConnection c=account;return c!=null&&c.active()?c.client():"";}
    static BenchSession current(){BenchSession s=selection;return s!=null&&s.active()?s:null;}
    static boolean valid(BenchSession s){return s!=null&&s==selection&&s.active();}
    static boolean attendeeEnabled(){return account!=null?account.active()&&"android-attendee".equals(account.client()):current()!=null||(selection==null&&FixtureAttendeeConfig.enabled());}
    static boolean staffEnabled(){return account!=null?account.active()&&"android-staff".equals(account.client()):current()!=null||(selection==null&&FixtureStaffConfig.enabled());}
    private static BenchSession selected(){BenchSession s=selection;if(s!=null&&!s.active())throw new IllegalStateException("Bench expired");return s;}
    static AttendeeClient attendee()throws Exception{if(account!=null)return new AttendeeClient(account);BenchSession s=selected();return s==null?FixtureAttendeeConfig.open():new AttendeeClient(s,guard(s));}
    static StaffClient staff()throws Exception{if(account!=null)return new StaffClient(account);BenchSession s=selected();return s==null?FixtureStaffConfig.open():new StaffClient(s,guard(s));}
    static LongSupplier staffClock(){AccountConnection c=account;if(c!=null)return c::fixtureClock;BenchSession s=selected();return s==null?FixtureStaffConfig.clock():clock(s);}
    static boolean staffOfflineEnabled(){AccountConnection c=account;return c==null||c.lane("android-offline")&&c.device()!=null;}
    static String staffDevice(){AccountConnection c=account;if(c!=null)return c.device();BenchSession s=selected();return s==null?null:s.profile().device();}
    static boolean updateEnabled(){if(account!=null)return false;try{BenchSession s=current();return s!=null?s.profile().hasUpdate():selection==null&&FixtureUpdateConfig.enabled();}catch(RuntimeException expired){return false;}}
    static String updateDescription(){return updateEnabled()?"Signed test update channel ready. Test fixture baseline dev.0; no installation.":"No approved test update channel configured.";}
    static LaunchUpdateNotice.Observation update(BenchSession captured,boolean staging,java.nio.file.Path root,String installedVersion,long installedCode)throws Exception{
        if(account!=null)throw new IllegalStateException("No signed account gateway update offer.");
        if(captured==null){
            if(selection!=null||!FixtureUpdateConfig.enabled())throw new IllegalStateException("No exact test update channel");
            return LaunchUpdateNotice.textOnly(staging?FixtureUpdateConfig.stage(root):FixtureUpdateConfig.check());
        }
        if(!valid(captured)||!captured.profile().hasUpdate())throw new IllegalStateException("Signed update profile unavailable");
        NativeOfferSource source=new NativeOfferSource(captured.profile(),new java.util.function.BooleanSupplier(){public boolean getAsBoolean(){return valid(captured)&&!Thread.currentThread().isInterrupted();}});
        if(staging){
            NativeOfferSource.StageResult r=source.stageBound(root);
            return LaunchUpdateNotice.textOnly("Synthetic fixture baseline: dev.0\nStaging: "+r.status+"\nArtifact: "+r.name+"\nVersion: "+r.version+"\nNo installation or official signing.");
        }
        NativeOffer.Verified r=source.checkBound();
        return LaunchUpdateNotice.fromVerified(r,installedVersion,installedCode);
    }
    static boolean badgeEnabled(){AccountConnection c=account;return c!=null?c.active()&&c.badgeKey()!=null:current()!=null||(selection==null&&FixtureAttendeeConfig.badgeEnabled());}
    static BadgeDisplay badge()throws Exception{
        AccountConnection c=account;if(c!=null)return new BadgeDisplay(c.org(),c.event(),c.badgeKey(),c::fixtureClock);
        BenchSession s=selected();if(s==null)return FixtureAttendeeConfig.badge();
        BenchProfile p=s.profile();return new BadgeDisplay(p.org(),p.event(),p.badgePublicKey(),clock(s));
    }
    private static java.util.function.BooleanSupplier guard(final BenchSession s){return new java.util.function.BooleanSupplier(){public boolean getAsBoolean(){return valid(s);}};}
    private static LongSupplier clock(final BenchSession s){return new LongSupplier(){public long getAsLong(){if(!valid(s))throw new IllegalStateException("Bench expired");return s.clock();}};}
    static PublicFeed feed()throws Exception{AccountConnection c=account;if(c!=null)return new PublicFeed(c);BenchSession s=selected();return s==null?FixtureFeedConfig.open():new PublicFeed(s,guard(s));}
}
