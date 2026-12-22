package lfc.android;

import lfc.android.api.PublicSchedule;
import lfc.android.api.PublicScheduleCache;

/** Accessible plain-text preview, keeps cached status explicit. */
public final class ScheduleContent {
    public final String title,body,status;
    public ScheduleContent(PublicScheduleCache.Snapshot snapshot){
        PublicSchedule schedule=snapshot.schedule;
        title=schedule.eventLabel;
        StringBuilder result=new StringBuilder();
        for(PublicSchedule.Entry row:schedule.entries){
            if(result.length()>60000)break;
            result.append(row.title).append('\n').append(row.room).append(" · ").append(row.startsAt).append(" UTC\n").append(row.summary).append("\n\n");
        }
        body=result.length()==0?"No published sessions.":result.toString();
        status=snapshot.cached?"Offline cached schedule (not current); checked at "+snapshot.fetchedAt:"Current Staff-System schedule";
    }
}
