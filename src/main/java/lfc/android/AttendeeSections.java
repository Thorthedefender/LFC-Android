package lfc.android;

import android.app.Activity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Native attendee navigation, independent of network/session authority. */
final class AttendeeSections {
    static final int ACCOUNT=1,TICKETS=2,WALLET=3;
    final LinearLayout login,account,tickets,wallet,nav;
    private final Button accountTab,ticketsTab,walletTab;
    private int current=ACCOUNT;
    private final Activity activity;
    AttendeeSections(Activity host,LinearLayout parent){
        activity=host;
        login=panel();account=panel();tickets=panel();wallet=panel();nav=panel();
        accountTab=tab("Account",ACCOUNT);ticketsTab=tab("Tickets",TICKETS);walletTab=tab("Wallet",WALLET);
        TextView title=heading("Attendee workspaces");nav.addView(title);
        LinearLayout row=new LinearLayout(host);row.setOrientation(LinearLayout.HORIZONTAL);
        for(Button b:new Button[]{accountTab,ticketsTab,walletTab})row.addView(b,new LinearLayout.LayoutParams(0,-2,1));
        nav.addView(row);parent.addView(login);parent.addView(nav);parent.addView(account);parent.addView(tickets);parent.addView(wallet);
        account.addView(heading("Your registration account"));tickets.addView(heading("Tickets and checkout"));wallet.addView(heading("Your orders and badges"));
    }
    private LinearLayout panel(){LinearLayout p=new LinearLayout(activity);p.setOrientation(LinearLayout.VERTICAL);p.setSaveEnabled(false);return p;}
    private TextView heading(String text){TextView v=new TextView(activity);v.setText(text);v.setTextSize(20);v.setSaveEnabled(false);if(android.os.Build.VERSION.SDK_INT>=28)v.setAccessibilityHeading(true);return v;}
    private Button tab(String text,int id){Button b=new Button(activity);b.setText(text);b.setAllCaps(false);b.setContentDescription("Attendee "+text+" workspace");b.setMinHeight((int)(48*activity.getResources().getDisplayMetrics().density));b.setSaveEnabled(false);b.setTag(id);return b;}
    interface Selection {void choose(int id);}
    void onSelection(final Selection listener){
        for(Button b:new Button[]{accountTab,ticketsTab,walletTab})b.setOnClickListener(new View.OnClickListener(){public void onClick(View v){listener.choose((Integer)v.getTag());}});
    }
    int current(){return current;}
    void select(int target){if(target!=ACCOUNT&&target!=TICKETS&&target!=WALLET)throw new IllegalArgumentException("Unknown attendee workspace");current=target;}
    private void mark(Button tab,String label,boolean selected){tab.setSelected(selected);tab.setActivated(selected);tab.setText(selected?label+" •":label);tab.setContentDescription("Attendee "+label+" workspace"+(selected?", selected":""));}
    void apply(boolean connected,boolean registered,boolean idle){
        login.setVisibility(connected?View.GONE:View.VISIBLE);nav.setVisibility(connected?View.VISIBLE:View.GONE);
        account.setVisibility(connected&&current==ACCOUNT?View.VISIBLE:View.GONE);
        tickets.setVisibility(connected&&registered&&current==TICKETS?View.VISIBLE:View.GONE);
        wallet.setVisibility(connected&&registered&&current==WALLET?View.VISIBLE:View.GONE);
        accountTab.setEnabled(idle&&connected);ticketsTab.setEnabled(idle&&connected&&registered);walletTab.setEnabled(idle&&connected&&registered);
        mark(accountTab,"Account",current==ACCOUNT);mark(ticketsTab,"Tickets",current==TICKETS);mark(walletTab,"Wallet",current==WALLET);
    }
}
