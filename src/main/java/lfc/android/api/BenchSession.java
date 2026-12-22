package lfc.android.api;

import java.util.function.LongSupplier;
import lfc.bench.BenchProfile;

/** Short-lived in-memory verified profile with monotonic and wall expiry fences. */
public final class BenchSession {
    private final BenchProfile profile;
    private final LongSupplier wall,elapsed;
    private final long startWall,startElapsed,deadline,fixtureStart;
    private long lastWall,lastElapsed;
    private boolean invalid;
    public BenchSession(BenchProfile profile,LongSupplier wall,LongSupplier elapsed)throws Exception{
        if(profile==null||wall==null||elapsed==null||!"attendee-staff-android".equals(profile.audience()))throw new IllegalArgumentException("Android bench scope required");
        this.profile=profile;this.wall=wall;this.elapsed=elapsed;
        startWall=wall.getAsLong();startElapsed=elapsed.getAsLong();lastWall=startWall;lastElapsed=startElapsed;
        fixtureStart=profile.fixtureClock(startWall);
        deadline=Math.addExact(startElapsed,Math.multiplyExact(profile.expiresEpoch()-startWall,1000L));
        if(!active())throw new IllegalArgumentException("Expired bench profile");
    }
    public synchronized boolean active(){
        if(invalid)return false;long w=wall.getAsLong(),e=elapsed.getAsLong();
        if(w<lastWall||w>=profile.expiresEpoch()||e<lastElapsed||e>=deadline){invalid=true;return false;}
        lastWall=w;lastElapsed=e;return true;
    }
    public BenchProfile profile(){if(!active())throw new IllegalStateException("Bench profile expired");return profile;}
    public long clock(){if(!active())throw new IllegalStateException("Bench profile expired");return fixtureStart+(elapsed.getAsLong()-startElapsed)/1000L;}
}
