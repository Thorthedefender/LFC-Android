package lfc.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Arrays;

/** Single display, no saved state/autofill. Clipboard only on explicit user tap. */
final class AttendeeRecoveryDisplay {
    private AttendeeRecoveryDisplay(){}
    static AlertDialog show(Activity activity,char[] code){return show(activity,code,false);}
    static AlertDialog showStaff(Activity activity,char[] code){return show(activity,code,true);}
    private static AlertDialog show(Activity activity,char[] code,boolean staff){
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);
        int padding=(int)(20*activity.getResources().getDisplayMetrics().density);
        panel.setPadding(padding,0,padding,0);panel.setSaveEnabled(false);
        panel.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        TextView note=new TextView(activity);note.setText(staff?"Save this TEST Staff recovery code privately. It works once for up to 24 hours while eligible, and requires your existing fresh authenticator. A new code replaces earlier ones. Display closes after one minute.":"Save this TEST Android recovery code somewhere private. It works once for up to seven days. A new code replaces all earlier ones. This display closes after one minute.");
        panel.addView(note);
        TextView display=new TextView(activity);display.setTypeface(android.graphics.Typeface.MONOSPACE);
        display.setTextSize(20);display.setSaveEnabled(false);display.setText(code,0,code.length);panel.addView(display);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(staff?"One-time Staff recovery code":"One-time attendee recovery code")
            .setView(panel).setPositiveButton("Done",null).setNeutralButton("Copy code",null).create();
        Handler timer=new Handler(Looper.getMainLooper());Runnable expire=dialog::dismiss;
        dialog.setOnDismissListener(d->{timer.removeCallbacks(expire);display.setText("");Arrays.fill(code,'\0');});
        dialog.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            ClipboardManager clipboard=(ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if(clipboard==null){Toast.makeText(activity,"Clipboard unavailable.",Toast.LENGTH_SHORT).show();return;}
            ClipData clip=ClipData.newPlainText("LFC TEST recovery code",new String(code));
            PersistableBundle extras=new PersistableBundle();extras.putBoolean("android.content.extra.IS_SENSITIVE",true);
            clip.getDescription().setExtras(extras);clipboard.setPrimaryClip(clip);
            Toast.makeText(activity,"Copied. Save privately and clear your clipboard.",Toast.LENGTH_LONG).show();
        });
        timer.postDelayed(expire,60_000);return dialog;
    }
}
