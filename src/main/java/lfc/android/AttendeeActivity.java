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
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import lfc.android.api.AttendeeClient;
import lfc.android.api.AttendeeFlow;

/** Separate, non-exported, memory-only attendee fixture screen. All network calls use one worker. */
public final class AttendeeActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean active;
    private boolean busy,connected,registered,selectionLocked,closing,terminal;
    private AttendeeFlow flow;
    private LinearLayout content;
    private EditText proof,name,quantity,discount;
    private Spinner tiers;
    private TextView status,account,reviewText,history;
    private Button connect,create,catalog,prepare,pay,refresh,exit;
    private AttendeeFlow.Review review;
    private String pendingTier,pendingDiscount; private int pendingQuantity;
    private AlertDialog confirmation;

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);
        if(!FixtureAttendeeConfig.enabled()){finish();return;}
        active=true;
        ScrollView scroll=new ScrollView(this);
        content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16),dp(16),dp(16),dp(16));content.setSaveEnabled(false);
        content.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        TextView title=label("Attendee registration — TEST ONLY",22);if(android.os.Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        content.addView(title);content.addView(label("Synthetic test proof and test payment only. No card details or real money. Leaving this screen signs out.",16));
        proof=input("Synthetic attendee proof",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,4096);
        connect=button("Connect verified test account");account=label("",16);
        name=input("Synthetic display name",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS,100);
        create=button("Create test attendee profile");catalog=button("Load current ticket catalog");
        tiers=new Spinner(this);tiers.setSaveEnabled(false);tiers.setContentDescription("Available ticket tiers");
        quantity=input("Ticket quantity (1–10)",InputType.TYPE_CLASS_NUMBER,2);quantity.setText("1");
        discount=input("Optional test discount",InputType.TYPE_CLASS_TEXT,32);
        prepare=button("Prepare order for review");reviewText=label("",16);pay=button("Confirm synthetic payment");
        refresh=button("Refresh own order history");history=label("",15);status=label("Enter a fresh fixture proof.",16);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        exit=button("Sign out and return to public information");
        for(View view:new View[]{proof,connect,account,name,create,catalog,tiers,quantity,discount,prepare,reviewText,pay,refresh,history,status,exit})content.addView(view);
        connect.setOnClickListener(new View.OnClickListener(){public void onClick(View v){connect();}});
        create.setOnClickListener(new View.OnClickListener(){public void onClick(View v){register();}});
        catalog.setOnClickListener(new View.OnClickListener(){public void onClick(View v){catalog();}});
        prepare.setOnClickListener(new View.OnClickListener(){public void onClick(View v){prepare();}});
        pay.setOnClickListener(new View.OnClickListener(){public void onClick(View v){promptPayment();}});
        refresh.setOnClickListener(new View.OnClickListener(){public void onClick(View v){history();}});
        exit.setOnClickListener(new View.OnClickListener(){public void onClick(View v){leave();finish();}});
        scroll.addView(content);setContentView(scroll);controls();
    }
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private TextView label(String text,int size){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setSaveEnabled(false);return v;}
    private Button button(String text){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setMinHeight(dp(48));return b;}
    private EditText input(String hint,int type,int limit){
        EditText v=new EditText(this);v.setContentDescription(hint);
        v.setHint(hint);v.setInputType(type);v.setSingleLine(true);v.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        v.setSaveEnabled(false);v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);v.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);return v;
    }
    private void controls(){
        boolean idle=active&&!busy;
        connect.setEnabled(idle&&!connected);proof.setEnabled(idle&&!connected);
        name.setEnabled(idle&&connected&&!registered);create.setEnabled(idle&&connected&&!registered);
        catalog.setEnabled(idle&&registered&&!selectionLocked);tiers.setEnabled(idle&&registered&&!selectionLocked);
        quantity.setEnabled(idle&&registered&&!selectionLocked);discount.setEnabled(idle&&registered&&!selectionLocked);
        prepare.setEnabled(idle&&registered&&!terminal&&review==null&&(selectionLocked||tiers.getSelectedItem()!=null));
        pay.setEnabled(idle&&review!=null&&review.paymentRequired());refresh.setEnabled(idle&&connected);
    }
    private interface Task<T>{T run()throws Exception;}
    private interface Done<T>{void accept(T result);}
    private <T> void run(final Task<T> task,final Done<T> done){
        if(busy||!active)return;
        busy=true;status.setText("Connecting to the verified test provider…");controls();
        worker.execute(new Runnable(){public void run(){
            T value=null;boolean success=false;
            try{if(active){value=task.run();success=true;}}catch(Exception ignored){}
            final boolean ok=success;final T result=value;
            runOnUiThread(new Runnable(){public void run(){
                if(!active||isDestroyed())return;
                busy=false;
                if(ok){try{done.accept(result);status.setText("Verified test provider response.");}
                    catch(RuntimeException invalid){status.setText("Unexpected result; sign out and reconnect.");}}
                else status.setText("Request unavailable or denied. Retry the same operation, or sign out. Check order history before starting a new order.");
                controls();
            }});
        }});
    }
    private void renderAccount(AttendeeFlow.Account a){
        connected=true;registered=a.registered;account.setText(a.registered?"Signed in as: "+a.name:"Verified test account; create an attendee profile.");if(registered)name.setText("");
    }
    private void connect(){
        final String secret=proof.getText().toString();proof.setText("");
        if(secret.isEmpty()){status.setText("Enter the synthetic test proof.");return;}
        run(new Task<AttendeeFlow.Account>(){public AttendeeFlow.Account run()throws Exception{
            if(flow!=null)flow.close();
            AttendeeClient client=FixtureAttendeeConfig.open();if(client==null)throw new IllegalStateException("No fixture");
            flow=new AttendeeFlow(client,new BooleanSupplier(){public boolean getAsBoolean(){return active;}});
            return flow.connect(secret);
        }},new Done<AttendeeFlow.Account>(){public void accept(AttendeeFlow.Account a){renderAccount(a);}});
    }
    private void register(){
        final String value=name.getText().toString();
        run(new Task<AttendeeFlow.Account>(){public AttendeeFlow.Account run()throws Exception{return flow.register(value);}},
            new Done<AttendeeFlow.Account>(){public void accept(AttendeeFlow.Account a){renderAccount(a);}});
    }
    private void catalog(){
        run(new Task<List<AttendeeFlow.Tier>>(){public List<AttendeeFlow.Tier> run()throws Exception{return flow.catalog();}},
            new Done<List<AttendeeFlow.Tier>>(){public void accept(List<AttendeeFlow.Tier> list){
                ArrayAdapter<AttendeeFlow.Tier> adapter=new ArrayAdapter<>(AttendeeActivity.this,android.R.layout.simple_spinner_item,list);
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);tiers.setAdapter(adapter);
                if(list.isEmpty())reviewText.setText("No tiers are currently published.");
            }});
    }
    private void prepare(){
        if(!selectionLocked){
            Object item=tiers.getSelectedItem();if(!(item instanceof AttendeeFlow.Tier))return;
            int qty;
            try{qty=Integer.parseInt(quantity.getText().toString());}catch(NumberFormatException invalid){status.setText("Enter quantity 1–10.");return;}
            if(qty<1||qty>10){status.setText("Enter quantity 1–10.");return;}
            pendingTier=((AttendeeFlow.Tier)item).id;pendingQuantity=qty;
            String code=discount.getText().toString();pendingDiscount=code.isEmpty()?null:code;selectionLocked=true;
        }
        run(new Task<AttendeeFlow.Review>(){public AttendeeFlow.Review run()throws Exception{return flow.prepare(pendingTier,pendingQuantity,pendingDiscount);}},
            new Done<AttendeeFlow.Review>(){public void accept(AttendeeFlow.Review result){
                review=result;if(!result.paymentRequired())terminal=true;reviewText.setText("Order "+result.order+"\nProvider total: "+AttendeeFlow.money(result.total)+"\nState: "+result.state+
                    (result.paymentRequired()?"\nReview amount then confirm synthetic payment.":"\nNo payment is required."));
            }});
    }
    private void promptPayment(){
        if(!active||busy||review==null||!review.paymentRequired())return;
        final AttendeeFlow.Review shown=review;
        confirmation=new AlertDialog.Builder(this).setTitle("Confirm TEST payment")
            .setMessage("Simulate "+AttendeeFlow.money(shown.total)+" for order "+shown.order+"? No funds or card data.")
            .setNegativeButton("Cancel",null).setPositiveButton("Confirm synthetic payment",new android.content.DialogInterface.OnClickListener(){
                public void onClick(android.content.DialogInterface d,int which){
                    if(!active||review!=shown)return;
                    run(new Task<String>(){public String run()throws Exception{return flow.confirmPayment(shown.order,true);}},
                        new Done<String>(){public void accept(String result){
                            reviewText.setText("Order "+shown.order+"\nSynthetic settlement: "+result+"\nRefresh history to verify authoritative status.");
                            if(!"pending".equals(result)){review=null;terminal=true;}
                        }});
                }}).create();
        confirmation.show();
    }
    private void history(){
        run(new Task<List<Map<?,?>>>(){public List<Map<?,?>> run()throws Exception{return flow.history();}},
            new Done<List<Map<?,?>>>(){public void accept(List<Map<?,?>> rows){
                StringBuilder text=new StringBuilder();
                for(Map<?,?> row:rows){
                    Object id=row.get("order_id"),state=row.get("state"),total=row.get("total_minor");
                    if(!(id instanceof String)||!(state instanceof String)||!(total instanceof Long))continue;
                    if(((String)id).length()>36||((String)state).length()>40||(Long)total<0)continue;
                    text.append(id).append(" • ").append(state).append(" • ").append(AttendeeFlow.money((Long)total)).append('\n');
                }
                history.setText(text.length()==0?"No own orders found.":text.toString());
            }});
    }
    private void leave(){
        if(closing)return;closing=true;active=false;
        if(confirmation!=null)confirmation.dismiss();
        if(content!=null)content.removeAllViews();
        if(proof!=null)proof.setText("");if(name!=null)name.setText("");if(history!=null)history.setText("");
        if(reviewText!=null)reviewText.setText("");if(account!=null)account.setText("");
        review=null;pendingTier=null;pendingDiscount=null;
        worker.execute(new Runnable(){public void run(){if(flow!=null){flow.close();flow=null;}}});worker.shutdown();
    }
    @Override protected void onPause(){leave();if(!isFinishing())finish();super.onPause();}
    @Override protected void onDestroy(){leave();super.onDestroy();}
}
