package lfc.android;

import android.app.Activity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Map;
import java.util.Locale;
import lfc.android.api.StaffOperations;

/** Presentation only; scoped management reads require fresh provider checks. */
final class StaffOperationsView {
    final LinearLayout program,vendors;
    final Button refreshProgram,refreshVendors;
    private final Activity activity;
    private final TextView programRows,vendorRows;
    private int programGeneration,vendorGeneration;
    StaffOperationsView(Activity activity){
        this.activity=activity;
        program=section("Program and rooms","Read-only owning Staff projection. UTC times, current application and room state.");
        vendors=section("Vendor applications","Read-only owning Staff projection. Allocation and review state, not payment settlement.");
        refreshProgram=button("Refresh scoped program");refreshVendors=button("Refresh scoped vendors");
        programRows=label("",16);vendorRows=label("",16);
        program.addView(refreshProgram);program.addView(programRows);vendors.addView(refreshVendors);vendors.addView(vendorRows);
    }
    private LinearLayout section(String title,String summary){
        LinearLayout p=new LinearLayout(activity);p.setOrientation(LinearLayout.VERTICAL);p.setSaveEnabled(false);
        TextView h=label(title,20);if(android.os.Build.VERSION.SDK_INT>=28)h.setAccessibilityHeading(true);p.addView(h);p.addView(label(summary,16));p.setVisibility(View.GONE);return p;
    }
    private TextView label(String value,int size){TextView v=new TextView(activity);v.setText(value);v.setTextSize(size);v.setSaveEnabled(false);return v;}
    private Button button(String title){Button b=new Button(activity);b.setText(title);b.setAllCaps(false);b.setMinHeight((int)(48*activity.getResources().getDisplayMetrics().density+.5f));return b;}
    void show(StaffOperations.Program p){
        Map<String,String> names=StaffOperations.names(p);StringBuilder out=new StringBuilder();
        out.append(p.limited?"Limited provider projection (more rows exist).\n":"Current authorized event projection.\n");
        out.append("\nRooms (").append(p.rooms.size()).append(")\n");
        for(StaffOperations.Room r:p.rooms)out.append(r.name).append(" • capacity ").append(r.capacity).append('\n');
        out.append("\nApplications (").append(p.panels.size()).append(")\n");
        for(StaffOperations.Panel row:p.panels)out.append(row.title).append(" • ").append(row.state).append(" • ").append(row.minutes).append(" min\n");
        out.append("\nScheduled items (").append(p.items.size()).append(")\n");
        for(StaffOperations.Item i:p.items){
            out.append(names.containsKey(i.application)?names.get(i.application):"Application "+i.application).append(" • ").append(i.state).append('\n');
            out.append(names.containsKey(i.room)?names.get(i.room):"Room "+i.room).append("\n").append(i.starts).append(" — ").append(i.ends).append("\n");
        }
        programRows.setText(out.toString());
        final int generation=++programGeneration;programRows.postDelayed(new Runnable(){public void run(){if(generation==programGeneration){clearProgram();programRows.setText("Display ended. Refresh for current authorized data.");}}},30000L);
    }
    void show(StaffOperations.Vendors p){
        StringBuilder out=new StringBuilder(p.limited?"Limited provider projection (more rows exist).\n":"Current authorized event projection.\n");
        out.append("\nApplications (").append(p.applications.size()).append(")\n");
        for(StaffOperations.Vendor row:p.applications){
            out.append(row.name).append(" • ").append(row.kind).append('\n').append("Review: ").append(row.review).append(" • Allocation: ").append(row.allocation==null?"not allocated":row.allocation).append('\n');
            if(row.feeMinor!=null)out.append("Allocated fee: USD ").append(String.format(Locale.ROOT,"%d.%02d",row.feeMinor/100,row.feeMinor%100)).append(" (not a payment status)\n");
            out.append('\n');
        }
        vendorRows.setText(out.toString());
        final int generation=++vendorGeneration;vendorRows.postDelayed(new Runnable(){public void run(){if(generation==vendorGeneration){clearVendors();vendorRows.setText("Display ended. Refresh for current authorized data.");}}},30000L);
    }
    void clearProgram(){programGeneration++;programRows.setText("");}
    void clearVendors(){vendorGeneration++;vendorRows.setText("");}
    void clear(){clearProgram();clearVendors();}
}
