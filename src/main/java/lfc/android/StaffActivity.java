package lfc.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.LongSupplier;
import lfc.android.api.StaffClient;
import lfc.android.api.StaffAdmission;
import lfc.android.api.StaffQueue;
import lfc.android.api.StaffDesk;
import lfc.android.api.StaffOperations;
import lfc.android.api.Workboard;
import lfc.android.api.StaffShifts;
import lfc.android.api.BadgeDisplay;

/** Non-exported separate staff synthetic mode. Scope and acknowledgement belong to providers. */
public final class StaffActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean active;
    private boolean busy,connected,closing;
    private StaffClient client;
    private volatile StaffDesk desk;
    private StaffDeskView deskView;
    private StaffOperationsView operationsView;
    private StaffWorkboardView workboardView;
    private final android.os.Handler expiryWatch=new android.os.Handler(android.os.Looper.getMainLooper());
    private StaffDeviceStore device;
    private StaffQueue queue;
    private LongSupplier clock;
    private LinearLayout content,loginPanel,workspaceNav,shiftsPanel,admissionPanel,offlinePanel;
    private Button shiftsTab,deskTab,admissionTab,offlineTab,programTab,vendorsTab,workboardTab;
    private int selectedSection=0;
    private static final int SHIFTS=1,DESK=2,ADMISSION=3,OFFLINE=4,PROGRAM=5,VENDORS=6,WORKBOARD=7;
    private EditText staffProof,regProof,credential;
    private Button cameraButton;
    private android.view.TextureView cameraView;
    private StaffCamera camera;
    private TextView status,dashboard,queueState;
    private Spinner shifts;
    private StaffShifts.View shiftProjection;private long shiftUntil;private TextView shiftDetails;
    private Button connect,refreshShifts,shiftApply,scan,enroll,lease,pending,sync,revoke,discard,exit;
    private final StaffAdmission admission=new StaffAdmission();
    private boolean cached,canScan,hasPending;

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);
        if(!RuntimeBench.staffEnabled()){finish();return;}
        active=true;
        ScrollView scroll=new ScrollView(this);content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16),dp(16),dp(16),dp(16));content.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        TextView title=label("Staff operations — TEST ONLY",22);if(android.os.Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);

        staffProof=input("Synthetic Staff proof",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,4096);
        regProof=input("Synthetic Reg staff proof",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,4096);
        connect=button(RuntimeBench.accountSelected()?"Open staff workspace":"Verify staff session");dashboard=label("",16);refreshShifts=button("Load scoped shifts");shifts=new Spinner(this);
        shifts.setSaveEnabled(false);shifts.setContentDescription("Current scoped shifts");shiftApply=button("Review selected shift request");shiftDetails=label("",16);
        credential=input("Signed badge from camera, test scanner or manual input",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,2048);
        cameraButton=button("Open test camera");
        scan=button("Online check-in");enroll=button("Enroll test device");lease=button("Get new five-minute offline lease");pending=button("Queue offline scan — pending only");
        sync=button("Reconcile pending scans");revoke=button("Revoke this test device");discard=button("Remove settled local queue");queueState=label("",16);
        status=label(RuntimeBench.accountSelected()?"Verified account ready. Open the owning staff workspace.":"Enter synthetic proofs.",16);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);exit=button("Sign out and return to public information");
        loginPanel=panel();loginPanel.addView(label(RuntimeBench.accountSelected()?"Open your verified account connection. Owning Staff and Reg proofs stay on the connector.":"Separate staff and Reg MFA test proofs. Scans are authoritative only after provider confirmation. No production device enrollment.",16));
        for(View v:new View[]{staffProof,regProof,connect})loginPanel.addView(v);if(RuntimeBench.accountSelected()){staffProof.setVisibility(View.GONE);regProof.setVisibility(View.GONE);}content.addView(loginPanel);
        content.addView(dashboard);
        workspaceNav=panel();TextView navTitle=label("Staff workspaces",20);if(android.os.Build.VERSION.SDK_INT>=28)navTitle.setAccessibilityHeading(true);workspaceNav.addView(navTitle);
        shiftsTab=button("Shifts");deskTab=button("Registration desk");admissionTab=button("Admission");offlineTab=button("Offline device");
        workspaceNav.addView(navRow(shiftsTab,deskTab));workspaceNav.addView(navRow(admissionTab,offlineTab));
        programTab=button("Program and rooms");vendorsTab=button("Vendor applications");workspaceNav.addView(navRow(programTab,vendorsTab));workboardTab=button("Workboard and notices");workspaceNav.addView(workboardTab);content.addView(workspaceNav);
        shiftsPanel=panel();heading(shiftsPanel,"Current scoped shifts");for(View v:new View[]{refreshShifts,shifts,shiftDetails,shiftApply})shiftsPanel.addView(v);content.addView(shiftsPanel);
        deskView=new StaffDeskView(this);content.addView(deskView.section);
        admissionPanel=panel();heading(admissionPanel,"Badge admission");for(View v:new View[]{cameraButton,credential,scan})admissionPanel.addView(v);content.addView(admissionPanel);
        offlinePanel=panel();heading(offlinePanel,"Offline device and pending scans");
        for(View v:new View[]{enroll,lease,pending,sync,revoke,discard,queueState})offlinePanel.addView(v);content.addView(offlinePanel);operationsView=new StaffOperationsView(this);content.addView(operationsView.program);content.addView(operationsView.vendors);workboardView=new StaffWorkboardView(this);content.addView(workboardView.section);content.addView(exit);
        shiftsTab.setOnClickListener(new View.OnClickListener(){public void onClick(View v){selectSection(SHIFTS);}});
        deskTab.setOnClickListener(new View.OnClickListener(){public void onClick(View v){selectSection(DESK);}});
        admissionTab.setOnClickListener(new View.OnClickListener(){public void onClick(View v){selectSection(ADMISSION);}});
        offlineTab.setOnClickListener(new View.OnClickListener(){public void onClick(View v){selectSection(OFFLINE);}});
        programTab.setOnClickListener(new View.OnClickListener(){public void onClick(View v){selectSection(PROGRAM);}});
        vendorsTab.setOnClickListener(new View.OnClickListener(){public void onClick(View v){selectSection(VENDORS);}});
        operationsView.refreshProgram.setOnClickListener(new View.OnClickListener(){public void onClick(View v){loadProgram();}});
        operationsView.refreshVendors.setOnClickListener(new View.OnClickListener(){public void onClick(View v){loadVendors();}});
        workboardTab.setOnClickListener(new View.OnClickListener(){public void onClick(View v){selectSection(WORKBOARD);}});
        workboardView.refresh.setOnClickListener(new View.OnClickListener(){public void onClick(View v){loadWorkboard();}});
        workboardView.start.setOnClickListener(new View.OnClickListener(){public void onClick(View v){reviewTask("in-progress");}});
        workboardView.complete.setOnClickListener(new View.OnClickListener(){public void onClick(View v){reviewTask("completed");}});
        workboardView.cancel.setOnClickListener(new View.OnClickListener(){public void onClick(View v){reviewTask("cancelled");}});
        workboardView.observe(new Runnable(){public void run(){controls();}});
        deskView.lookup.setOnClickListener(new View.OnClickListener(){public void onClick(View v){deskLookup();}});
        deskView.reissue.setOnClickListener(new View.OnClickListener(){public void onClick(View v){confirmReplacement();}});
        deskView.retry.setOnClickListener(new View.OnClickListener(){public void onClick(View v){submitReplacement();}});
        deskView.observeSelection(new Runnable(){public void run(){controls();}});
        connect.setOnClickListener(new View.OnClickListener(){public void onClick(View v){connect();}});
        refreshShifts.setOnClickListener(new View.OnClickListener(){public void onClick(View v){shifts();}});
        shiftApply.setOnClickListener(new View.OnClickListener(){public void onClick(View v){apply();}});
        cameraButton.setOnClickListener(new View.OnClickListener(){public void onClick(View v){toggleCamera();}});
        scan.setOnClickListener(new View.OnClickListener(){public void onClick(View v){online();}});
        enroll.setOnClickListener(new View.OnClickListener(){public void onClick(View v){enroll();}});
        lease.setOnClickListener(new View.OnClickListener(){public void onClick(View v){lease();}});
        pending.setOnClickListener(new View.OnClickListener(){public void onClick(View v){pending();}});
        sync.setOnClickListener(new View.OnClickListener(){public void onClick(View v){sync();}});
        revoke.setOnClickListener(new View.OnClickListener(){public void onClick(View v){confirmRevoke();}});
        discard.setOnClickListener(new View.OnClickListener(){public void onClick(View v){discard();}});
        exit.setOnClickListener(new View.OnClickListener(){public void onClick(View v){requestExit();}});
        shifts.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){renderShift();controls();}
            public void onNothingSelected(android.widget.AdapterView<?> p){renderShift();controls();}
        });
        LinearLayout page=panel(),header=panel();header.setPadding(dp(16),dp(12),dp(16),dp(8));header.addView(title);header.addView(status);
        page.addView(header);scroll.addView(content);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(page);controls();expiryWatch.postDelayed(expiryCheck,1000);
    }
    private final Runnable expiryCheck=new Runnable(){public void run(){
        if(!active)return;
        if(connected&&!busy&&desk!=null&&!desk.valid()){leave();finish();return;}
        if(!busy&&shiftProjection!=null&&android.os.SystemClock.elapsedRealtime()>=shiftUntil){clearShift();if(selectedSection==SHIFTS)status.setText("Shift selection expired. Refresh owning shifts.");controls();}
        expiryWatch.postDelayed(this,1000);
    }};
    private LinearLayout panel(){LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setSaveEnabled(false);return layout;}
    private LinearLayout navRow(Button a,Button b){LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.addView(a,new LinearLayout.LayoutParams(0,-2,1));row.addView(b,new LinearLayout.LayoutParams(0,-2,1));return row;}
    private void heading(LinearLayout panel,String text){TextView label=label(text,20);if(android.os.Build.VERSION.SDK_INT>=28)label.setAccessibilityHeading(true);panel.addView(label);}
    private boolean hint(String action){return desk!=null&&desk.hint(action);}
    private void selectSection(int section){
        if(!active||busy||!connected)return;stopCamera();
        if(selectedSection==DESK&&section!=DESK)deskView.clearResult();
        if(selectedSection!=section){operationsView.clear();workboardView.clear();clearShift();}
        selectedSection=section;controls();
    }
    private void navigation(boolean idle,boolean replacementPending){
        boolean shift=connected&&hint("staff.shift.read"),registration=connected&&(hint("reg.attendee.lookup")||replacementPending);
        boolean admission=connected&&hint("reg.badge.checkin");
        boolean offline=admission||connected&&cached;
        boolean program=connected&&hint("staff.program.manage"),vendors=connected&&hint("staff.vendor.manage");
        boolean workboard=connected&&hint("staff.shift.read");
        if(selectedSection==0&&connected)selectedSection=replacementPending?DESK:admission?ADMISSION:shift?SHIFTS:registration?DESK:offline?OFFLINE:program?PROGRAM:vendors?VENDORS:0;
        loginPanel.setVisibility(connected?View.GONE:View.VISIBLE);dashboard.setVisibility(connected?View.VISIBLE:View.GONE);
        workspaceNav.setVisibility(connected?View.VISIBLE:View.GONE);
        shiftsTab.setEnabled(idle&&shift);deskTab.setEnabled(idle&&registration);admissionTab.setEnabled(idle&&admission);offlineTab.setEnabled(idle&&offline);
        programTab.setEnabled(idle&&program);vendorsTab.setEnabled(idle&&vendors);programTab.setVisibility(program?View.VISIBLE:View.GONE);vendorsTab.setVisibility(vendors?View.VISIBLE:View.GONE);
        workboardTab.setVisibility(workboard?View.VISIBLE:View.GONE);workboardTab.setEnabled(idle&&workboard);workboardTab.setSelected(selectedSection==WORKBOARD);
        shiftsTab.setSelected(selectedSection==SHIFTS);deskTab.setSelected(selectedSection==DESK);admissionTab.setSelected(selectedSection==ADMISSION);offlineTab.setSelected(selectedSection==OFFLINE);
        shiftsPanel.setVisibility(shift&&selectedSection==SHIFTS?View.VISIBLE:View.GONE);
        deskView.section.setVisibility(registration&&selectedSection==DESK?View.VISIBLE:View.GONE);
        admissionPanel.setVisibility(admission&&selectedSection==ADMISSION?View.VISIBLE:View.GONE);
        offlinePanel.setVisibility(offline&&selectedSection==OFFLINE?View.VISIBLE:View.GONE);
        operationsView.program.setVisibility(program&&selectedSection==PROGRAM?View.VISIBLE:View.GONE);
        operationsView.vendors.setVisibility(vendors&&selectedSection==VENDORS?View.VISIBLE:View.GONE);
        programTab.setSelected(selectedSection==PROGRAM);vendorsTab.setSelected(selectedSection==VENDORS);
        operationsView.refreshProgram.setEnabled(idle&&program);operationsView.refreshVendors.setEnabled(idle&&vendors);
        workboardView.section.setVisibility(workboard&&selectedSection==WORKBOARD?View.VISIBLE:View.GONE);workboardView.controls(workboard,idle,hint("staff.shift.manage"));
    }
    private int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private TextView label(String text,int size){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setSaveEnabled(false);return v;}
    private Button button(String text){Button b=new Button(this);b.setText(text);b.setMinHeight(dp(48));b.setAllCaps(false);return b;}
    private EditText input(String hint,int type,int limit){
        EditText v=new EditText(this);v.setHint(hint);v.setContentDescription(hint);v.setInputType(type);v.setSingleLine(true);
        v.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});v.setSaveEnabled(false);v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        v.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);return v;
    }
    private void controls(){
        boolean idle=active&&!busy;boolean replacementPending=desk!=null&&desk.hasPending();connect.setEnabled(idle&&!connected);staffProof.setEnabled(idle&&!connected);regProof.setEnabled(idle&&!connected);
        refreshShifts.setEnabled(idle&&connected&&hint("staff.shift.read"));shifts.setEnabled(idle&&connected&&hint("staff.shift.read"));shiftApply.setEnabled(idle&&connected&&hint("staff.shift.read")&&selectedShift()!=null);
        cameraButton.setEnabled(idle&&connected&&!admission.pending()&&!replacementPending);
        credential.setEnabled(idle&&connected&&!admission.pending()&&!replacementPending&&camera==null);scan.setEnabled(idle&&connected&&hint("reg.badge.checkin")&&!replacementPending&&camera==null);scan.setText(admission.pending()?"Retry exact online scan":"Online check-in");enroll.setEnabled(idle&&connected&&device!=null);
        lease.setEnabled(idle&&connected&&device!=null&&!cached&&!replacementPending);pending.setEnabled(idle&&connected&&canScan&&!admission.pending()&&!replacementPending&&camera==null);
        sync.setEnabled(idle&&connected&&hasPending);revoke.setEnabled(idle&&connected&&device!=null);
        discard.setEnabled(idle&&connected&&cached&&!hasPending&&!replacementPending);
        if(deskView!=null){deskView.controls(connected,idle,desk,!admission.pending()&&!hasPending);navigation(idle,replacementPending);}
    }
    private interface Task<T>{T run()throws Exception;}
    private interface Done<T>{void apply(T value);}
    private <T> void work(final Task<T> task,final Done<T> done){
        work(task,done,"Denied, unavailable or uncertain. Pending operations are not confirmed. Retry the exact operation or reconnect.");
    }
    private <T> void work(final Task<T> task,final Done<T> done,final String failure){
        if(!active||busy)return;stopCamera();busy=true;controls();status.setText("Working with scoped test provider…");
        worker.execute(new Runnable(){public void run(){
            T value=null;boolean good=false;
            try{if(active){value=task.run();good=true;}}catch(Exception ignored){}
            final T result=value;final boolean ok=good;
            runOnUiThread(new Runnable(){public void run(){
                if(!active||isDestroyed())return;busy=false;
                if(connected&&desk!=null&&!desk.valid()){leave();finish();return;}
                if(ok)try{done.apply(result);}catch(RuntimeException invalid){status.setText("Unexpected response; reconnect.");}
                else status.setText(failure);
                controls();
            }});
        }});
    }
    private static final class Connected{
        final Map<String,Object> session;final QueueState queue;final boolean localReady;
        Connected(Map<String,Object> session,QueueState queue,boolean localReady){this.session=session;this.queue=queue;this.localReady=localReady;}
    }
    private void connect(){
        final String st=staffProof.getText().toString(),rt=regProof.getText().toString();staffProof.setText("");regProof.setText("");
        final boolean gateway=RuntimeBench.accountSelected();if(!gateway&&(st.isEmpty()||rt.isEmpty())){status.setText("Both native test proofs required.");return;}
        work(new Task<Connected>(){public Connected run()throws Exception{
            if(desk!=null)desk.close();if(client!=null)client.close();client=RuntimeBench.staff();clock=RuntimeBench.staffClock();
            if(client==null||clock==null)throw new IllegalStateException("Missing fixture");
            Map<String,Object> profile=gateway?client.connectGateway():client.connect(st,rt);
            BadgeDisplay badgeVerifier=null;
            try{if(RuntimeBench.badgeEnabled())badgeVerifier=RuntimeBench.badge();}catch(Exception unavailable){/* Lookup remains available; reissue needs verifier. */}
            boolean localReady=false;
            try{if(!RuntimeBench.staffOfflineEnabled())throw new IllegalStateException("Offline lane not enrolled.");device=new StaffDeviceStore(StaffActivity.this,client,RuntimeBench.staffDevice());queue=device.queue.exists()?StaffQueue.reopen(device.queue,client,device.device,clock):null;localReady=true;}
            catch(Exception unavailable){device=null;queue=null;}
            try{desk=new StaffDesk(client,profile,badgeVerifier,new java.util.function.BooleanSupplier(){public boolean getAsBoolean(){return active;}},clock,device==null?null:device.desk);}
            catch(Exception invalid){client.close();throw invalid;}
            return new Connected(profile,state(),localReady);
        }},new Done<Connected>(){public void apply(Connected result){
            connected=true;dashboard.setText("Verified staff MFA: "+result.session.get("role")+"\nEvent: "+result.session.get("event_label")+"\nReg proof checked separately on each admission operation.");
            render(result.queue);status.setText(result.localReady?"Staff session verified.":"Staff verified; encrypted local device storage unavailable. Online only.");
        }});
    }
    private void loadWorkboard(){
        if(!connected||!hint("staff.shift.read")||busy)return;
        workboardView.clear();
        work(new Task<Workboard.View>(){public Workboard.View run()throws Exception{return client.workboard();}},
            new Done<Workboard.View>(){public void apply(Workboard.View value){workboardView.show(value,new Runnable(){public void run(){controls();}});status.setText("Current scoped workboard loaded.");}});
    }
    private void reviewTask(final String target){
        if(!active||!connected||busy||selectedSection!=WORKBOARD||!hint("staff.shift.read"))return;
        final Workboard.Task selected=workboardView.selected();final boolean manager=hint("staff.shift.manage");
        final long reviewedUntil=workboardView.reviewedUntil();
        if(selected==null||!selected.permits(target,manager)||android.os.SystemClock.elapsedRealtime()>=reviewedUntil)return;
        new AlertDialog.Builder(this).setTitle("Review synthetic task transition")
            .setMessage(selected.title+"\n"+selected.state+" → "+target+"\nObserved revision "+selected.revision+"\nTask "+selected.id+"\nThe owning Staff provider rechecks assignment, permission and revision.")
            .setNegativeButton("Cancel",null).setPositiveButton("Confirm exact transition",new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int which){
                Workboard.Task current=workboardView.selected();
                if(!active||busy||selectedSection!=WORKBOARD||current!=selected||android.os.SystemClock.elapsedRealtime()>=reviewedUntil||!selected.permits(target,hint("staff.shift.manage"))){status.setText("Selection expired or changed. Refresh workboard.");return;}
                workboardView.clear();
                work(new Task<String>(){public String run()throws Exception{
                    return client.advanceTask(selected,target,manager,()->active&&android.os.SystemClock.elapsedRealtime()<reviewedUntil);
                }},new Done<String>(){public void apply(String state){status.setText("Owning Staff confirmed "+state+". Refresh for current workboard.");}},"Task outcome denied, unavailable or uncertain. Refresh the owning workboard before any further transition.");
            }}).show();
    }
    private void loadProgram(){
        if(!connected||!hint("staff.program.manage")||busy)return;
        operationsView.clearProgram();
        work(new Task<StaffOperations.Program>(){public StaffOperations.Program run()throws Exception{return client.program();}},
            new Done<StaffOperations.Program>(){public void apply(StaffOperations.Program value){operationsView.show(value);status.setText("Current scoped Staff program loaded; read-only.");}});
    }
    private void loadVendors(){
        if(!connected||!hint("staff.vendor.manage")||busy)return;
        operationsView.clearVendors();
        work(new Task<StaffOperations.Vendors>(){public StaffOperations.Vendors run()throws Exception{return client.vendors();}},
            new Done<StaffOperations.Vendors>(){public void apply(StaffOperations.Vendors value){operationsView.show(value);status.setText("Current scoped Staff vendor applications loaded; read-only.");}});
    }
    private void deskLookup(){
        if(desk==null||!desk.canLookup())return;
        final String reference=deskView.reference.getText().toString().trim();
        if(!reference.matches("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}")){status.setText("Enter the exact attendee registration UUID.");return;}
        deskView.clearResult();
        work(new Task<StaffDesk.Lookup>(){public StaffDesk.Lookup run()throws Exception{return desk.lookup(reference);}},new Done<StaffDesk.Lookup>(){public void apply(StaffDesk.Lookup row){deskView.show(row);status.setText("Scoped Reg registration loaded. Select a badge to review replacement.");}});
    }
    private void confirmReplacement(){
        if(desk==null||!desk.canReissue()||admission.pending()||hasPending||busy)return;
        final StaffDesk.Badge badge=deskView.selected();if(badge==null)return;
        new AlertDialog.Builder(this).setTitle("Replace this synthetic badge?")
            .setMessage("Badge "+badge.id+" • revision "+badge.revision+"\nReg will revoke the currently active credential for the selected badge and issue a replacement. The revision shown is the last observed value. Existing admission status is unchanged. Any cached offline scan lease will be disabled. This is a synthetic test operation only.")
            .setNegativeButton("Cancel",null).setPositiveButton("Confirm replacement",new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface dialog,int which){
                if(!active||busy||hasPending||admission.pending())return;
                try{desk.prepare(badge);deskView.clearQr();submitReplacement();}
                catch(Exception unavailable){status.setText("Verified badge selection unavailable. Refresh lookup.");controls();}
            }}).show();
    }
    private static final class Replacement{
        final BadgeDisplay.Verified badge;final QueueState state;final long duration;
        Replacement(BadgeDisplay.Verified badge,QueueState state,long duration){this.badge=badge;this.state=state;this.duration=duration;}
    }
    private void submitReplacement(){
        if(desk==null||!desk.canRetry()||busy||admission.pending()||hasPending)return;
        // Invalidate the local scan lease before the reissue may reach Reg.
        if(queue!=null){queue.disableScans();canScan=false;}
        deskView.clearQr();
        work(new Task<Replacement>(){public Replacement run()throws Exception{BadgeDisplay.Verified next=desk.submit();return new Replacement(next,state(),desk.displayMillis());}},
            new Done<Replacement>(){public void apply(Replacement next){render(next.state);deskView.render(next.badge,next.duration);status.setText("Reg confirmed a replacement. Refresh the registration before another replacement; no admission was recorded.");}});
    }
    private void requestExit(){
        if(desk!=null&&desk.hasPending()){
            new AlertDialog.Builder(this).setTitle("Unresolved badge replacement")
                .setMessage("The result is not confirmed. The encrypted journal retains sent replacement references for the same actor, event and device. Reconnect with fresh proofs to retry the exact operation. Leave and clear the protected display?")
                .setNegativeButton("Stay",null).setPositiveButton("Leave test workspace",new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int x){leave();finish();}}).show();
        }else if(admission.pending()){
            new AlertDialog.Builder(this).setTitle("Unresolved admission")
                .setMessage("No new admission is confirmed. Retry the exact online scan while this session is active. Leaving clears the memory-only attempt; reconcile with Registration before attempting another scan.")
                .setNegativeButton("Stay",null).setPositiveButton("Leave test workspace",new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int x){leave();finish();}}).show();
        }else{leave();finish();}
    }
    private StaffShifts.Shift selectedShift(){
        if(shiftProjection==null||shiftProjection.limited||android.os.SystemClock.elapsedRealtime()>=shiftUntil)return null;
        Object value=shifts.getSelectedItem();return value instanceof StaffShifts.Shift&&shiftProjection.matches((StaffShifts.Shift)value)?(StaffShifts.Shift)value:null;
    }
    private void renderShift(){
        if(shiftDetails==null)return;
        Object value=shifts.getSelectedItem();
        if(shiftProjection==null){shiftDetails.setText("");return;}
        if(shiftProjection.limited){shiftDetails.setText("Limited owning shift list. Request disabled.");return;}
        shiftDetails.setText(value instanceof StaffShifts.Shift?((StaffShifts.Shift)value).detail():"No current scoped shift.");
    }
    private void clearShift(){
        shiftProjection=null;shiftUntil=0;
        if(shifts!=null)shifts.setAdapter(null);
        if(shiftDetails!=null)shiftDetails.setText("");
    }
    private void shifts(){
        if(!connected||!hint("staff.shift.read")||busy)return;
        clearShift();
        work(new Task<StaffShifts.View>(){public StaffShifts.View run()throws Exception{return client.shiftView();}},
            new Done<StaffShifts.View>(){public void apply(StaffShifts.View value){
                shiftProjection=value;shiftUntil=android.os.SystemClock.elapsedRealtime()+30000;
                ArrayAdapter<StaffShifts.Shift> adapter=new ArrayAdapter<>(StaffActivity.this,android.R.layout.simple_spinner_item,value.shifts);
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);shifts.setAdapter(adapter);renderShift();
                status.setText(value.directoryStatus());
            }});
    }
    private void apply(){
        final StaffShifts.Shift selected=selectedShift();
        if(!active||busy||!connected||selectedSection!=SHIFTS||selected==null||!hint("staff.shift.read"))return;
        final long reviewedUntil=shiftUntil;
        new AlertDialog.Builder(this).setTitle("Review exact shift request")
            .setMessage(selected.detail()+"\nThe owning provider verifies scope and request state. A request is not an assignment.")
            .setNegativeButton("Cancel",null).setPositiveButton("Confirm exact shift request",new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int x){
                if(!active||busy||selectedSection!=SHIFTS||selectedShift()!=selected||android.os.SystemClock.elapsedRealtime()>=reviewedUntil){status.setText("Shift selection expired or changed. Refresh current shifts.");return;}
                clearShift();
                work(new Task<StaffShifts.Request>(){public StaffShifts.Request run()throws Exception{
                    if(!active||android.os.SystemClock.elapsedRealtime()>=reviewedUntil)throw new java.io.IOException("Shift review expired");
                    return client.requestShift(selected,true,new java.util.function.BooleanSupplier(){public boolean getAsBoolean(){return active&&android.os.SystemClock.elapsedRealtime()<reviewedUntil;}});
                }},new Done<StaffShifts.Request>(){public void apply(StaffShifts.Request result){shiftDetails.setText(result.detail());status.setText("Owning shift request: "+result.state+". Refresh shifts before another request.");}},
                "Shift request denied, unavailable or uncertain. Refresh owning shifts; no automatic retry.");
            }}).show();
    }
    private void toggleCamera(){
        if(camera!=null){stopCamera();controls();return;}
        if(!active||busy||!connected||admission.pending()||(desk!=null&&desk.hasPending()))return;
        if(checkSelfPermission(android.Manifest.permission.CAMERA)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            status.setText("Enable camera from the public staff-camera button before sign-in; manual scanner remains available.");return;
        }
        credential.setText("");cameraView=new android.view.TextureView(this);cameraView.setContentDescription("Live test camera preview; no image is saved");
        int position=admissionPanel.indexOfChild(cameraButton);admissionPanel.addView(cameraView,position+1,new LinearLayout.LayoutParams(-1,dp(300)));
        camera=new StaffCamera(this,cameraView,new StaffCamera.Result(){
            public void decoded(String token){if(!active||!connected||busy||admission.pending())return;stopCamera();credential.setText(token);status.setText("QR text captured, not admitted. Choose online check-in or queue explicitly.");controls();}
            public void unavailable(){stopCamera();if(active){status.setText("Camera unavailable. Manual scanner still available.");controls();}}
        });
        cameraButton.setText("Close test camera");status.setText("Aim at a signed LFC QR badge. No admission until you choose an action.");controls();
    }
    private void stopCamera(){
        if(camera!=null){camera.close();camera=null;}if(cameraView!=null){admissionPanel.removeView(cameraView);cameraView=null;}
        if(cameraButton!=null)cameraButton.setText("Open test camera");
    }
    private void online(){
        if(!active||busy||!connected||!hint("reg.badge.checkin")||camera!=null||(desk!=null&&desk.hasPending()))return;
        final StaffAdmission.Attempt attempt;
        try{attempt=admission.prepare(credential.getText().toString());}
        catch(IllegalArgumentException invalid){status.setText("Enter a signed test badge from scanner.");return;}
        credential.setText("");
        final String held="No new admission confirmed. Retry the exact online scan.\n"+attempt.references();
        work(new Task<Map<String,Object>>(){public Map<String,Object> run()throws Exception{return attempt.send(client);}},
            new Done<Map<String,Object>>(){public void apply(Map<String,Object> result){
                try{
                    StaffAdmission.Receipt receipt=admission.accept(attempt,result);
                    status.setText(receipt.describe()+"\n"+attempt.references());
                }catch(java.io.IOException invalid){status.setText(held);}
            }},held);
    }
    private static final class QueueState{
        final boolean exists,scan,pending;final int count,confirmed;
        QueueState(boolean exists,boolean scan,int count,int confirmed){this.exists=exists;this.scan=scan;this.pending=count>0;this.count=count;this.confirmed=confirmed;}
    }
    private QueueState state()throws Exception{return queue==null?new QueueState(false,false,0,0):new QueueState(true,queue.scanEnabled(),queue.pending(),queue.confirmed());}
    private void render(QueueState q){
        cached=q.exists;canScan=q.scan;hasPending=q.pending;
        queueState.setText(q.exists?"Encrypted local queue: "+q.count+" pending, "+q.confirmed+" Reg-confirmed. "+(q.scan?"Lease active for this screen.":"Offline scan disabled; reconcile after fresh proof."):"No enrolled local queue.");
    }
    private void enroll(){
        work(new Task<Map<String,Object>>(){public Map<String,Object> run()throws Exception{return client.enroll(device.device);}},
            new Done<Map<String,Object>>(){public void apply(Map<String,Object> row){status.setText("Test enrollment: "+row.get("state"));}});
    }
    private void lease(){
        work(new Task<QueueState>(){public QueueState run()throws Exception{
            queue=StaffQueue.create(device.queue,client,device.device,clock,client.lease(device.device,300));return state();
        }},new Done<QueueState>(){public void apply(QueueState q){render(q);status.setText("Verified scoped test lease. Scans stay pending until Reg acknowledges.");}});
    }
    private void pending(){
        final String value=credential.getText().toString();credential.setText("");
        work(new Task<QueueState>(){public QueueState run()throws Exception{if(queue==null)throw new IllegalStateException("No lease");queue.scan(value);return state();}},
            new Done<QueueState>(){public void apply(QueueState q){render(q);status.setText("Queue recorded or existing record found. Do not confirm new admission offline.");}});
    }
    private void sync(){
        work(new Task<QueueState>(){public QueueState run()throws Exception{if(queue==null)throw new IllegalStateException("No queue");queue.reconcile(client);return state();}},
            new Done<QueueState>(){public void apply(QueueState q){render(q);status.setText("Reconciled up to 16 exact acknowledgements; remaining items stay pending.");}});
    }
    private void confirmRevoke(){
        new AlertDialog.Builder(this).setTitle("Revoke synthetic device?")
            .setMessage("Pending records remain encrypted for reconciliation. Offline scanning will be disabled.")
            .setNegativeButton("Cancel",null).setPositiveButton("Revoke test device",new android.content.DialogInterface.OnClickListener(){
                public void onClick(android.content.DialogInterface d,int option){if(!active)return;
                    work(new Task<QueueState>(){public QueueState run()throws Exception{
                        if(queue!=null)queue.disableScans();
                        if(!"revoked".equals(client.revoke(device.device).get("state")))throw new IllegalStateException("Revocation unavailable");
                        return state();
                    }},new Done<QueueState>(){public void apply(QueueState q){render(q);status.setText("Synthetic device revoked by owning provider.");}});
                }}).show();
    }
    private void discard(){
        work(new Task<QueueState>(){public QueueState run()throws Exception{if(queue!=null){queue.discardSettled();queue=null;}return state();}},
            new Done<QueueState>(){public void apply(QueueState q){render(q);status.setText("Settled local cache removed. No Reg records changed.");}});
    }
    private void leave(){
        if(closing)return;closing=true;active=false;expiryWatch.removeCallbacks(expiryCheck);stopCamera();
        if(deskView!=null)deskView.clear();
        if(operationsView!=null)operationsView.clear();
        if(workboardView!=null)workboardView.clear();
        clearShift();
        if(content!=null)content.removeAllViews();
        if(staffProof!=null)staffProof.setText("");if(regProof!=null)regProof.setText("");if(credential!=null)credential.setText("");
        if(dashboard!=null)dashboard.setText("");if(queueState!=null)queueState.setText("");admission.clear();
        worker.execute(new Runnable(){public void run(){if(queue!=null){queue.disableScans();queue=null;}if(desk!=null){desk.close();desk=null;}if(client!=null){client.close();client=null;}}});worker.shutdown();
    }
    @Override protected void onPause(){leave();if(!isFinishing())finish();super.onPause();}
    @Override protected void onDestroy(){leave();super.onDestroy();}
}
