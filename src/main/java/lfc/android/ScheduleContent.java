package lfc.android;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.time.Instant;
import java.time.ZoneId;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import lfc.android.api.PublicSchedule;
import lfc.android.api.PublicScheduleCache;

/** Accessible plain-text preview, keeps cached status and display limits explicit. */
public final class ScheduleContent {
    private static final int MAX_BODY=60000;
    public static final int MAX_QUERY=100;
    public final String title,body,status;
    private final PublicScheduleCache.Snapshot snapshot;
    private final ZoneId zone;
    private final String dayFilter,roomFilter;
    private static final ZoneId UTC=ZoneId.of("UTC");
    private static final DateTimeFormatter LOCAL_TIME=DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm XXX",Locale.ROOT);
    public final String eventId;

    public ScheduleContent(PublicScheduleCache.Snapshot snapshot){this(snapshot,"",UTC,"","");}
    public ScheduleContent search(String query){return filter(query,zone,dayFilter,roomFilter);}
    public ScheduleContent filter(String query,ZoneId zone,String day,String room){
        return new ScheduleContent(snapshot,query,zone,day,room);
    }
    private static String localDay(String stamp,ZoneId zone){
        return Instant.parse(stamp).atZone(zone).toLocalDate().toString();
    }
    private static String time(String stamp,ZoneId zone){
        return zone.equals(UTC)?stamp:LOCAL_TIME.format(Instant.parse(stamp).atZone(zone));
    }
    public List<String> days(ZoneId zone){
        TreeSet<String> days=new TreeSet<>();
        for(PublicSchedule.Entry row:snapshot.schedule.entries)days.add(localDay(row.startsAt,zone));
        return new ArrayList<>(days);
    }
    public List<String> rooms(){
        TreeSet<String> rooms=new TreeSet<>();
        for(PublicSchedule.Entry row:snapshot.schedule.entries)rooms.add(row.room);
        return new ArrayList<>(rooms);
    }
    private static String normalize(String value){
        return ScheduleSearchFold.fold(value);
    }
    private ScheduleContent(PublicScheduleCache.Snapshot snapshot,String query,ZoneId zone,String day,String room){
        if(query==null||query.length()>MAX_QUERY)throw new IllegalArgumentException("Invalid schedule search");
        if(zone==null||day==null||room==null||room.length()>100)throw new IllegalArgumentException("Invalid schedule filter");
        if(!day.isEmpty()&&!LocalDate.parse(day).toString().equals(day))throw new IllegalArgumentException("Invalid schedule day");
        this.snapshot=snapshot;this.zone=zone;dayFilter=day;roomFilter=room;
        String keyword=normalize(query).replaceAll("[\\s\\p{Z}]+"," ").trim();
        String[] terms=keyword.isEmpty()?new String[0]:keyword.split(" ");
        PublicSchedule schedule=snapshot.schedule;
        title=schedule.eventLabel;eventId=schedule.eventId;
        List<PublicSchedule.Entry> entries=new ArrayList<>();
        for(PublicSchedule.Entry row:schedule.entries){
            if(!day.isEmpty()&&!localDay(row.startsAt,zone).equals(day))continue;
            if(!room.isEmpty()&&!row.room.equals(room))continue;
            String text=normalize(row.title+" "+row.summary+" "+row.room);
            boolean matches=true;
            for(String term:terms)if(!text.contains(term)){matches=false;break;}
            if(matches)entries.add(row);
        }
        entries.sort(Comparator.comparing((PublicSchedule.Entry row)->row.startsAt)
                               .thenComparing(row->row.id));
        StringBuilder result=new StringBuilder();
        String priorDay="";
        int shown=0;
        for(PublicSchedule.Entry row:entries){
            String startDay=localDay(row.startsAt,zone);
            String heading=priorDay.equals(startDay)?"":startDay+" ("+zone.getId()+")\n";
            String item=heading+row.title+"\n"+row.room+"\n"+time(row.startsAt,zone)+" to "+time(row.endsAt,zone)+"\n"+row.summary+"\n\n";
            if(result.length()+item.length()>MAX_BODY)break;
            result.append(item);
            priorDay=startDay;
            shown++;
        }
        body=result.length()==0?(schedule.entries.isEmpty()?"No published sessions.":"No published sessions match your search."):result.toString();
        String freshness=snapshot.cached?"Offline cached schedule (not current); checked at "+snapshot.fetchedAt:"Current Staff-System schedule";
        status=freshness+" · Showing "+shown+" of "+entries.size()+
            (terms.length==0&&day.isEmpty()&&room.isEmpty()?" published sessions":" matching sessions ("+schedule.entries.size()+" published sessions total)")+
            (shown<entries.size()?" (preview limited).":".")+
            (zone.equals(UTC)?"":" Times: "+zone.getId()+".")+
            (day.isEmpty()?"":" Starts on "+day+".")+
            (room.isEmpty()?"":" Room: "+room+".");
    }
}
