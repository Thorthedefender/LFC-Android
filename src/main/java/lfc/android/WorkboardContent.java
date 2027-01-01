package lfc.android;

import lfc.android.api.Workboard;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Pure transient workboard presentation used by the native view. */
final class WorkboardContent {
    private WorkboardContent(){}
    // Match visible active groups; history remains readable but is never an
    // action choice. A limited projection offers no mutation choices at all.
    static List<Workboard.Task> selectable(Workboard.View v){
        if(v.limited)return Collections.emptyList();
        List<Workboard.Task> rows=new ArrayList<>();
        for(String state:new String[]{"in-progress","assigned"})
            for(Workboard.Task t:v.tasks)if(state.equals(t.state))rows.add(t);
        return Collections.unmodifiableList(rows);
    }
    static String render(Workboard.View v){
        StringBuilder out=new StringBuilder(v.limited?"Limited owning projection; task transitions disabled.\n":"Current owning scope.\n");
        out.append("\nTasks shown: ").append(v.tasks.size()).append('\n');
        if(v.tasks.isEmpty())out.append("No tasks returned.\n");
        else{
            group(out,v,"In progress","in-progress");
            group(out,v,"Assigned","assigned");
            group(out,v,"History","completed","cancelled");
        }
        if(!v.limited&&selectable(v).isEmpty())out.append("No current tasks available for transition.\n");
        out.append("\nPublished internal notices (").append(v.announcements.size()).append(")\n");
        if(v.announcements.isEmpty())out.append("No published notices returned.\n");
        for(Workboard.Notice n:v.announcements)out.append(n.title).append("\n").append(n.body).append("\nReference: ").append(n.id).append("\n\n");
        out.append("\nAuthorized inventory rows (").append(v.inventory.size()).append(")\n");
        for(Workboard.Stock stock:v.inventory)out.append(stock.name).append(" · ").append(stock.available).append(" / ").append(stock.total).append(" available · ").append(stock.id).append('\n');
        out.append("No listed inventory may mean no grant or no rows. Read-only here.");
        return out.toString();
    }
    private static void group(StringBuilder out,Workboard.View v,String title,String... states){
        int count=0;
        for(Workboard.Task t:v.tasks)if(matches(t,states))count++;
        out.append(title).append(" (").append(count).append(")\n");
        for(Workboard.Task t:v.tasks)if(matches(t,states))out.append(t).append('\n');
    }
    private static boolean matches(Workboard.Task task,String[] states){
        for(String state:states)if(state.equals(task.state))return true;
        return false;
    }
}
