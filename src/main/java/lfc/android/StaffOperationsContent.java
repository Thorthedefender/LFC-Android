package lfc.android;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import lfc.android.api.StaffOperations;

/** Pure display of existing read-only Staff projections. */
final class StaffOperationsContent {
    private StaffOperationsContent(){}
    static String program(StaffOperations.Program p){
        Map<String,String> rooms=new HashMap<>(),panels=new HashMap<>();
        Set<String> scheduled=new HashSet<>();
        for(StaffOperations.Item i:p.items)scheduled.add(i.application);
        StringBuilder out=new StringBuilder(p.limited?"Limited provider projection (more rows exist). Scheduling coverage is incomplete.\n":"Current authorized event projection.\n");
        out.append("\nRooms (").append(p.rooms.size()).append(")\n");
        if(p.rooms.isEmpty())out.append("No rooms returned.\n");
        for(StaffOperations.Room r:p.rooms){rooms.put(r.id,r.name);out.append(r.name).append(" • capacity ").append(r.capacity).append("\nroom reference: ").append(r.id).append('\n');}
        out.append("\nApplications (").append(p.panels.size()).append(")\n");
        int pending=0,unscheduled=0;
        for(StaffOperations.Panel r:p.panels){
            panels.put(r.id,r.title);
            if(r.state.equals("pending"))pending++;
            if(r.state.equals("approved")&&!scheduled.contains(r.id))unscheduled++;
        }
        if(!p.limited)out.append("Pending review: ").append(pending).append("\nApproved awaiting scheduling: ").append(unscheduled).append('\n');
        if(p.panels.isEmpty())out.append("No applications returned.\n");
        for(StaffOperations.Panel r:p.panels){
            out.append(r.title).append(" • ").append(r.state).append(" • ").append(r.minutes).append(" min");
            if(!p.limited&&r.state.equals("approved")&&!scheduled.contains(r.id))out.append(" • awaiting scheduling");
            out.append("\napplication reference: ").append(r.id).append('\n');
        }
        List<StaffOperations.Item> ordered=new ArrayList<>(p.items);
        ordered.sort(Comparator.comparing((StaffOperations.Item i)->i.starts).thenComparing(i->i.id));
        out.append("\nSchedule items (").append(ordered.size()).append(") — UTC\n");
        if(ordered.isEmpty())out.append("No schedule items returned.\n");
        for(int start=0;start<ordered.size();){
            String day=ordered.get(start).starts.substring(0,10);int end=start+1;
            while(end<ordered.size()&&ordered.get(end).starts.startsWith(day))end++;
            out.append(day).append(" UTC (").append(end-start).append(" shown)\n");
            for(int j=start;j<end;j++){
                StaffOperations.Item i=ordered.get(j);
                out.append(panels.getOrDefault(i.application,"Application label unavailable")).append(" • ").append(i.state).append(" • revision ").append(i.revision).append('\n');
                out.append(rooms.getOrDefault(i.room,"Room label unavailable")).append('\n').append(i.starts).append(" — ").append(i.ends).append('\n');
                out.append("item reference: ").append(i.id).append("\napplication reference: ").append(i.application).append("\nroom reference: ").append(i.room).append('\n');
            }
            start=end;
        }
        return out.toString();
    }
    static String vendors(StaffOperations.Vendors p){
        StringBuilder out=new StringBuilder(p.limited?"Limited provider projection (more rows exist).\n":"Current authorized event projection.\n");
        out.append("\nApplications (").append(p.applications.size()).append(")\n");
        if(!p.limited){
            int pending=0,allocated=0;
            for(StaffOperations.Vendor r:p.applications){if(r.review.equals("pending"))pending++;if(r.review.equals("approved")&&"allocated".equals(r.allocation))allocated++;}
            out.append("Pending review: ").append(pending).append("\nAllocated awaiting publication: ").append(allocated).append('\n');
        }
        if(p.applications.isEmpty())out.append("No applications returned.\n");
        for(StaffOperations.Vendor row:p.applications){
            out.append(row.name).append(" • ").append(row.kind).append('\n').append("application reference: ").append(row.id).append('\n').append("Review: ").append(row.review).append(" • Allocation: ").append(row.allocation==null?"not allocated":row.allocation).append('\n');
            if(row.feeMinor!=null)out.append("Allocated fee: USD ").append(String.format(Locale.ROOT,"%d.%02d",row.feeMinor/100,row.feeMinor%100)).append(" (not a payment status)\n");
            out.append('\n');
        }
        return out.toString();
    }
}
