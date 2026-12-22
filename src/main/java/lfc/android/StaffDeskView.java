package lfc.android;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import lfc.android.api.BadgeDisplay;
import lfc.android.api.StaffDesk;

/** Scoped desk controls; no persistence, credential export, or network on the UI thread. */
final class StaffDeskView {
    private final Activity activity;
    final LinearLayout section;
    final EditText reference;
    final Button lookup,reissue,retry;
    final Spinner badges;
    private final TextView result,operation,qrStatus,limitation;
    private final ImageView qr;
    private int generation;

    StaffDeskView(Activity activity){
        this.activity=activity;section=new LinearLayout(activity);section.setOrientation(LinearLayout.VERTICAL);
        section.setSaveEnabled(false);section.setPadding(0,dp(16),0,dp(16));
        TextView title=label("Registration desk",20);if(android.os.Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        section.addView(title);section.addView(label("Look up the exact attendee registration reference from their test account. Only authorized event records are returned.",16));
        reference=new EditText(activity);reference.setHint("Attendee registration reference (UUID)");
        reference.setContentDescription("Exact synthetic attendee registration reference");reference.setSingleLine(true);
        reference.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        reference.setFilters(new InputFilter[]{new InputFilter.LengthFilter(36)});reference.setSaveEnabled(false);
        reference.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        reference.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        lookup=button("Look up registration");result=label("",16);badges=new Spinner(activity);badges.setSaveEnabled(false);
        badges.setContentDescription("Authorized attendee badges");
        reissue=button("Review badge replacement");retry=button("Retry exact pending replacement");
        limitation=label("",16);operation=label("",16);operation.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        qrStatus=label("",16);qr=new ImageView(activity);qr.setSaveEnabled(false);
        qr.setContentDescription("Verified replacement test badge QR; admission still requires an owning provider check");
        qr.setVisibility(View.GONE);
        for(View v:new View[]{reference,lookup,result,badges,reissue,retry,limitation,operation,qrStatus,qr})section.addView(v);
        section.setVisibility(View.GONE);
    }
    private int dp(int value){return (int)(activity.getResources().getDisplayMetrics().density*value+.5f);}
    private TextView label(String value,int size){TextView v=new TextView(activity);v.setText(value);v.setTextSize(size);v.setSaveEnabled(false);return v;}
    private Button button(String value){Button b=new Button(activity);b.setText(value);b.setAllCaps(false);b.setMinHeight(dp(48));return b;}
    void show(StaffDesk.Lookup row){
        clearResult();result.setText(row.details());
        ArrayAdapter<StaffDesk.Badge> adapter=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,row.badges);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);badges.setAdapter(adapter);
    }
    void observeSelection(Runnable update){
        badges.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> parent,View view,int position,long id){update.run();}
            public void onNothingSelected(android.widget.AdapterView<?> parent){update.run();}
        });
    }
    StaffDesk.Badge selected(){Object item=badges.getSelectedItem();return item instanceof StaffDesk.Badge?(StaffDesk.Badge)item:null;}
    void clearResult(){badges.setAdapter(null);result.setText("");clearQr();}
    void clearQr(){generation++;qr.setImageDrawable(null);qr.setVisibility(View.GONE);qrStatus.setText("");}
    void clear(){reference.setText("");clearResult();operation.setText("");limitation.setText("");section.setVisibility(View.GONE);}
    void render(BadgeDisplay.Verified badge,long duration){
        clearResult();if(duration<=0){qrStatus.setText("Replacement confirmed; display period ended. Attendee can refresh their own badge.");return;}
        int scale=Math.max(1,Math.min(12,(activity.getResources().getDisplayMetrics().widthPixels-dp(32))/(badge.modules()+8)));
        int side=(badge.modules()+8)*scale;
        BitmapDrawable drawable=new BitmapDrawable(activity.getResources(),Bitmap.createBitmap(badge.pixels(scale),side,side,Bitmap.Config.ARGB_8888));
        drawable.setFilterBitmap(false);qr.setImageDrawable(drawable);qr.setLayoutParams(new LinearLayout.LayoutParams(side,side));qr.setVisibility(View.VISIBLE);
        qrStatus.setText("Reg confirmed replacement • revision "+badge.revision+"\nPrior credential is revoked. This QR is not admission confirmation. The attendee can also refresh their own badge.");
        final int token=++generation;
        qr.postDelayed(new Runnable(){public void run(){if(token==generation){clearQr();qrStatus.setText("Display ended. Attendee can refresh their own badge.");}}},Math.min(duration,badge.validForMillis));
    }
    void controls(boolean connected,boolean idle,StaffDesk desk,boolean safeToReplace){
        // Activity owns section navigation; control gating is independent.
        boolean pending=desk!=null&&desk.hasPending();
        reference.setEnabled(idle&&desk!=null&&desk.canLookup());lookup.setEnabled(reference.isEnabled());
        badges.setEnabled(idle&&!pending&&selected()!=null);
        reissue.setEnabled(idle&&safeToReplace&&desk!=null&&desk.canReissue()&&selected()!=null);
        retry.setVisibility(pending?View.VISIBLE:View.GONE);retry.setEnabled(idle&&pending&&desk.canRetry());
        limitation.setText(desk==null?"":desk.limitation());
        operation.setText(pending?"Unresolved replacement. Retry the exact IDs; do not create a new request.\n"+desk.pendingReference():"");
    }
}
