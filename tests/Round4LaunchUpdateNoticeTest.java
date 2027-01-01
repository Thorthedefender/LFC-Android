package lfc.android.api;

public final class Round4LaunchUpdateNoticeTest {
    private static void check(boolean result,String label){if(!result)throw new AssertionError(label);}
    private static final String DIGEST="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String OTHER="bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
    private static LaunchUpdateNotice.Observation sample(String status,long sequence,long expires,String hash,String installed,long code){
        return LaunchUpdateNotice.testObservation(status,"0.1.0-dev.32",sequence,expires,DIGEST,hash,installed,code);
    }
    public static void main(String[] args)throws Exception{
        LaunchUpdateNotice state=new LaunchUpdateNotice();
        LaunchUpdateNotice.Observation pending=sample("update-available-test-only",21,100,DIGEST,"0.1.0-dev.9",9);
        String prompt=state.takePrompt(pending,99);
        check(prompt!=null&&prompt.contains("0.1.0-dev.9")&&prompt.contains("0.1.0-dev.32")&&prompt.contains("No installation")&&prompt.contains("signing eligibility"),"1 truthful numeric version comparison");
        check(state.takePrompt(pending,99)==null,"2 no repeat for exact offer");
        check(state.takePrompt(sample("update-available-test-only",22,120,OTHER,"0.1.0-dev.31",31),99)!=null,"3 distinct new offer");
        check(state.takePrompt(sample("current",23,120,DIGEST,"0.1.0-dev.31",31),99)==null,"4 current fixture no update prompt");
        LaunchUpdateNotice.Observation expired=sample("update-available-test-only",24,100,DIGEST,"0.1.0-dev.31",31);
        check(state.takePrompt(expired,100)==null&&expired.visibleText(100).contains("No verified current TEST offer"),"5 exact expiry fails closed");
        check(state.takePrompt(LaunchUpdateNotice.textOnly("No verified current TEST offer."),99)==null,"6 unavailable not offer");
        check(state.takePrompt(LaunchUpdateNotice.textOnly("Staged test APK only."),99)==null,"7 stage not launch prompt");
        check(new LaunchUpdateNotice().takePrompt(pending,99)!=null,"8 fresh activity can present again");
        LaunchUpdateNotice.Observation equal=sample("update-available-test-only",25,120,DIGEST,"0.1.0-dev.32",32);
        check(state.takePrompt(equal,99)==null&&equal.visibleText(99).contains("APK identity and signer not compared"),"9 same label not falsely current identity");
        LaunchUpdateNotice.Observation older=sample("update-available-test-only",26,120,DIGEST,"0.1.0-dev.100",100);
        check(state.takePrompt(older,99)==null&&older.visibleText(99).contains("Older TEST offer"),"10 numeric downgrade not prompted");
        for(String invalid:new String[]{null,"0.1.0-dev.031","0.1.0-dev.0","0.2.0-dev.31","0.1.0-dev.9999999"}){
            LaunchUpdateNotice.Observation bad=sample("update-available-test-only",27,120,DIGEST,invalid,31);
            check(state.takePrompt(bad,99)==null&&bad.visibleText(99).contains("could not be verified"),"11 invalid installed version");
        }
        check(state.takePrompt(sample("update-available-test-only",28,120,DIGEST,"0.1.0-dev.31",32),99)==null,"12 installed code mismatch");
        check(state.takePrompt(sample("update-available-test-only",29,120,DIGEST,"0.1.0-dev.31",-1),99)==null,"13 unavailable package code");
        check(state.takePrompt(sample("update-available-test-only",30,120,DIGEST,"0.1.0-dev.31",4294967327L),99)==null,"14 long version code cannot be truncated");
        check(state.takePrompt(sample("unknown",31,120,DIGEST,"0.1.0-dev.31",31),99)==null,"15 unrecognized receipt state");
        if(args.length!=1)throw new AssertionError("Exact historical signed cohort required");
        java.nio.file.Path root=java.nio.file.Paths.get(args[0]);
        byte[] raw=java.nio.file.Files.readAllBytes(root.resolve("attendee-staff-android.offer.json"));
        byte[] sig=java.nio.file.Files.readAllBytes(root.resolve("attendee-staff-android.offer.p256"));
        byte[] point=java.nio.file.Files.readAllBytes(root.resolve("native-p256-test-public-key.bin"));
        String hostKey="7b7adcdc42710adc91d0188acd180af1e5addede31fc7915d0a720063e9476d3";
        long historical=1798652337L;
        lfc.update.NativeOffer.Verified verified=lfc.update.NativeOffer.verifyP256(raw,sig,point,hostKey,"attendee-staff-android","bench-fixture-test","linux-x86_64-cpython312","0.1.0-dev.0",String.format("%064d",0),1,historical);
        check(verified.manifestSha256.equals("feffb792a567e99bcb68944796e7d3b02a5c162f70369427dfa5a2911130e26a")&&!verified.installAllowed(),"20 historical exact cohort");
        check(new LaunchUpdateNotice().takePrompt(LaunchUpdateNotice.fromVerified(verified,"0.1.0-dev.31",31),historical)!=null,"21 actual signed newer label");
        check(new LaunchUpdateNotice().takePrompt(LaunchUpdateNotice.fromVerified(verified,"0.1.0-dev.32",32),historical)==null,"22 actual signed same label");
        check(new LaunchUpdateNotice().takePrompt(LaunchUpdateNotice.fromVerified(verified,"0.1.0-dev.33",33),historical)==null,"23 actual signed downgrade");
        check(new LaunchUpdateNotice().takePrompt(LaunchUpdateNotice.fromVerified(verified,"0.1.0-dev.31",31),verified.expiresEpoch)==null,"24 historical receipt expired");
        try{lfc.update.NativeOffer.verifyP256(raw,sig,point,hostKey,"attendee-staff-android","bench-fixture-test","linux-x86_64-cpython312","0.1.0-dev.0",String.format("%064d",0),1,verified.expiresEpoch);throw new AssertionError("25 expired receipt accepted");}catch(java.security.GeneralSecurityException denied){}
        System.out.println("25 launch-time TEST notice checks passed (6 historical signed receipt checks; no fresh admission)");
    }
}
