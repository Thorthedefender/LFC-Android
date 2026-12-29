package lfc.android;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.text.Normalizer;
import lfc.android.api.PublicSchedule;
import lfc.android.api.PublicScheduleCache;

/** Accessible plain-text preview, keeps cached status and display limits explicit. */
public final class ScheduleContent {
    private static final int MAX_BODY=60000;
    public static final int MAX_QUERY=100;
    public final String title,body,status;
    private final PublicScheduleCache.Snapshot snapshot;

    public ScheduleContent(PublicScheduleCache.Snapshot snapshot){this(snapshot,"");}
    public ScheduleContent search(String query){return new ScheduleContent(snapshot,query);}
    private static String normalize(String value){
        return Normalizer.normalize(value,Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }
    private ScheduleContent(PublicScheduleCache.Snapshot snapshot,String query){
        if(query==null||query.length()>MAX_QUERY)throw new IllegalArgumentException("Invalid schedule search");
        this.snapshot=snapshot;
        String keyword=normalize(query).replaceAll("[\\s\\p{Z}]+"," ").trim();
        String[] terms=keyword.isEmpty()?new String[0]:keyword.split(" ");
        PublicSchedule schedule=snapshot.schedule;
        title=schedule.eventLabel;
        List<PublicSchedule.Entry> entries=new ArrayList<>();
        for(PublicSchedule.Entry row:schedule.entries){
            String text=normalize(row.title+" "+row.summary+" "+row.room);
            boolean matches=true;
            for(String term:terms)if(!text.contains(term)){matches=false;break;}
            if(matches)entries.add(row);
        }
        entries.sort(Comparator.comparing((PublicSchedule.Entry row)->row.startsAt)
                               .thenComparing(row->row.id));
        StringBuilder result=new StringBuilder();
        String day="";
        int shown=0;
        for(PublicSchedule.Entry row:entries){
            String startDay=row.startsAt.substring(0,10);
            String heading=day.equals(startDay)?"":startDay+" (UTC)\n";
            String item=heading+row.title+"\n"+row.room+"\n"+row.startsAt+" to "+row.endsAt+"\n"+row.summary+"\n\n";
            if(result.length()+item.length()>MAX_BODY)break;
            result.append(item);
            day=startDay;
            shown++;
        }
        body=result.length()==0?(schedule.entries.isEmpty()?"No published sessions.":"No published sessions match your search."):result.toString();
        String freshness=snapshot.cached?"Offline cached schedule (not current); checked at "+snapshot.fetchedAt:"Current Staff-System schedule";
        status=freshness+" · Showing "+shown+" of "+entries.size()+
            (terms.length==0?" published sessions":" matching sessions ("+schedule.entries.size()+" published sessions total)")+
            (shown<entries.size()?" (preview limited).":".");
    }
}
