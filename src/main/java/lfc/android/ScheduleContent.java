package lfc.android;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lfc.android.api.PublicSchedule;
import lfc.android.api.PublicScheduleCache;

/** Accessible plain-text preview, keeps cached status and display limits explicit. */
public final class ScheduleContent {
    private static final int MAX_BODY=60000;
    public final String title,body,status;
    public ScheduleContent(PublicScheduleCache.Snapshot snapshot){
        PublicSchedule schedule=snapshot.schedule;
        title=schedule.eventLabel;
        List<PublicSchedule.Entry> entries=new ArrayList<>(schedule.entries);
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
        body=result.length()==0?"No published sessions.":result.toString();
        String freshness=snapshot.cached?"Offline cached schedule (not current); checked at "+snapshot.fetchedAt:"Current Staff-System schedule";
        status=freshness+" · Showing "+shown+" of "+entries.size()+" published sessions"+(shown<entries.size()?" (preview limited).":".");
    }
}
