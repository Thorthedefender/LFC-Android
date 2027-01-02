package lfc.android;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Base64;

/** Actual PublicFeed -> Staff TEST HTTPS -> cache -> schedule screen. */
public final class Round4ScheduleDayHttpsTest {
    private static void check(boolean value){if(!value)throw new AssertionError("Unexpected public schedule view");}
    public static void main(String[] args)throws Exception{
        String cert=Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[3])));
        PublicFeed feed=new PublicFeed(args[0],args[0],args[1],args[2],cert);
        Path root=Files.createTempDirectory("lfc-public-day-");
        try{
            ScheduleContent current=feed.schedule(root,1000);
            ZoneId zone=ZoneId.of("America/Chicago");
            check(current.eventId.equals(args[2])&&current.title.equals("Synthetic event"));
            check(current.days(zone).equals(Arrays.asList("2027-01-01","2027-01-02")));
            check(current.rooms().equals(Arrays.asList("Hall A","Hall B")));
            ScheduleContent first=current.filter("",zone,"2027-01-01","Hall A");
            check(first.body.contains("Late panel")&&!first.body.contains("Morning panel")&&first.body.contains("2027-01-01 23:30 -06:00")&&first.status.contains("1 of 1 matching sessions (2 published sessions total)"));
            ScheduleContent second=current.filter("morning",zone,"2027-01-02","Hall B");
            check(second.body.contains("Morning panel")&&!second.body.contains("Late panel"));
            PublicFeed offline=new PublicFeed("https://127.0.0.1:1","https://127.0.0.1:1",args[1],args[2],cert);
            check(offline.schedule(root,1001).filter("",zone,"2027-01-01","Hall A").status.contains("not current"));
            System.out.println("Actual pinned Staff HTTPS local-day and room navigation; offline advisory cache retained");
        }finally{Files.deleteIfExists(root.resolve(args[2]+".schedule"));Files.deleteIfExists(root);}
    }
}
