package lfc.android;

import android.app.Activity;
import android.os.SystemClock;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import lfc.android.api.Workboard;

/** Transient scoped staff tasks, notices and inventory read-only projection. */
final class StaffWorkboardView {
    final LinearLayout section;
    final Button refresh,start,complete,cancel;
    private final Activity activity;
    private final Spinner tasks;
    private final TextView projection;
    private Workboard.View current;
    private long deadline;
    private int generation;
    StaffWorkboardView(Activity activity){
        this.activity=activity;section=new LinearLayout(activity);section.setOrientation(LinearLayout.VERTICAL);section.setSaveEnabled(false);
        TextView title=label("Workboard and internal notices",20);if(android.os.Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        section.addView(title);section.addView(label("Current assigned-scope tasks, published notices and authorized inventory. No private finance or safety data.",16));
        refresh=button("Refresh owning workboard");tasks=new Spinner(activity);tasks.setSaveEnabled(false);tasks.setContentDescription("Select authorized current task");
        start=button("Review task start");complete=button("Review completion");cancel=button("Review cancellation");
        projection=label("",16);for(View v:new View[]{refresh,tasks,start,complete,cancel,projection})section.addView(v);
        section.setVisibility(View.GONE);
    }
    private TextView label(String value,int size){TextView v=new TextView(activity);v.setText(value);v.setTextSize(size);v.setSaveEnabled(false);return v;}
    private Button button(String title){Button b=new Button(activity);b.setText(title);b.setAllCaps(false);b.setMinHeight((int)(48*activity.getResources().getDisplayMetrics().density+.5f));return b;}
    void observe(Runnable r){tasks.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
        public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){r.run();}
        public void onNothingSelected(android.widget.AdapterView<?> p){r.run();}
    });}
    boolean valid(){return current!=null&&!current.limited&&SystemClock.elapsedRealtime()<deadline;}
    long reviewedUntil(){return valid()?deadline:0;}
    Workboard.Task selected(){Object row=tasks.getSelectedItem();return valid()&&row instanceof Workboard.Task?(Workboard.Task)row:null;}
    void show(Workboard.View v,Runnable expired){
        clear();current=v;deadline=SystemClock.elapsedRealtime()+30000L;
        ArrayAdapter<Workboard.Task> adapter=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,WorkboardContent.selectable(v));
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);tasks.setAdapter(adapter);
        projection.setText(WorkboardContent.render(v));
        final int token=++generation;projection.postDelayed(new Runnable(){public void run(){if(token==generation){clear();projection.setText("Display ended. Refresh for current authorized workboard.");expired.run();}}},30000L);
    }
    void clear(){generation++;current=null;deadline=0;tasks.setAdapter(null);projection.setText("");}
    void controls(boolean authorized,boolean idle,boolean manager){
        Workboard.Task task=selected();refresh.setEnabled(authorized&&idle);tasks.setEnabled(authorized&&idle&&valid()&&task!=null);
        start.setEnabled(authorized&&idle&&task!=null&&task.permits("in-progress",manager));complete.setEnabled(authorized&&idle&&task!=null&&task.permits("completed",manager));
        cancel.setVisibility(manager?View.VISIBLE:View.GONE);cancel.setEnabled(authorized&&idle&&manager&&task!=null&&task.permits("cancelled",true));
    }
}
