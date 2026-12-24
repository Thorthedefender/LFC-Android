package lfc.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.CheckBox;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.concurrent.atomic.AtomicInteger;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Toast;
import android.os.SystemClock;
import lfc.android.api.AccountConnection;

/** Explicit single-address test sign-in; no credential files or stored codes. */
final class AccountSetup {
    private AccountSetup(){}
    private static final AtomicInteger generation=new AtomicInteger();
    static void cancel(){generation.incrementAndGet();}
    static int begin(){return generation.incrementAndGet();}
    static boolean current(int request){return request==generation.get();}
    static void open(Activity activity,Runnable ready){
        cancel();
        SharedPreferences prefs=activity.getSharedPreferences("lfc-verified-server",Context.MODE_PRIVATE);
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);
        Spinner role=new Spinner(activity);role.setContentDescription("Account realm");
        ArrayAdapter<String> choices=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,new String[]{"Attendee","Staff"});
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);role.setAdapter(choices);panel.addView(role);
        EditText origin=new EditText(activity);origin.setSingleLine();origin.setHint("LFC server HTTPS address");origin.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);origin.setFilters(new InputFilter[]{new InputFilter.LengthFilter(128)});origin.setText(prefs.getString("origin",""));panel.addView(origin);
        EditText hash=new EditText(activity);hash.setSingleLine();hash.setHint("Independent server SHA-256 fingerprint");hash.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});hash.setText(prefs.getString("ca_sha256",""));panel.addView(hash);
        CheckBox shortCode=new CheckBox(activity);shortCode.setText("Use 9-digit manual pairing code");shortCode.setChecked(true);panel.addView(shortCode);
        EditText code=new EditText(activity);code.setSingleLine();panel.addView(code);
        Runnable formatCode=()->{code.setText("");boolean numeric=shortCode.isChecked();
            code.setInputType(numeric?InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
            code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(numeric?9:43)});
            code.setHint(numeric?"9-digit one-use code":"Long one-use test code");};
        formatCode.run();shortCode.setOnCheckedChangeListener((button,checked)->formatCode.run());
        CheckBox remember=new CheckBox(activity);remember.setText("Remember verified server address and fingerprint (no tokens)");remember.setChecked(true);panel.addView(remember);
        new AlertDialog.Builder(activity).setTitle("Connect to LFC")
            .setMessage("Use the new single-address private test connector. Confirm the server certificate fingerprint independently, then request a fresh code for the selected account role. Use the 9-digit mode on a current test bench, or uncheck it for an older long code. No real passwords or payments.")
            .setView(panel).setNegativeButton("Cancel",null).setPositiveButton("Connect",(dialog,which)->{
                final String endpoint=origin.getText().toString().trim(),pin=hash.getText().toString().trim(),secret=code.getText().toString();
                final String client=role.getSelectedItemPosition()==1?"android-staff":"android-attendee";
                final int request=generation.incrementAndGet();final boolean save=remember.isChecked();
                code.setText("");Toast.makeText(activity,"Checking verified account connection…",Toast.LENGTH_SHORT).show();
                new Thread(()->{
                    AccountConnection connected=null;
                    try{connected=AccountConnection.pair(endpoint,pin,client,secret,()->System.currentTimeMillis()/1000L,()->SystemClock.elapsedRealtime());}
                    catch(Exception denied){/* no proof or code in error output */}
                    final AccountConnection result=connected;
                    activity.runOnUiThread(()->{
                        if(activity.isDestroyed()||activity.isFinishing()||request!=generation.get()){if(result!=null)new Thread(result::close).start();return;}
                        if(result==null){Toast.makeText(activity,"Connection denied or expired. Request a fresh test code if needed.",Toast.LENGTH_LONG).show();return;}
                        if(save)prefs.edit().putString("origin",endpoint).putString("ca_sha256",pin).apply();
                        else prefs.edit().remove("origin").remove("ca_sha256").apply();
                        RuntimeBench.selectAccount(result);ready.run();
                    });
                },"lfc-account-pair").start();
            }).show();
    }
}
