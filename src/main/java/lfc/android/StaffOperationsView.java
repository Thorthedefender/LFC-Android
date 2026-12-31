package lfc.android;

import android.app.Activity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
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
        programRows.setText(StaffOperationsContent.program(p));
        final int generation=++programGeneration;programRows.postDelayed(new Runnable(){public void run(){if(generation==programGeneration){clearProgram();programRows.setText("Display ended. Refresh for current authorized data.");}}},30000L);
    }
    void show(StaffOperations.Vendors p){
        vendorRows.setText(StaffOperationsContent.vendors(p));
        final int generation=++vendorGeneration;vendorRows.postDelayed(new Runnable(){public void run(){if(generation==vendorGeneration){clearVendors();vendorRows.setText("Display ended. Refresh for current authorized data.");}}},30000L);
    }
    void clearProgram(){programGeneration++;programRows.setText("");}
    void clearVendors(){vendorGeneration++;vendorRows.setText("");}
    void clear(){clearProgram();clearVendors();}
}
