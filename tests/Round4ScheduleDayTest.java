package lfc.android;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.Arrays;
import lfc.android.api.PublicScheduleCache;

/** Explicit day/room navigation in the actual public schedule screen model. */
public final class Round4ScheduleDayTest {
    private static final String EVENT="00000000-0000-4000-8000-000000000001";
    private static int checks;
    private static void check(String message,boolean condition){
        if(!condition)throw new AssertionError(message);
        checks++;System.out.println("PASS "+message);
    }
    private static String item(String id,String title,String room,String start,String end){
        return "{\"id\":\"00000000-0000-4000-8000-00000000000"+id+"\",\"title\":\""+title+"\",\"summary\":\"Fixture\",\"room\":\""+room+"\",\"starts_at\":\""+start+"\",\"ends_at\":\""+end+"\"}";
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("lfc-schedule-days-");
        try{
            String raw="{\"event_id\":\""+EVENT+"\",\"event_label\":\"Fixture\",\"starts_at\":\"2027-11-06T00:00:00.000Z\",\"ends_at\":\"2027-11-09T00:00:00.000Z\",\"items\":["+
                item("2","Late panel","Hall A","2027-11-07T04:30:00.000Z","2027-11-07T06:00:00.000Z")+","+
                item("3","First repeat","Hall B","2027-11-07T06:15:00.000Z","2027-11-07T06:45:00.000Z")+","+
                item("4","Second repeat","Hall B","2027-11-07T07:15:00.000Z","2027-11-07T07:45:00.000Z")+"]}";
            PublicScheduleCache cache=new PublicScheduleCache(root);
            ScheduleContent base=new ScheduleContent(cache.save(EVENT,raw.getBytes(StandardCharsets.UTF_8),1000));
            ZoneId zone=ZoneId.of("America/Chicago");
            ScheduleContent local=base.filter("",zone,"","");
            check("distinct days by selected timezone",local.days(zone).equals(Arrays.asList("2027-11-06","2027-11-07")));
            check("exact room choices",local.rooms().equals(Arrays.asList("Hall A","Hall B")));
            check("zone visible",local.status.contains("America/Chicago"));
            check("both dates and offsets at midnight",local.body.contains("2027-11-06 23:30 -05:00")&&local.body.contains("2027-11-07 01:00 -05:00"));
            check("DST repeated hour distinct and chronologically correct",local.body.indexOf("First repeat")<local.body.indexOf("Second repeat")&&local.body.contains("2027-11-07 01:15 -05:00")&&local.body.contains("2027-11-07 01:15 -06:00"));
            ScheduleContent day=base.filter("",zone,"2027-11-06","");
            check("filter by chosen local start day",day.body.contains("Late panel")&&!day.body.contains("First repeat")&&day.status.contains("1 of 1 matching sessions (3 published sessions total)"));
            check("combine search, room, day",base.filter("second",zone,"2027-11-07","Hall B").body.contains("Second repeat")&&!base.filter("second",zone,"2027-11-07","Hall B").body.contains("First repeat"));
            check("stale day produces explicit no matches",base.filter("",zone,"2027-11-08","").body.equals("No published sessions match your search."));
            check("room match is exact",base.filter("",zone,"","Hall").body.equals("No published sessions match your search."));
            check("clearing restores full view",base.filter("",ZoneId.of("UTC"),"","").body.equals(base.body));
            check("cached view not current",new ScheduleContent(cache.load(EVENT,1001)).filter("",zone,"2027-11-07","Hall B").status.contains("not current"));
            check("source retains original entries",base.days(ZoneId.of("UTC")).equals(Arrays.asList("2027-11-07"))&&base.body.contains("Late panel"));
            System.out.println(checks+" schedule navigation checks passed");
        }finally{Files.deleteIfExists(root.resolve(EVENT+".schedule"));Files.deleteIfExists(root);}
    }
}
