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
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.LongSupplier;
import lfc.android.api.StaffClient;
import lfc.android.api.StaffQueue;

/** Non-exported separate staff synthetic mode. Scope and acknowledgement belong to providers. */
public final class StaffActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean active;
    private boolean busy,connected,closing;
    private StaffClient client;
    private StaffDeviceStore device;
    private StaffQueue queue;
    private LongSupplier clock;
    private LinearLayout content;
    private EditText staffProof,regProof,credential;
    private Button cameraButton;
    private android.view.TextureView cameraView;
    private StaffCamera camera;
    private TextView status,dashboard,queueState;
    private Spinner shifts;
    private Button connect,refreshShifts,shiftApply,scan,enroll,lease,pending,sync,revoke,discard,exit;
    private String scanValue,scanId,operationId;
    private boolean onlineUnknown,cached,canScan,hasPending;

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);
        if(!RuntimeBench.staffEnabled()){finish();return;}
        active=true;
        ScrollView scroll=new ScrollView(this);content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16),dp(16),dp(16),dp(16));content.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        TextView title=label("Staff operations — TEST ONLY",22);if(android.os.Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        content.addView(title);content.addView(label("Separate staff and Reg MFA test proofs. Scans are authoritative only after provider confirmation. No production device enrollment.",16));
        staffProof=input("Synthetic Staff proof",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,4096);
        regProof=input("Synthetic Reg staff proof",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,4096);
        connect=button("Verify staff session");dashboard=label("",16);refreshShifts=button("Load scoped shifts");shifts=new Spinner(this);
        shifts.setSaveEnabled(false);shifts.setContentDescription("Available assigned-scope shifts");shiftApply=button("Request selected shift");
        credential=input("Signed badge from camera, test scanner or manual input",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,2048);
        cameraButton=button("Open test camera");
        scan=button("Online check-in");enroll=button("Enroll test device");lease=button("Get new five-minute offline lease");pending=button("Queue offline scan — pending only");
        sync=button("Reconcile pending scans");revoke=button("Revoke this test device");discard=button("Remove settled local queue");queueState=label("",16);
        status=label("Enter synthetic proofs.",16);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);exit=button("Sign out and return to public information");
        for(View v:new View[]{staffProof,regProof,connect,dashboard,refreshShifts,shifts,shiftApply,cameraButton,credential,scan,enroll,lease,pending,sync,revoke,discard,queueState,status,exit})content.addView(v);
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
        exit.setOnClickListener(new View.OnClickListener(){public void onClick(View v){leave();finish();}});
        shifts.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){controls();}
            public void onNothingSelected(android.widget.AdapterView<?> p){controls();}
        });
        scroll.addView(content);setContentView(scroll);controls();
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
        boolean idle=active&&!busy;connect.setEnabled(idle&&!connected);staffProof.setEnabled(idle&&!connected);regProof.setEnabled(idle&&!connected);
        refreshShifts.setEnabled(idle&&connected);shifts.setEnabled(idle&&connected);shiftApply.setEnabled(idle&&connected&&shifts.getSelectedItem()!=null);
        cameraButton.setEnabled(idle&&connected&&!onlineUnknown);
        credential.setEnabled(idle&&connected&&!onlineUnknown&&camera==null);scan.setEnabled(idle&&connected&&camera==null);enroll.setEnabled(idle&&connected&&device!=null);
        lease.setEnabled(idle&&connected&&device!=null&&!cached);pending.setEnabled(idle&&connected&&canScan&&!onlineUnknown&&camera==null);
        sync.setEnabled(idle&&connected&&hasPending);revoke.setEnabled(idle&&connected&&device!=null);
        discard.setEnabled(idle&&connected&&cached&&!hasPending);
    }
    private interface Task<T>{T run()throws Exception;}
    private interface Done<T>{void apply(T value);}
    private <T> void work(final Task<T> task,final Done<T> done){
        if(!active||busy)return;stopCamera();busy=true;controls();status.setText("Working with scoped test provider…");
        worker.execute(new Runnable(){public void run(){
            T value=null;boolean good=false;
            try{if(active){value=task.run();good=true;}}catch(Exception ignored){}
            final T result=value;final boolean ok=good;
            runOnUiThread(new Runnable(){public void run(){
                if(!active||isDestroyed())return;busy=false;
                if(ok)try{done.apply(result);}catch(RuntimeException invalid){status.setText("Unexpected response; reconnect.");}
                else status.setText("Denied, unavailable or uncertain. Pending operations are not confirmed. Retry the exact operation or reconnect.");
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
        if(st.isEmpty()||rt.isEmpty()){status.setText("Both native test proofs required.");return;}
        work(new Task<Connected>(){public Connected run()throws Exception{
            if(client!=null)client.close();client=RuntimeBench.staff();clock=RuntimeBench.staffClock();
            if(client==null||clock==null)throw new IllegalStateException("Missing fixture");
            Map<String,Object> profile=client.connect(st,rt);
            try{device=new StaffDeviceStore(StaffActivity.this,client,RuntimeBench.staffDevice());queue=device.queue.exists()?StaffQueue.reopen(device.queue,client,device.device,clock):null;
                return new Connected(profile,state(),true);
            }catch(Exception unavailable){device=null;queue=null;return new Connected(profile,state(),false);}
        }},new Done<Connected>(){public void apply(Connected result){
            connected=true;dashboard.setText("Verified staff MFA: "+result.session.get("role")+"\nEvent: "+result.session.get("event_label")+"\nReg proof checked separately on each admission operation.");
            render(result.queue);status.setText(result.localReady?"Staff session verified.":"Staff verified; encrypted local device storage unavailable. Online only.");
        }});
    }
    private static final class Shift{
        final String id,name,starts,ends;
        Shift(Map<?,?> row){id=(String)row.get("id");name=(String)row.get("name");starts=(String)row.get("starts_at");ends=(String)row.get("ends_at");}
        @Override public String toString(){return name+" • "+starts+" – "+ends;}
    }
    private void shifts(){
        work(new Task<List<Shift>>(){public List<Shift> run()throws Exception{
            Object rows=client.shifts().get("items");if(!(rows instanceof List)||((List<?>)rows).size()>500)throw new IllegalStateException("Invalid shift list");
            List<Shift> out=new ArrayList<>();for(Object row:(List<?>)rows)if(row instanceof Map)out.add(new Shift((Map<?,?>)row));return out;
        }},new Done<List<Shift>>(){public void apply(List<Shift> rows){
            ArrayAdapter<Shift> a=new ArrayAdapter<>(StaffActivity.this,android.R.layout.simple_spinner_item,rows);a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);shifts.setAdapter(a);
            status.setText(rows.isEmpty()?"No eligible shifts.":"Scoped shifts loaded.");
        }});
    }
    private void apply(){
        Object chosen=shifts.getSelectedItem();if(!(chosen instanceof Shift))return;final String id=((Shift)chosen).id;
        work(new Task<Map<String,Object>>(){public Map<String,Object> run()throws Exception{return client.applyShift(id);}},
            new Done<Map<String,Object>>(){public void apply(Map<String,Object> row){status.setText("Shift request: "+row.get("state")+" (Staff authority).");}});
    }
    private void toggleCamera(){
        if(camera!=null){stopCamera();controls();return;}
        if(!active||busy||!connected||onlineUnknown)return;
        if(checkSelfPermission(android.Manifest.permission.CAMERA)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            status.setText("Enable camera from the public staff-camera button before sign-in; manual scanner remains available.");return;
        }
        credential.setText("");cameraView=new android.view.TextureView(this);cameraView.setContentDescription("Live test camera preview; no image is saved");
        int position=content.indexOfChild(cameraButton);content.addView(cameraView,position+1,new LinearLayout.LayoutParams(-1,dp(300)));
        camera=new StaffCamera(this,cameraView,new StaffCamera.Result(){
            public void decoded(String token){if(!active||!connected||busy||onlineUnknown)return;stopCamera();credential.setText(token);status.setText("QR text captured, not admitted. Choose online check-in or queue explicitly.");controls();}
            public void unavailable(){stopCamera();if(active){status.setText("Camera unavailable. Manual scanner still available.");controls();}}
        });
        cameraButton.setText("Close test camera");status.setText("Aim at a signed LFC QR badge. No admission until you choose an action.");controls();
    }
    private void stopCamera(){
        if(camera!=null){camera.close();camera=null;}if(cameraView!=null){content.removeView(cameraView);cameraView=null;}
        if(cameraButton!=null)cameraButton.setText("Open test camera");
    }
    private void online(){
        if(!onlineUnknown){
            String value=credential.getText().toString();if(value.isEmpty()||!value.matches("[A-Za-z0-9_.-]{1,2048}")){status.setText("Enter a signed test badge from scanner.");return;}
            scanValue=value;scanId=UUID.randomUUID().toString();operationId=UUID.randomUUID().toString();onlineUnknown=true;
        }
        work(new Task<Map<String,Object>>(){public Map<String,Object> run()throws Exception{return client.checkIn(scanId,operationId,scanValue);}},
            new Done<Map<String,Object>>(){public void apply(Map<String,Object> result){
                Object delivery=result.get("delivery"),raw=result.get("result");
                if("responded".equals(delivery)&&raw instanceof Map){
                    status.setText("Reg check-in result: "+((Map<?,?>)raw).get("status"));
                    onlineUnknown=false;scanValue=null;scanId=null;operationId=null;credential.setText("");
                }else status.setText("Delivery "+delivery+". Do not confirm admission. Retry exact online scan.");
            }});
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
        if(closing)return;closing=true;active=false;stopCamera();
        if(content!=null)content.removeAllViews();
        if(staffProof!=null)staffProof.setText("");if(regProof!=null)regProof.setText("");if(credential!=null)credential.setText("");
        if(dashboard!=null)dashboard.setText("");if(queueState!=null)queueState.setText("");scanValue=null;scanId=null;operationId=null;
        worker.execute(new Runnable(){public void run(){if(queue!=null){queue.disableScans();queue=null;}if(client!=null){client.close();client=null;}}});worker.shutdown();
    }
    @Override protected void onPause(){leave();if(!isFinishing())finish();super.onPause();}
    @Override protected void onDestroy(){leave();super.onDestroy();}
}
