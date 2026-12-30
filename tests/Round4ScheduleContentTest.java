package lfc.android;

import lfc.android.api.PublicScheduleCache;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Local public fixture through the actual cache and screen content. No transport. */
public final class Round4ScheduleContentTest {
    private static final String EVENT="00000000-0000-4000-8000-000000000001";
    private static int failures;
    private static void check(String name,boolean good){
        System.out.println((good?"PASS ":"FAIL ")+name);if(!good)failures++;
    }
    private static String row(int n,String title,String start,String end,String summary){
        return String.format(Locale.ROOT,
            "{\"id\":\"00000000-0000-4000-8000-%012x\",\"title\":\"%s\",\"summary\":\"%s\",\"room\":\"Room A\",\"starts_at\":\"%s\",\"ends_at\":\"%s\"}",n,title,summary,start,end);
    }
    private static byte[] fixture(List<String> rows){
        return ("{\"event_id\":\""+EVENT+"\",\"event_label\":\"Fixture event\",\"starts_at\":\"2027-01-01T00:00:00.000Z\",\"ends_at\":\"2027-01-04T00:00:00.000Z\",\"items\":["+String.join(",",rows)+"]}").getBytes(StandardCharsets.UTF_8);
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("lfc-schedule-view-");
        try {
            PublicScheduleCache cache=new PublicScheduleCache(dir);
            String early=row(2,"Early session","2027-01-01T23:30:00.000Z","2027-01-02T00:30:00.000Z","Early summary");
            String later=row(3,"Later session","2027-01-02T16:00:00.000Z","2027-01-02T17:00:00.000Z","Later summary");
            PublicScheduleCache.Snapshot snap=cache.save(EVENT,fixture(List.of(later,early)),1000);
            ScheduleContent current=new ScheduleContent(snap);
            check("chronological without mutating projection",current.body.indexOf("Early session")<current.body.indexOf("Later session")&&snap.schedule.entries.get(0).title.equals("Later session"));
            check("UTC start-day groups",current.body.contains("2027-01-01 (UTC)")&&current.body.contains("2027-01-02 (UTC)"));
            check("exact crossing-midnight end",current.body.contains("2027-01-02T00:30:00.000Z"));
            check("returned session count",current.status.contains("2 of 2 published sessions"));
            ScheduleContent searched=current.search("EARLY  room");
            check("case-insensitive multi-term title and room",searched.body.contains("Early session")&&!searched.body.contains("Later session"));
            check("count retains full source total",searched.status.contains("1 of 1 matching sessions (2 published sessions total)"));
            check("summary searchable",current.search("later summary").body.contains("Later session"));
            check("no-match distinct",current.search("not here").body.equals("No published sessions match your search.")&&current.search("not here").status.contains("0 of 0 matching sessions"));
            check("clear restores original projection",searched.search("").body.equals(current.body)&&searched.search("").status.equals(current.status));
            check("unicode whitespace blank clears",current.search("\u00a0").body.equals(current.body));
            boolean denied=false;try{current.search("x".repeat(101));}catch(IllegalArgumentException expected){denied=true;}
            check("overlong query denied",denied);
            ScheduleContent unicode=new ScheduleContent(cache.save(EVENT,fixture(List.of(row(4,"Café","2027-01-02T16:00:00.000Z","2027-01-02T17:00:00.000Z","Fixture"))),1000));
            check("canonical equivalence",unicode.search("CAFE\u0301").body.contains("Café"));
            ScheduleContent international=new ScheduleContent(cache.save(EVENT,fixture(List.of(
                row(5,"Straße panel","2027-01-02T16:00:00.000Z","2027-01-02T17:00:00.000Z","German"),
                row(6,"ΟΣ","2027-01-02T16:00:00.000Z","2027-01-02T17:00:00.000Z","Greek"),
                row(7,"Oﬃce workshop","2027-01-02T16:00:00.000Z","2027-01-02T17:00:00.000Z","Ligature"),
                row(8,"Istanbul session","2027-01-02T16:00:00.000Z","2027-01-02T17:00:00.000Z","Plain I"),
                row(9,"İstanbul arts","2027-01-02T16:00:00.000Z","2027-01-02T17:00:00.000Z","Dotted I"))),1000));
            check("German full case fold",international.search("STRASSE").body.contains("Straße panel"));
            check("Greek sigma folding",international.search("οσ").body.contains("ΟΣ"));
            check("ligature full case fold",international.search("office").body.contains("Oﬃce workshop"));
            check("dotless i stays distinct",international.search("ıstanbul").body.equals("No published sessions match your search."));
            check("dotted i retains accent",international.search("i\u0307stanbul").body.contains("İstanbul arts")&&!international.search("i\u0307stanbul").body.contains("Istanbul session"));
            cache.save(EVENT,fixture(List.of(later,early)),1000);
            ScheduleContent offline=new ScheduleContent(cache.load(EVENT,1001));
            check("offline claim retained",offline.status.contains("not current")&&offline.body.equals(current.body));
            check("filtered cache stays explicitly offline",offline.search("EARLY").status.contains("not current")&&offline.search("EARLY").body.contains("Early session"));
            List<String> oversized=new ArrayList<>();
            for(int i=0;i<150;i++)oversized.add(row(i+20,"Fixture session "+i,"2027-01-02T16:00:00.000Z","2027-01-02T17:00:00.000Z","v".repeat(500)));
            ScheduleContent bounded=new ScheduleContent(cache.save(EVENT,fixture(oversized),1002));
            check("strict body bound",bounded.body.length()<=60000);
            check("omissions disclosed",bounded.status.contains("150 published sessions")&&bounded.status.contains("preview limited"));
            check("filter before display bound",bounded.search("Fixture session 149").body.contains("Fixture session 149")&&bounded.search("Fixture session 149").status.contains("150 published sessions total"));
            check("whole rows only",bounded.body.endsWith("\n\n"));
            ScheduleContent empty=new ScheduleContent(cache.save(EVENT,fixture(List.of()),1003));
            check("empty explicit",empty.body.equals("No published sessions.")&&empty.status.contains("0 of 0 published sessions"));
            check("empty publication distinct during search",empty.search("test").body.equals("No published sessions."));
        } finally {
            Files.deleteIfExists(dir.resolve(EVENT+".schedule"));Files.deleteIfExists(dir);
        }
        if(failures>0)throw new AssertionError(failures+" checks failed");
    }
}
