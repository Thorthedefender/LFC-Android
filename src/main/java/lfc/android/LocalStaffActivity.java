package lfc.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.SystemClock;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lfc.android.api.LocalStaffConnection;
import lfc.android.api.StaffShifts;

/** Staff local account workspace; deliberately separate from paired admission/HR. */
public final class LocalStaffActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean destroyed,foreground;
    private AlertDialog recoveryDialog;
    private boolean busy;
    private LocalStaffConnection session;
    private LinearLayout page,rows;
    private TextView status;
    private EditText password,otp;
    private String endpoint="",pin="",handle="";
    private SharedPreferences prefs;

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);
        prefs=getSharedPreferences("lfc-verified-server",MODE_PRIVATE);
        endpoint=prefs.getString("origin","");pin=prefs.getString("ca_sha256","");
        loginView("Enter an invited synthetic account. Create it using the test bench’s local training enrollment first.");
    }
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private void shell(String title,String help){
        ScrollView scroll=new ScrollView(this);
        page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);int p=dp(20);page.setPadding(p,p,p,p);
        page.setSaveEnabled(false);page.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        TextView heading=label(title,24);if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        page.addView(heading);page.addView(label(help,16));
        status=label("",16);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);page.addView(status);
        scroll.addView(page);setContentView(scroll);
    }
    private TextView label(String content,int size){TextView t=new TextView(this);t.setText(content);t.setTextSize(size);t.setSaveEnabled(false);return t;}
    private Button button(LinearLayout parent,String text,Runnable action){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setMinHeight(dp(48));b.setOnClickListener(v->{if(!busy&&!destroyed)action.run();});parent.addView(b);return b;
    }
    private EditText codeField(LinearLayout parent,String title){
        return LocalAttendeeSetup.field(this,parent,title,InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD,6);
    }
    private void loginView(String message){
        busy=false;rows=null;
        shell("Staff account","TEST only • Invitation + password + authenticator. No real account data. This session is disposable.");
        status.setText(message);
        EditText origin=LocalAttendeeSetup.field(this,page,"Private LFC HTTPS address",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI,128);
        origin.setText(endpoint);
        EditText fingerprint=LocalAttendeeSetup.field(this,page,"Independent server SHA-256 fingerprint",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,64);
        fingerprint.setText(pin);
        EditText name=LocalAttendeeSetup.field(this,page,"Synthetic login (test-name)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,37);name.setText(handle);
        password=LocalAttendeeSetup.secretField(this,page,"Synthetic passphrase");
        otp=codeField(page,"Current 6-digit authenticator code");
        CheckBox remember=new CheckBox(this);remember.setText("Remember public server trust only");remember.setChecked(true);remember.setSaveEnabled(false);page.addView(remember);
        button(page,"Sign in",()->{
            endpoint=origin.getText().toString().trim();pin=fingerprint.getText().toString().trim();
            handle=name.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            char[] pass=LocalAttendeeSetup.copy(password),code=LocalAttendeeSetup.copy(otp);
            password.setText("");otp.setText("");
            final String ep=endpoint,fp=pin,login=handle;final boolean save=remember.isChecked();
            busy=true;status.setText("Verifying server and invited Staff account…");
            worker.execute(()->{
                LocalStaffConnection found=null;
                try{found=LocalStaffConnection.login(ep,fp,login,pass,code,()->System.currentTimeMillis()/1000L,SystemClock::elapsedRealtime);}
                catch(Exception denied){/* Do not log credentials or transport errors. */}
                finally{Arrays.fill(pass,'\0');Arrays.fill(code,'\0');}
                final LocalStaffConnection result=found;
                if(destroyed){if(result!=null)result.close();return;}
                runOnUiThread(()->{
                    if(destroyed){if(result!=null)new Thread(result::close,"lfc-staff-close").start();return;}
                    busy=false;
                    if(result==null){status.setText("Sign-in not confirmed. Check the independent fingerprint, invited login, password and a fresh authenticator code.");return;}
                    if(save)prefs.edit().putString("origin",ep).putString("ca_sha256",fp).apply();
                    else prefs.edit().remove("origin").remove("ca_sha256").apply();
                    session=result;workspace("Signed in with fresh MFA.");
                });
            });
        });
        button(page,"Recover using Android Staff code",()->{
            endpoint=origin.getText().toString().trim();pin=fingerprint.getText().toString().trim();
            handle=name.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            password.setText("");otp.setText("");recoverDialog(remember.isChecked());
        });
        button(page,"Back to convention",this::finish);
    }
    private void workspace(String message){
        if(session==null||!session.active()){end("Session expired. Sign in again.");return;}
        busy=false;password=otp=null;
        String role=session.role().replace('-',' ');
        shell("Staff workspace",session.handle()+" • "+role+" • Synthetic invited account");
        status.setText(message);
        page.addView(label("Your account",19));
        button(page,"Refresh account / shifts",this::refresh);
        button(page,"Change password",this::passwordDialog);
        button(page,"Generate Staff recovery code (enabled TEST bench)",this::issueRecoveryDialog);
        button(page,"Sign out",()->end("Signed out locally. Sign in again with a fresh code."));
        page.addView(label("Volunteer shifts",19));
        rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);page.addView(rows);
        if(session.shiftAccess())rows.addView(label("Select Refresh to view current owning Staff shifts.",16));
        else rows.addView(label("This role has no volunteer shift access. Admission and HR require the separate reviewed paired workflows; this account cannot access those controls.",16));
    }
    private void refresh(){
        final LocalStaffConnection active=session;if(active==null)return;
        busy=true;status.setText("Checking current membership and shifts…");
        worker.execute(()->{
            StaffShifts.View view=null;boolean ok=false;
            try{active.verify();if(active.shiftAccess())view=active.shifts();ok=true;}catch(Exception unavailable){}
            final boolean verified=ok;final StaffShifts.View result=view;
            runOnUiThread(()->{
                if(destroyed||session!=active)return;busy=false;
                if(!verified){end("Current account could not be verified. Sign in again.");return;}
                status.setText("Current owning Staff account verified.");
                rows.removeAllViews();
                if(result==null){rows.addView(label("No shift access for this role.",16));return;}
                if(result.shifts.isEmpty()){rows.addView(label("No available shift records.",16));return;}
                if(result.limited){rows.addView(label("Shift list exceeds this bounded preview. Requests disabled.",16));}
                for(StaffShifts.Shift shift:result.shifts){
                    rows.addView(label(shift.detail(),16));
                    if(!result.limited)button(rows,"Request this shift",()->confirmShift(shift));
                }
            });
        });
    }
    private void confirmShift(StaffShifts.Shift selected){
        new AlertDialog.Builder(this).setTitle("Request this volunteer shift?")
            .setMessage(selected.detail()+"\nA request is not a confirmed assignment.")
            .setNegativeButton("Cancel",null).setPositiveButton("Request",(d,w)->apply(selected)).show();
    }
    private void apply(StaffShifts.Shift selected){
        final LocalStaffConnection active=session;if(active==null||busy)return;
        busy=true;status.setText("Rechecking shift and submitting request…");
        worker.execute(()->{
            String result;
            try{result=active.apply(selected).detail();}catch(Exception unavailable){result="Request outcome unconfirmed. Refresh and check the current shift before retrying.";}
            final String reply=result;
            runOnUiThread(()->{if(!destroyed&&session==active){busy=false;status.setText(reply);}});
        });
    }
    private LinearLayout recoveryPanel(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);int pad=dp(16);
        panel.setPadding(pad,0,pad,0);panel.setSaveEnabled(false);panel.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        return panel;
    }
    private void issueRecoveryDialog(){
        if(session==null||!session.active())return;
        LinearLayout panel=recoveryPanel();
        EditText current=LocalAttendeeSetup.secretField(this,panel,"Current synthetic passphrase");
        EditText authenticator=codeField(panel,"Fresh 6-digit authenticator code");
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Generate Staff recovery code")
            .setMessage("A new code replaces older codes. Keep the same authenticator; the code alone cannot reset the password.")
            .setView(panel).setNegativeButton("Cancel",null).setPositiveButton("Generate",null).create();
        recoveryDialog=dialog;
        dialog.setOnDismissListener(d->{if(recoveryDialog==dialog)recoveryDialog=null;current.setText("");authenticator.setText("");});
        dialog.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            char[] pass=LocalAttendeeSetup.copy(current),mfa=LocalAttendeeSetup.copy(authenticator);
            if(pass.length<15||mfa.length!=6){Arrays.fill(pass,'\0');Arrays.fill(mfa,'\0');authenticator.setError("Enter your current passphrase and fresh authenticator.");return;}
            final LocalStaffConnection active=session;dialog.dismiss();busy=true;status.setText("Requesting a one-use Staff recovery code…");
            worker.execute(()->{
                char[] result=null;
                try{if(active!=null&&!destroyed)result=active.issueRecovery(pass,mfa);}catch(Exception denied){}
                finally{Arrays.fill(pass,'\0');Arrays.fill(mfa,'\0');}
                final char[] code=result;
                runOnUiThread(()->{
                    if(destroyed||session!=active||!foreground){if(code!=null)Arrays.fill(code,'\0');if(!destroyed&&session==active){busy=false;status.setText("Code not displayed. Generate a replacement when ready.");}return;}
                    busy=false;
                    if(code==null){status.setText("Recovery unavailable or unconfirmed. Check the approved bench, current password and fresh authenticator.");return;}
                    status.setText("Staff recovery code issued. Save it privately.");
                    try{recoveryDialog=AttendeeRecoveryDisplay.showStaff(this,code);}
                    catch(RuntimeException unavailable){Arrays.fill(code,'\0');status.setText("Code display unavailable. Generate a replacement if needed.");}
                });
            });
        });
    }
    private void recoverDialog(boolean remember){
        LinearLayout panel=recoveryPanel();
        EditText saved=LocalAttendeeSetup.secretField(this,panel,"Saved Android Staff recovery code");
        EditText next=LocalAttendeeSetup.secretField(this,panel,"New synthetic passphrase");
        EditText repeat=LocalAttendeeSetup.secretField(this,panel,"Repeat new passphrase");
        EditText authenticator=codeField(panel,"Fresh 6-digit existing authenticator code");
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Recover invited Staff account")
            .setMessage("Use the saved Android Staff code and your existing authenticator. Recovery changes the password only and revokes every Staff session.")
            .setView(panel).setNegativeButton("Cancel",null).setPositiveButton("Recover",null).create();
        recoveryDialog=dialog;
        dialog.setOnDismissListener(d->{if(recoveryDialog==dialog)recoveryDialog=null;saved.setText("");next.setText("");repeat.setText("");authenticator.setText("");});
        dialog.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            char[] code=LocalAttendeeSetup.copy(saved),pass=LocalAttendeeSetup.copy(next),check=LocalAttendeeSetup.copy(repeat),mfa=LocalAttendeeSetup.copy(authenticator);
            boolean valid=code.length==43&&new String(code).matches("[A-Za-z0-9_-]{43}")&&pass.length>=15&&Arrays.equals(pass,check)&&mfa.length==6;
            Arrays.fill(check,'\0');
            if(!valid){Arrays.fill(code,'\0');Arrays.fill(pass,'\0');Arrays.fill(mfa,'\0');next.setError("Enter the saved code, matching new passphrases and fresh authenticator.");return;}
            final String ep=endpoint,fp=pin,name=handle;dialog.dismiss();busy=true;status.setText("Recovering the verified Staff account…");
            worker.execute(()->{
                boolean recovered=false;
                try{if(!destroyed){LocalStaffConnection.recover(ep,fp,name,code,pass,mfa,()->System.currentTimeMillis()/1000L,SystemClock::elapsedRealtime);recovered=true;}}
                catch(Exception denied){}
                finally{Arrays.fill(code,'\0');Arrays.fill(pass,'\0');Arrays.fill(mfa,'\0');}
                final boolean success=recovered;runOnUiThread(()->{
                    if(destroyed)return;
                    if(success&&remember)prefs.edit().putString("origin",ep).putString("ca_sha256",fp).apply();
                    else if(success)prefs.edit().remove("origin").remove("ca_sha256").apply();
                    loginView(success?"Staff recovery completed. Sign in with the new password and the next authenticator code.":
                        "Recovery not confirmed. Check the approved TEST server and sign in with the applicable passphrase before trying another code.");
                });
            });
        });
    }
    private void passwordDialog(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);int p=dp(16);panel.setPadding(p,0,p,0);
        panel.setSaveEnabled(false);panel.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        EditText current=LocalAttendeeSetup.secretField(this,panel,"Current synthetic passphrase");
        EditText next=LocalAttendeeSetup.secretField(this,panel,"New synthetic passphrase (15+ characters)");
        EditText repeat=LocalAttendeeSetup.secretField(this,panel,"Repeat new passphrase");
        EditText code=codeField(panel,"Fresh 6-digit authenticator code");
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Change Staff password")
            .setMessage("This revokes both native Staff access sessions. Sign in again after changing.")
            .setView(panel).setNegativeButton("Cancel",null).setPositiveButton("Change",null).create();
        dialog.setOnDismissListener(d->{current.setText("");next.setText("");repeat.setText("");code.setText("");});
        dialog.show();dialog.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            char[] old=LocalAttendeeSetup.copy(current),fresh=LocalAttendeeSetup.copy(next),check=LocalAttendeeSetup.copy(repeat),mfa=LocalAttendeeSetup.copy(code);
            boolean equal=Arrays.equals(fresh,check);Arrays.fill(check,'\0');
            if(!equal||fresh.length<15||mfa.length!=6){
                Arrays.fill(old,'\0');Arrays.fill(fresh,'\0');Arrays.fill(mfa,'\0');
                next.setError("Match the new passphrases and enter a current authenticator code.");return;
            }
            final LocalStaffConnection active=session;dialog.dismiss();if(active==null){Arrays.fill(old,'\0');Arrays.fill(fresh,'\0');Arrays.fill(mfa,'\0');return;}
            busy=true;status.setText("Changing the owning Staff password…");
            worker.execute(()->{
                boolean changed=false;
                try{active.changePassword(old,fresh,mfa);changed=true;}
                catch(Exception denied){}
                finally{Arrays.fill(old,'\0');Arrays.fill(fresh,'\0');Arrays.fill(mfa,'\0');active.close();}
                final boolean ok=changed;
                runOnUiThread(()->{if(!destroyed&&session==active){session=null;loginView(ok?
                    "Password changed. Sign in with the new password and the next authenticator code.":
                    "Password change not confirmed. Local access was cleared; sign in again with the current valid password.");}});
            });
        });
    }
    private void end(String message){
        LocalStaffConnection active=session;session=null;busy=true;
        status.setText("Closing local Staff access…");
        worker.execute(()->{
            if(active!=null)active.close();
            runOnUiThread(()->{if(!destroyed)loginView(message);});
        });
    }
    @Override protected void onResume(){super.onResume();foreground=true;}
    @Override protected void onPause(){foreground=false;if(recoveryDialog!=null){recoveryDialog.dismiss();recoveryDialog=null;}
        if(password!=null)password.setText("");if(otp!=null)otp.setText("");super.onPause();}
    @Override protected void onDestroy(){
        destroyed=true;if(recoveryDialog!=null){recoveryDialog.dismiss();recoveryDialog=null;}if(password!=null)password.setText("");if(otp!=null)otp.setText("");
        LocalStaffConnection active=session;session=null;
        if(active!=null)worker.execute(active::close);
        worker.shutdown();super.onDestroy();
    }
}
