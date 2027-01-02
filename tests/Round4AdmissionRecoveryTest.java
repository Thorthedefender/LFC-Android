package lfc.android;

import lfc.android.api.StaffAdmission;
import lfc.android.api.StaffClient;
import lfc.android.api.Json;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/** Same controller used by StaffActivity; no Android runtime or persisted credential. */
public final class Round4AdmissionRecoveryTest {
    private static String read(String path)throws Exception{return new String(Files.readAllBytes(Paths.get(path)),StandardCharsets.US_ASCII);}
    private static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);System.out.println("PASS "+message);}
    @SuppressWarnings("unchecked")
    private static Map<String,Object> json(String raw){return (Map<String,Object>)Json.parse(raw.getBytes(StandardCharsets.UTF_8));}
    public static void main(String[] args)throws Exception{
        if(args.length==7){
            String ca=Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[3])));
            try(StaffClient client=new StaffClient(args[0],args[0],args[1],args[2],ca)){
                client.connect(read(args[4]),read(args[5]));String badge=read(args[6]);
                StaffAdmission flow=new StaffAdmission();StaffAdmission.Attempt first=flow.prepare(badge);
                boolean held=false;try{flow.accept(first,first.send(client));}catch(IOException invalid){held=true;}
                check(held&&flow.pending()&&flow.prepare("replacement.badge")==first,"Contradictory reply retains original attempt");
                StaffAdmission.Receipt unavailable=flow.accept(first,first.send(client));
                check(!unavailable.resolved()&&"unavailable".equals(unavailable.state)&&flow.prepare("")==first,"Owning reference unavailable retains exact attempt");
                StaffAdmission.Receipt recovered=flow.accept(first,first.send(client));
                check(recovered.resolved()&&"confirmed".equals(recovered.state)&&!flow.pending(),"Exact historical receipt recovered after closure");
                StaffAdmission.Attempt next=flow.prepare(badge);
                check(!first.scan.equals(next.scan)&&!first.operation.equals(next.operation),"Only resolved attempt allows new references");
                check(!flow.accept(next,next.send(client)).resolved()&&flow.pending(),"New closed-event scan held");
                flow.clear();check(!flow.pending(),"Session exit clears in-memory attempt");
            }
            return;
        }
        if(args.length!=0)throw new IllegalArgumentException("Fixture arguments");
        String badge="LFCB1.synthetic-only";
        StaffAdmission flow=new StaffAdmission();StaffAdmission.Attempt attempt=flow.prepare(badge);
        check(!attempt.references().contains(badge),"Public references do not display credential");
        for(String state:new String[]{"unavailable","conflict"}){
            StaffAdmission.Receipt r=flow.accept(attempt,json("{\"delivery\":\"responded\",\"result\":{\"status\":\""+state+"\"}}"));
            check(!r.resolved()&&flow.prepare("changed")==attempt&&r.describe().contains("No new admission confirmed"),"Unresolved owning "+state+" holds same attempt");
        }
        for(String delivery:new String[]{"pending","unknown","rejected","conflict"}){
            StaffAdmission.Receipt r=flow.accept(attempt,json("{\"delivery\":\""+delivery+"\"}"));
            check(!r.resolved()&&flow.prepare("")==attempt,"Unresolved delivery "+delivery+" holds same attempt");
        }
        for(String raw:new String[]{
            "{\"delivery\":\"responded\"}",
            "{\"delivery\":\"responded\",\"result\":{\"status\":\"paid\"}}",
            "{\"delivery\":\"responded\",\"result\":{\"status\":\"confirmed\",\"extra\":1}}",
            "{\"delivery\":\"unknown\",\"result\":{\"status\":\"confirmed\"}}",
            "{\"delivery\":\"responded\",\"result\":{\"status\":null}}"
        }){
            boolean held=false;try{flow.accept(attempt,json(raw));}catch(IOException invalid){held=true;}
            check(held&&flow.prepare("")==attempt,"Contradictory receipt cannot clear original attempt");
        }
        for(String state:new String[]{"confirmed","already-confirmed","invalid","revoked-or-unknown","not-admissible"}){
            StaffAdmission.Attempt old=flow.prepare(badge);
            StaffAdmission.Receipt r=flow.accept(old,json("{\"delivery\":\"responded\",\"result\":{\"status\":\""+state+"\"}}"));
            check(r.resolved()&&!flow.pending()&&!flow.prepare(badge).scan.equals(old.scan),"Terminal owning "+state+" releases exact attempt");
        }
        flow.clear();
        boolean denied=false;try{flow.accept(attempt,json("{\"delivery\":\"responded\",\"result\":{\"status\":\"confirmed\"}}"));}catch(IOException invalid){denied=true;}
        check(denied&&!flow.pending(),"Late response after session exit refused");
        denied=false;try{flow.prepare(" ");}catch(IllegalArgumentException invalid){denied=true;}
        check(denied&&!flow.pending(),"Invalid credential does not create attempt");
    }
}
