package lfc.android.api;

public final class Round4LaunchUpdateNoticeTest {
    private static void check(boolean result,String label){if(!result)throw new AssertionError(label);}
    private static final String DIGEST="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String OTHER="bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
    private static LaunchUpdateNotice.Observation sample(String status,long sequence,long expires,String hash){
        return LaunchUpdateNotice.testObservation(status,"0.1.0-dev.30",sequence,expires,DIGEST,hash);
    }
    public static void main(String[] args){
        LaunchUpdateNotice state=new LaunchUpdateNotice();
        LaunchUpdateNotice.Observation pending=sample("update-available-test-only",21,100,DIGEST);
        String prompt=state.takePrompt(pending,99);
        check(prompt!=null&&prompt.contains("dev.0")&&prompt.contains("0.1.0-dev.30")&&prompt.contains("No installation"),"1 truthful fixture prompt");
        check(state.takePrompt(pending,99)==null,"2 no repeat for exact offer");
        check(state.takePrompt(sample("update-available-test-only",22,120,OTHER),99)!=null,"3 distinct new offer");
        check(state.takePrompt(sample("current",23,120,DIGEST),99)==null,"4 current fixture no update prompt");
        LaunchUpdateNotice.Observation expired=sample("update-available-test-only",24,100,DIGEST);
        check(state.takePrompt(expired,100)==null&&expired.visibleText(100).contains("No verified current TEST offer"),"5 exact expiry fails closed");
        check(state.takePrompt(LaunchUpdateNotice.textOnly("No verified current TEST offer."),99)==null,"6 unavailable not offer");
        check(state.takePrompt(LaunchUpdateNotice.textOnly("Staged test APK only."),99)==null,"7 stage not launch prompt");
        check(new LaunchUpdateNotice().takePrompt(pending,99)!=null,"8 fresh activity can present again");
        System.out.println("8 launch-time TEST notice checks passed");
    }
}
