package lfc.android;

import lfc.android.api.Workboard;

/** Pure transient workboard presentation used by the native view. */
final class WorkboardContent {
    private WorkboardContent(){}
    static String render(Workboard.View v){
        StringBuilder out=new StringBuilder(v.limited?"Limited owning projection; task transitions disabled.\n":"Current owning scope.\n");
        out.append("\nTasks shown: ").append(v.tasks.size()).append('\n');
        if(v.tasks.isEmpty())out.append("No tasks returned.\n");
        else{
            group(out,v,"In progress","in-progress");
            group(out,v,"Assigned","assigned");
            group(out,v,"History","completed","cancelled");
        }
        out.append("\nPublished internal notices (").append(v.announcements.size()).append(")\n");
        if(v.announcements.isEmpty())out.append("No published notices returned.\n");
        for(Workboard.Notice n:v.announcements)out.append(n.title).append("\n").append(n.body).append("\n\n");
        out.append("\nAuthorized inventory rows (").append(v.inventory.size()).append(")\n");
        for(Workboard.Stock stock:v.inventory)out.append(stock.name).append(" · ").append(stock.available).append(" / ").append(stock.total).append(" available\n");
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
