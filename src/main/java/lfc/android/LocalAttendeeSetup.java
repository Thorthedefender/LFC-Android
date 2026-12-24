package lfc.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.AdapterView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Arrays;
import lfc.android.api.AccountConnection;

/** Explicit synthetic account entry with independent server trust, no saved credentials. */
final class LocalAttendeeSetup {
    private LocalAttendeeSetup(){}
    private static AlertDialog pending;
    static void closePending(){AlertDialog prior=pending;pending=null;if(prior!=null)prior.dismiss();}
    static void open(Activity activity,Runnable ready){open(activity,ready,"",null,null);}
    private static void open(Activity activity,Runnable ready,String prefillHandle,String rememberedOrigin,String rememberedFingerprint){
        AccountSetup.cancel();closePending();
        SharedPreferences prefs=activity.getSharedPreferences("lfc-verified-server",Context.MODE_PRIVATE);
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(16*activity.getResources().getDisplayMetrics().density);
        panel.setPadding(pad,0,pad,0);panel.setSaveEnabled(false);
        panel.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        Spinner mode=new Spinner(activity);mode.setContentDescription("Attendee account action");mode.setSaveEnabled(false);
        ArrayAdapter<String> modes=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,new String[]{"Sign in","Create a synthetic account","Recover with Android TEST code"});
        modes.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);mode.setAdapter(modes);panel.addView(mode);
        EditText origin=field(activity,panel,"Private LFC HTTPS address",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI,128);
        origin.setText(rememberedOrigin==null?prefs.getString("origin",""):rememberedOrigin);
        EditText pin=field(activity,panel,"Independent server SHA-256 fingerprint",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,64);
        pin.setText(rememberedFingerprint==null?prefs.getString("ca_sha256",""):rememberedFingerprint);
        EditText handle=field(activity,panel,"Synthetic account handle (test-name)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,37);
        handle.setText(prefillHandle);
        EditText recovery=secretField(activity,panel,"One-use Android TEST recovery code");recovery.setVisibility(View.GONE);
        EditText password=secretField(activity,panel,"Synthetic passphrase (15–128 characters)");
        EditText repeat=secretField(activity,panel,"Repeat synthetic passphrase");repeat.setVisibility(View.GONE);
        CheckBox reveal=new CheckBox(activity);reveal.setText("Temporarily show passphrase");reveal.setSaveEnabled(false);panel.addView(reveal);
        reveal.setOnCheckedChangeListener((v,checked)->{for(EditText e:new EditText[]{password,repeat}){
            e.setTransformationMethod(checked?android.text.method.HideReturnsTransformationMethod.getInstance():android.text.method.PasswordTransformationMethod.getInstance());
            e.setSelection(e.length());}});
        CheckBox remember=new CheckBox(activity);remember.setText("Remember public server trust only");remember.setChecked(true);remember.setSaveEnabled(false);panel.addView(remember);
        TextView status=new TextView(activity);status.setTextSize(15);status.setSaveEnabled(false);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setText("TEST only. No real passwords or email addresses. Accounts and registration data in this disposable bench session do not survive a fresh session.");panel.addView(status);
        ScrollView scroll=new ScrollView(activity);scroll.addView(panel);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Attendee account")
            .setView(scroll).setNegativeButton("Cancel",null).setPositiveButton("Sign in",null).create();
        dialog.setOnCancelListener(d->{AccountSetup.cancel();password.setText("");repeat.setText("");recovery.setText("");});
        dialog.setOnDismissListener(d->{if(pending==dialog)pending=null;password.setText("");repeat.setText("");recovery.setText("");});
        pending=dialog;dialog.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);dialog.show();
        mode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> parent){}
            public void onItemSelected(AdapterView<?> parent,View view,int position,long id){
                repeat.setVisibility(position==0?View.GONE:View.VISIBLE);repeat.setText("");recovery.setText("");password.setText("");
                recovery.setVisibility(position==2?View.VISIBLE:View.GONE);
                password.setHint(position==2?"New synthetic passphrase":"Synthetic passphrase (15–128 characters)");
                password.setContentDescription(password.getHint());
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText(position==1?"Create account":position==2?"Recover account":"Sign in");
                status.setText(position==2?"Use only a recovery code issued by the Android TEST account workspace. Existing sessions are revoked.":"TEST only. No real passwords or email addresses. Accounts and registration data in this disposable bench session do not survive a fresh session.");
            }
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String endpoint=origin.getText().toString().trim(),fingerprint=pin.getText().toString().trim();
            String h=handle.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            boolean creating=mode.getSelectedItemPosition()==1,recovering=mode.getSelectedItemPosition()==2;
            char[] pass=copy(password),again=copy(repeat),code=copy(recovery);
            boolean valid=h.matches("test-[a-z0-9][a-z0-9._-]{2,31}")&&pass.length>=15&&(!(creating||recovering)||Arrays.equals(pass,again))
                &&(!recovering||new String(code).matches("[A-Za-z0-9_-]{43}"));
            Arrays.fill(again,'\0');
            if(!valid){Arrays.fill(pass,'\0');Arrays.fill(code,'\0');status.setText("Use a test- handle and a passphrase of at least 15 characters. Repeat it when creating or recovering; recovery needs the exact 43-character Android code.");return;}
            int request=AccountSetup.begin();boolean save=remember.isChecked();
            for(View input:new View[]{mode,origin,pin,handle,password,repeat,recovery,reveal,remember,dialog.getButton(AlertDialog.BUTTON_POSITIVE)})input.setEnabled(false);
            password.setText("");repeat.setText("");recovery.setText("");dialog.dismiss();
            Toast.makeText(activity,creating?"Creating synthetic attendee account…":recovering?"Recovering synthetic attendee account…":"Verifying attendee sign-in…",Toast.LENGTH_SHORT).show();
            new Thread(()->{
                AccountConnection connection=null;boolean created=false,recovered=false;
                try{
                    if(creating){AccountConnection.createLocalAttendee(endpoint,fingerprint,h,pass,()->System.currentTimeMillis()/1000L,()->SystemClock.elapsedRealtime());created=true;}
                    else if(recovering){AccountConnection.recoverLocalAttendee(endpoint,fingerprint,h,code,pass,()->System.currentTimeMillis()/1000L,()->SystemClock.elapsedRealtime());recovered=true;}
                    else connection=AccountConnection.loginLocalAttendee(endpoint,fingerprint,h,pass,()->System.currentTimeMillis()/1000L,()->SystemClock.elapsedRealtime());
                }catch(Exception denied){/* Never display credentials or request values. */}
                finally{Arrays.fill(pass,'\0');Arrays.fill(code,'\0');}
                final AccountConnection result=connection;final boolean newAccount=created,resetAccount=recovered;
                activity.runOnUiThread(()->{
                    if(activity.isDestroyed()||activity.isFinishing()||!AccountSetup.current(request)){if(result!=null)new Thread(result::close).start();return;}
                    if(result!=null&&!result.active()){new Thread(result::close).start();Toast.makeText(activity,"Test account session expired. Sign in again.",Toast.LENGTH_LONG).show();return;}
                    if(result==null&&!newAccount&&!resetAccount){
                        Toast.makeText(activity,creating?"Creation not confirmed. Check the verified test server, then try sign-in before creating again.":recovering?"Recovery denied or unconfirmed. Check the approved server and sign in with the applicable passphrase before generating or retrying a code.":"Sign-in denied or unavailable. Check the approved server fingerprint, test handle and passphrase.",Toast.LENGTH_LONG).show();return;}
                    if(save)prefs.edit().putString("origin",endpoint).putString("ca_sha256",fingerprint).apply();
                    else prefs.edit().remove("origin").remove("ca_sha256").apply();
                    if(newAccount||resetAccount){if(resetAccount)RuntimeBench.clear();Toast.makeText(activity,resetAccount?"Passphrase recovered. Sign in again.":"Synthetic account created. Sign in to continue.",Toast.LENGTH_LONG).show();open(activity,ready,h,endpoint,fingerprint);}
                    else {RuntimeBench.selectAccount(result);ready.run();}
                });
            },"lfc-local-attendee-account").start();
        });
    }
    static EditText field(Activity a,LinearLayout panel,String label,int type,int limit){
        EditText e=new EditText(a);e.setHint(label);e.setContentDescription(label);e.setSingleLine(true);e.setInputType(type);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});e.setSaveEnabled(false);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        panel.addView(e);return e;
    }
    static EditText secretField(Activity a,LinearLayout panel,String label){return field(a,panel,label,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,256);}
    static char[] copy(EditText e){char[] raw=new char[e.length()];e.getText().getChars(0,e.length(),raw,0);return raw;}
}
