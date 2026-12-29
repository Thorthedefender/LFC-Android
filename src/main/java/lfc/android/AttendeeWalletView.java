package lfc.android;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.List;
import lfc.android.api.BadgeDisplay;
import lfc.android.api.WalletData;

/** Protected wallet widgets; display-only. Activity worker owns network and session. */
final class AttendeeWalletView {
    private final Activity context;
    final Button history,receipt,badge,offline;
    private final Spinner orders,slots;
    private final TextView historySummary,details,badgeStatus;
    private final ImageView qr;
    private boolean mayOffline;private int badgeGeneration;
    private String detailsOrder;
    AttendeeWalletView(Activity context,LinearLayout parent){
        this.context=context;
        history=button("Refresh own order history");orders=spinner("Your orders");receipt=button("Show selected order receipt and ticket slots");
        historySummary=label();details=label();slots=spinner("Your ticket slots");badge=button("Fetch verified test badge");offline=button("Show cached test badge — offline advisory");
        badgeStatus=label();qr=new ImageView(context);qr.setSaveEnabled(false);qr.setContentDescription("Signed synthetic admission QR, verification required at check-in");qr.setVisibility(View.GONE);
        for(View v:new View[]{history,historySummary,orders,receipt,details,slots,badge,offline,badgeStatus,qr})parent.addView(v);
    }
    private Button button(String text){Button b=new Button(context);b.setText(text);b.setAllCaps(false);b.setMinHeight((int)(48*context.getResources().getDisplayMetrics().density));return b;}
    private Spinner spinner(String text){Spinner s=new Spinner(context);s.setContentDescription(text);s.setSaveEnabled(false);return s;}
    private TextView label(){TextView v=new TextView(context);v.setTextSize(16);v.setSaveEnabled(false);return v;}
    private <T> void items(Spinner s,List<T> rows){
        ArrayAdapter<T> a=new ArrayAdapter<>(context,android.R.layout.simple_spinner_item,rows);a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(a);
    }
    void observeSelection(final Runnable update){
        orders.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){WalletData.Order order=selected();if(order==null||!order.id.equals(detailsOrder))clearDetails();update.run();}
            public void onNothingSelected(android.widget.AdapterView<?> p){clearDetails();update.run();}
        });
        slots.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){clearBadge();update.run();}
            public void onNothingSelected(android.widget.AdapterView<?> p){clearBadge();update.run();}
        });
    }
    WalletData.Order selected(){Object item=orders.getSelectedItem();return item instanceof WalletData.Order?(WalletData.Order)item:null;}
    WalletData.Slot selectedSlot(){Object item=slots.getSelectedItem();return item instanceof WalletData.Slot?(WalletData.Slot)item:null;}
    String detailsOrder(){WalletData.Order o=selected();return o!=null&&o.id.equals(detailsOrder)?detailsOrder:null;}
    void beginHistoryRefresh(){clearDetails();historySummary.setText("No fresh history available until refresh succeeds.");}
    void showOrders(List<WalletData.Order> rows,boolean truncated){
        WalletData.Order previous=selected();
        int index=WalletData.orderIndex(rows,previous==null?null:previous.id);
        clearDetails();
        items(orders,rows);
        if(index>=0)orders.setSelection(index);
        historySummary.setText(WalletData.historySummary(rows,truncated));
    }
    void showReceipt(String order,String text,List<WalletData.Slot> rows){clearDetails();detailsOrder=order;details.setText(text);items(slots,rows);}
    void clearBadge(){badgeGeneration++;qr.setImageDrawable(null);qr.setVisibility(View.GONE);badgeStatus.setText("");mayOffline=false;}
    void clearDetails(){clearBadge();detailsOrder=null;details.setText("");slots.setAdapter(null);}
    void render(BadgeDisplay.Verified value,boolean cached,boolean canCache,long duration,Runnable update){
        if(duration<=0){clearBadge();badgeStatus.setText("Display period ended. Refresh from Reg.");return;}
        int screen=context.getResources().getDisplayMetrics().widthPixels;
        int padding=(int)(32*context.getResources().getDisplayMetrics().density);
        int scale=Math.max(1,Math.min(12,(screen-padding)/(value.modules()+8)));
        int side=(value.modules()+8)*scale;
        Bitmap image=Bitmap.createBitmap(value.pixels(scale),side,side,Bitmap.Config.ARGB_8888);
        BitmapDrawable drawable=new BitmapDrawable(context.getResources(),image);drawable.setFilterBitmap(false);
        qr.setImageDrawable(drawable);qr.setLayoutParams(new LinearLayout.LayoutParams(side,side));qr.setVisibility(View.VISIBLE);
        badgeStatus.setText("Signed synthetic badge "+value.badgeId+" • revision "+value.revision+(cached?"\nOFFLINE advisory: revocation is not checked. Staff must verify admission.":"\nVerified at last fetch; refresh for current revocation status."));
        mayOffline=canCache;final int generation=++badgeGeneration;qr.postDelayed(new Runnable(){public void run(){if(generation==badgeGeneration){clearBadge();badgeStatus.setText("Display period ended. Refresh from Reg.");update.run();}}},Math.min(duration,value.validForMillis));
    }
    void controls(boolean idle,boolean connected,boolean verifier){
        WalletData.Order selected=selected();
        history.setEnabled(idle&&connected);orders.setEnabled(idle&&connected);receipt.setEnabled(idle&&connected&&selected!=null);
        slots.setEnabled(idle&&detailsOrder()!=null);
        badge.setEnabled(idle&&verifier&&detailsOrder()!=null&&selectedSlot()!=null);
        offline.setEnabled(idle&&verifier&&mayOffline&&detailsOrder()!=null);
    }
}
