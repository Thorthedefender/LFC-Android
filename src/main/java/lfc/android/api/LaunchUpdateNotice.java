package lfc.android.api;

import java.util.HashSet;
import java.util.Set;
import lfc.update.NativeOffer;

/** Display-only notice for the existing verified synthetic dev.0 offer check.
 * It cannot decide actual APK eligibility, stage bytes, or authorize installation.
 */
public final class LaunchUpdateNotice {
    private static final String UNAVAILABLE="No verified current TEST offer. Installation remains disabled.";
    private final Set<String> shown=new HashSet<>();
    public static final class Observation {
        private final String details,key,prompt;
        private final long expires;
        private Observation(String details,String key,String prompt,long expires){
            this.details=details;this.key=key;this.prompt=prompt;this.expires=expires;
        }
        public String visibleText(long now){return expires>0&&now>=expires?UNAVAILABLE:details;}
    }
    public static Observation textOnly(String details){return new Observation(details,null,null,0);}
    public static Observation fromVerified(NativeOffer.Verified offer){
        if(offer==null||offer.installAllowed())return textOnly(UNAVAILABLE);
        return testObservation(offer.status,offer.version,offer.sequence,offer.expiresEpoch,offer.manifestSha256,offer.sha256);
    }
    // Package-private serialization of display-only fixture fields; the
    // real Activity obtains these only from the verified receipt above.
    static Observation testObservation(String status,String version,long sequence,long expiry,String manifest,String digest){
        if(version==null||!version.matches("0\\.1\\.0-dev\\.(0|[1-9][0-9]{0,5})")||sequence<=0||expiry<=0
            ||manifest==null||!manifest.matches("[a-f0-9]{64}")||digest==null||!digest.matches("[a-f0-9]{64}"))
            return textOnly(UNAVAILABLE);
        String detail="Synthetic fixture baseline: dev.0\nSigned offer: "+version+"\nSequence: "+sequence+"\nNo installation.";
        if("current".equals(status))return new Observation(detail+"\nFixture baseline is current; installed app eligibility not checked.",null,null,expiry);
        if(!"update-available-test-only".equals(status))return textOnly(UNAVAILABLE);
        String prompt="Signed TEST candidate "+version+" (sequence "+sequence+") was verified against synthetic fixture baseline dev.0. "
            +"This is not an installed-version comparison. No installation is permitted. The existing test staging control remains separate.";
        return new Observation(detail+"\nTEST offer only; installed app eligibility not checked.",manifest+":"+digest+":"+sequence,prompt,expiry);
    }
    /** UI-thread only. Show each fresh exact offer at most once per Activity;
     * no cached prompt for a stale, unavailable, or completed stage result. */
    public String takePrompt(Observation observation,long now){
        if(observation==null||observation.key==null||now<1||now>=observation.expires||shown.size()>=16
                ||!shown.add(observation.key))return null;
        return observation.prompt;
    }
}
