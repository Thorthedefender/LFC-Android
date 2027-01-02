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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import lfc.android.api.AttendeeClient;
import lfc.android.api.AttendeeFlow;
import lfc.android.api.BadgeDisplay;
import lfc.android.api.BadgeCache;
import lfc.android.api.WalletData;
import java.util.function.LongSupplier;

/** Separate, non-exported, memory-only attendee fixture screen. All network calls use one worker. */
public final class AttendeeActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean active;
    private boolean busy,connected,registered,selectionLocked,closing,terminal,catalogLoaded;
    private AttendeeFlow flow;
    private LinearLayout content;
    private ScrollView scroll;
    private AttendeeSections sections;
    private EditText proof,name,quantity,discount;
    private Spinner tiers;
    private TextView status,account,reviewText,tierHint,catalogStatus;
    private Button connect,create,catalog,prepare,reviewOrder,removeReserved,pay,newOrder,exit,changePassword,recoveryCode;
    private boolean reserved,checkoutRequested,removalRequested,reviewCurrent;
    private AttendeeFlow.Review review;
    private String pendingTier,pendingDiscount; private int pendingQuantity;
    private AlertDialog confirmation;
    private final android.os.Handler expiryWatch=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable checkExpiry=new Runnable(){public void run(){
        if(!active)return;
        if(RuntimeBench.hasSelection()&&!RuntimeBench.selectionActive()){leave();finish();return;}
        expiryWatch.postDelayed(this,1000);
    }};
    private AttendeeWalletView wallet;
    private BadgeDisplay badgeVerifier;
    private BadgeCache badgeCache;
    private AndroidBadgeKey cacheKey;
    private String cachedOrder,cachedHold;private int cachedSlot;
    private boolean badgeAvailable;


    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);
        if(!RuntimeBench.attendeeEnabled()){finish();return;}
        active=true;
        scroll=new ScrollView(this);
        content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16),dp(16),dp(16),dp(16));content.setSaveEnabled(false);
        content.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        TextView title=label("Attendee registration — TEST ONLY",22);if(android.os.Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        sections=new AttendeeSections(this,content);sections.login.addView(label(RuntimeBench.localAttendeeSelected()?
            "Verified synthetic attendee account. No real money or payment details. Leaving signs out.":
            "Synthetic test proof and test payment only. No card details or real money. Leaving this screen signs out.",16));
        proof=input("Synthetic attendee proof",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,4096);
        if(RuntimeBench.accountSelected())proof.setVisibility(View.GONE);
        connect=button(RuntimeBench.accountSelected()?"Open attendee workspace":"Connect verified test account");account=label("",16);
        name=input("Synthetic display name",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS,100);
        create=button("Create test attendee profile");changePassword=button("Change test account passphrase");recoveryCode=button("Generate one-use recovery code (enabled TEST bench)");catalog=button("Load current ticket catalog");
        catalogStatus=label("No current catalog loaded.",16);catalogStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        tiers=new Spinner(this);tiers.setSaveEnabled(false);tiers.setContentDescription("Available ticket tiers");
        quantity=input("Ticket quantity (1–10)",InputType.TYPE_CLASS_NUMBER,2);quantity.setText("1");tierHint=label("Load a current ticket catalog.",16);
        discount=input("Optional test discount",InputType.TYPE_CLASS_TEXT,32);
        prepare=button("Reserve selected tickets");reviewOrder=button("Review and create order");removeReserved=button("Remove reservation");reviewText=label("",16);pay=button("Confirm synthetic payment");newOrder=button("Verify final order and start another");
        status=label(RuntimeBench.accountSelected()?"Verified account ready. Open the owning registration workspace.":"Enter a fresh fixture proof.",16);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        exit=button("Sign out and return to public information");
        for(View v:new View[]{proof,connect})sections.login.addView(v);
        for(View v:new View[]{account,name,create,changePassword,recoveryCode})sections.account.addView(v);
        sections.tickets.addView(label("Select a current ticket tier, then review the exact owning amount before any test payment. Leaving signs out and clears the local cart selection. Unconverted reservations can remain held until the provider deadline. On return, check Wallet and reload availability before reserving again.",16));
        for(View v:new View[]{catalog,catalogStatus,tiers,tierHint,quantity,discount,prepare,reviewText,reviewOrder,removeReserved,pay,newOrder})sections.tickets.addView(v);
        wallet=new AttendeeWalletView(this,sections.wallet);content.addView(exit);
        sections.onSelection(new AttendeeSections.Selection(){public void choose(int section){selectSection(section);}});
        connect.setOnClickListener(new View.OnClickListener(){public void onClick(View v){connect();}});
        create.setOnClickListener(new View.OnClickListener(){public void onClick(View v){register();}});
        changePassword.setOnClickListener(v->changePassword());
        recoveryCode.setOnClickListener(v->issueRecovery());
        catalog.setOnClickListener(new View.OnClickListener(){public void onClick(View v){catalog();}});
        prepare.setOnClickListener(new View.OnClickListener(){public void onClick(View v){prepare();}});
        reviewOrder.setOnClickListener(v->reviewReserved());
        removeReserved.setOnClickListener(v->removeReservation());
        pay.setOnClickListener(new View.OnClickListener(){public void onClick(View v){promptPayment();}});
        newOrder.setOnClickListener(new View.OnClickListener(){public void onClick(View v){finishOrder();}});
        wallet.history.setOnClickListener(new View.OnClickListener(){public void onClick(View v){history();}});
        wallet.receipt.setOnClickListener(new View.OnClickListener(){public void onClick(View v){receipt();}});
        wallet.badge.setOnClickListener(new View.OnClickListener(){public void onClick(View v){badge(false);}});
        wallet.offline.setOnClickListener(new View.OnClickListener(){public void onClick(View v){badge(true);}});
        wallet.observeSelection(new Runnable(){public void run(){controls();}});
        tiers.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> parent,View view,int position,long id){controls();}
            public void onNothingSelected(android.widget.AdapterView<?> parent){controls();}
        });
        exit.setOnClickListener(new View.OnClickListener(){public void onClick(View v){leave();finish();}});
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header=new LinearLayout(this);header.setOrientation(LinearLayout.VERTICAL);header.setPadding(dp(16),dp(12),dp(16),dp(8));header.addView(title);header.addView(status);
        page.addView(header);scroll.addView(content);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(page);controls();expiryWatch.postDelayed(checkExpiry,1000);
        if(RuntimeBench.localAttendeeSelected())connect();
    }
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private TextView label(String text,int size){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setSaveEnabled(false);return v;}
    private Button button(String text){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setMinHeight(dp(48));return b;}
    private EditText input(String hint,int type,int limit){
        EditText v=new EditText(this);v.setContentDescription(hint);
        v.setHint(hint);v.setInputType(type);v.setSingleLine(true);v.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        v.setSaveEnabled(false);v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);v.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);return v;
    }
    private void selectSection(int target){
        if(!active||busy||!connected||(target!=AttendeeSections.ACCOUNT&&!registered))return;
        if(sections.current()==AttendeeSections.WALLET&&target!=AttendeeSections.WALLET)wallet.clearBadge();
        sections.select(target);scroll.scrollTo(0,0);controls();
    }
    private void controls(){
        boolean idle=active&&!busy;
        connect.setEnabled(idle&&!connected);proof.setEnabled(idle&&!connected);
        name.setEnabled(idle&&connected&&!registered);create.setEnabled(idle&&connected&&!registered);
        boolean local=RuntimeBench.localAttendeeSelected();changePassword.setVisibility(local?View.VISIBLE:View.GONE);changePassword.setEnabled(idle&&connected&&local);
        recoveryCode.setVisibility(local?View.VISIBLE:View.GONE);recoveryCode.setEnabled(idle&&connected&&local);
        catalog.setEnabled(idle&&registered&&!selectionLocked);tiers.setEnabled(idle&&registered&&!selectionLocked);
        quantity.setEnabled(idle&&registered&&!selectionLocked);discount.setEnabled(idle&&registered&&!selectionLocked);
        Object chosen=tiers.getSelectedItem();
        AttendeeFlow.Tier row=chosen instanceof AttendeeFlow.Tier?(AttendeeFlow.Tier)chosen:null;
        if(!selectionLocked)tierHint.setText(row==null?(catalogLoaded?"Choose a currently displayed ticket tier.":"Load a current ticket catalog."):row.quantityHint());
        prepare.setEnabled(idle&&registered&&!terminal&&!reserved&&review==null&&(selectionLocked||(row!=null&&row.displayedLimit()>0)));
        reviewOrder.setVisibility(reserved&&!removalRequested?View.VISIBLE:View.GONE);
        reviewOrder.setEnabled(idle&&reserved&&!removalRequested);
        reviewOrder.setText(review!=null?"Refresh exact order review":checkoutRequested?"Retry exact order review":"Review and create order");
        removeReserved.setVisibility(reserved&&!checkoutRequested?View.VISIBLE:View.GONE);
        removeReserved.setEnabled(idle&&reserved&&!checkoutRequested);
        removeReserved.setText(removalRequested?"Retry exact removal":"Remove reservation");
        pay.setEnabled(idle&&!terminal&&reviewCurrent&&review!=null&&review.paymentRequired());
        newOrder.setEnabled(idle&&review!=null);newOrder.setVisibility(review!=null?View.VISIBLE:View.GONE);
        pay.setVisibility(review!=null&&review.paymentRequired()&&!terminal?View.VISIBLE:View.GONE);
        if(wallet!=null)wallet.controls(idle,connected,badgeAvailable);
        sections.apply(connected,registered,idle);
    }
    private interface Task<T>{T run()throws Exception;}
    private interface Done<T>{void accept(T result);}
    private <T> void run(final Task<T> task,final Done<T> done){
        if(busy||!active)return;
        busy=true;status.setText("Connecting to the verified test provider…");controls();
        worker.execute(new Runnable(){public void run(){
            T value=null;boolean success=false;int reason=0;
            try{if(active){value=task.run();success=true;}}
            catch(AttendeeFlow.ExistingOrderException unresolved){reason=1;}
            catch(AttendeeFlow.UnresolvedOrderException unresolved){reason=2;}
            catch(AttendeeFlow.ExpiredReservationException expired){reason=3;}
            catch(Exception ignored){}
            final boolean ok=success;final T result=value;final int failure=reason;
            runOnUiThread(new Runnable(){public void run(){
                if(!active||isDestroyed())return;
                busy=false;
                if(ok){try{status.setText("Operation finished. Review displayed status.");done.accept(result);}
                    catch(RuntimeException invalid){status.setText("Unexpected result; sign out and reconnect.");}}
                else if(failure==1){selectionLocked=false;pendingTier=null;pendingDiscount=null;status.setText("An existing pending order or limited owning history prevents a new checkout. Open Wallet and inspect your orders; resolve pending items with the registration desk.");}
                else if(failure==2)status.setText("The current order is not authoritatively final. Review the exact current order in Wallet before trying again. No new checkout started.");
                else if(failure==3){
                    resetSelection();reviewText.setText("Registration-System confirmed the exact reservation expired without creating an order.");
                    status.setText("Reservation expired. Load the current catalog and select tickets again.");
                }
                else status.setText("Request unavailable or denied. Retry only the same operation, or sign out and inspect your order history.");
                controls();
            }});
        }});
    }
    private void renderAccount(AttendeeFlow.Account a){
        connected=true;registered=a.registered;account.setText(a.registered?"Signed in as: "+a.name+"\nRegistration reference: "+a.attendeeId+"\nShow this reference to authorized registration desk staff.":"Verified test account; create an attendee profile.");
        String handle=RuntimeBench.localAttendeeHandle();if(!handle.isEmpty())account.setText("Account: "+handle+"\n"+account.getText());
        name.setVisibility(registered?View.GONE:View.VISIBLE);create.setVisibility(registered?View.GONE:View.VISIBLE);
        if(registered){name.setText("");status.setText("Account verified. Choose Tickets or Wallet.");}
        else status.setText("Create your synthetic attendee profile to continue.");
    }
    private void connect(){
        final String secret=proof.getText().toString();proof.setText("");
        final boolean gateway=RuntimeBench.accountSelected();if(!gateway&&secret.isEmpty()){status.setText("Enter the synthetic test proof.");return;}
        run(new Task<AttendeeFlow.Account>(){public AttendeeFlow.Account run()throws Exception{
            if(flow!=null)flow.close();closeWallet();
            AttendeeClient client=RuntimeBench.attendee();if(client==null)throw new IllegalStateException("No fixture");
            flow=new AttendeeFlow(client,new BooleanSupplier(){public boolean getAsBoolean(){return active;}});
            AttendeeFlow.Account result=gateway?flow.connectGateway():flow.connect(secret);
            if(RuntimeBench.badgeEnabled())try{
                badgeVerifier=RuntimeBench.badge();
                if(badgeVerifier!=null)try{
                    cacheKey=new AndroidBadgeKey();
                    badgeCache=new BadgeCache(cacheKey.secret(),badgeVerifier,new LongSupplier(){public long getAsLong(){return android.os.SystemClock.elapsedRealtime();}});
                }catch(Exception noCache){if(cacheKey!=null)cacheKey.close();cacheKey=null;badgeCache=null;}
            }catch(Exception unsupported){badgeVerifier=null;}
            return result;
        }},new Done<AttendeeFlow.Account>(){public void accept(AttendeeFlow.Account a){badgeAvailable=badgeVerifier!=null;renderAccount(a);}});
    }
    private void register(){
        final String value=name.getText().toString();
        run(new Task<AttendeeFlow.Account>(){public AttendeeFlow.Account run()throws Exception{return flow.register(value);}},
            new Done<AttendeeFlow.Account>(){public void accept(AttendeeFlow.Account a){renderAccount(a);}});
    }
    private void issueRecovery(){
        if(!active||busy||!connected||!RuntimeBench.localAttendeeSelected())return;
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setSaveEnabled(false);
        panel.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        EditText current=LocalAttendeeSetup.secretField(this,panel,"Current synthetic passphrase");
        TextView message=label("Creating a new code replaces any previous recovery code for this account.",14);panel.addView(message);
        confirmation=new AlertDialog.Builder(this).setTitle("Generate recovery code").setView(panel)
            .setNegativeButton("Cancel",null).setPositiveButton("Generate",null).create();
        confirmation.setOnDismissListener(d->current.setText(""));
        confirmation.show();confirmation.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);
        confirmation.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            char[] password=LocalAttendeeSetup.copy(current);
            if(password.length<15){java.util.Arrays.fill(password,'\0');message.setText("Enter your current synthetic passphrase.");return;}
            confirmation.dismiss();busy=true;controls();status.setText("Requesting a one-use recovery code…");
            worker.execute(()->{
                char[] code=null;
                try{if(active)code=RuntimeBench.issueAttendeeRecovery(password);}catch(Exception denied){}
                finally{java.util.Arrays.fill(password,'\0');}
                final char[] issued=code;runOnUiThread(()->{
                    if(!active||isDestroyed()||!RuntimeBench.localAttendeeSelected()){if(issued!=null)java.util.Arrays.fill(issued,'\0');return;}
                    busy=false;controls();
                    if(issued==null){status.setText("Recovery unavailable or unconfirmed. Check the approved bench and current passphrase. A prior code may have been replaced.");return;}
                    status.setText("Recovery code issued. Save it privately.");
                    try{confirmation=AttendeeRecoveryDisplay.show(this,issued);}
                    catch(RuntimeException unavailable){java.util.Arrays.fill(issued,'\0');status.setText("Code display unavailable. Generate a replacement if needed.");}
                });
            });
        });
    }
    private void changePassword(){
        if(!active||busy||!connected||!RuntimeBench.localAttendeeSelected())return;
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setSaveEnabled(false);
        panel.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        EditText current=LocalAttendeeSetup.secretField(this,panel,"Current synthetic passphrase");
        EditText next=LocalAttendeeSetup.secretField(this,panel,"New synthetic passphrase");
        EditText repeat=LocalAttendeeSetup.secretField(this,panel,"Repeat new passphrase");
        TextView message=label("Changing your test passphrase signs out every attendee session. Orders remain owned by this account.",14);panel.addView(message);
        confirmation=new AlertDialog.Builder(this).setTitle("Change test passphrase").setView(panel)
            .setNegativeButton("Cancel",null).setPositiveButton("Change and sign out",null).create();
        confirmation.setOnDismissListener(d->{current.setText("");next.setText("");repeat.setText("");});
        confirmation.show();confirmation.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);
        confirmation.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            char[] old=LocalAttendeeSetup.copy(current),fresh=LocalAttendeeSetup.copy(next),check=LocalAttendeeSetup.copy(repeat);
            boolean valid=old.length>=15&&fresh.length>=15&&java.util.Arrays.equals(fresh,check)&&!java.util.Arrays.equals(old,fresh);
            java.util.Arrays.fill(check,'\0');
            if(!valid){java.util.Arrays.fill(old,'\0');java.util.Arrays.fill(fresh,'\0');message.setText("Use a different new passphrase of at least 15 characters and repeat it exactly.");return;}
            confirmation.dismiss();busy=true;controls();status.setText("Changing the verified synthetic attendee passphrase…");
            worker.execute(()->{
                boolean success=false;
                try{if(active){RuntimeBench.changeAttendeePassword(old,fresh);success=true;}}catch(Exception denied){}
                finally{java.util.Arrays.fill(old,'\0');java.util.Arrays.fill(fresh,'\0');}
                final boolean changed=success;runOnUiThread(()->{
                    if(!active)return;
                    android.widget.Toast.makeText(this,changed?"Passphrase changed. Sign in again.":"Change not confirmed. Sign in again to verify the current passphrase.",android.widget.Toast.LENGTH_LONG).show();
                    leave();finish();
                });
            });
        });
    }
    private void catalog(){
        if(!active||busy||!registered||selectionLocked)return;
        Object previous=tiers.getSelectedItem();
        final String previousId=previous instanceof AttendeeFlow.Tier?((AttendeeFlow.Tier)previous).id:null;
        // Remove the obsolete presentation before requesting another observation.
        // Failure leaves no old choice enabled or implied current.
        catalogLoaded=false;tiers.setAdapter(null);reviewText.setText("");
        catalogStatus.setText("No verified current catalog displayed. Load again if the request is unavailable.");
        run(new Task<List<AttendeeFlow.Tier>>(){public List<AttendeeFlow.Tier> run()throws Exception{return flow.catalog();}},
            new Done<List<AttendeeFlow.Tier>>(){public void accept(List<AttendeeFlow.Tier> list){
                AttendeeFlow.CatalogPreview preview=new AttendeeFlow.CatalogPreview(list,previousId);
                ArrayAdapter<Object> adapter=new ArrayAdapter<>(AttendeeActivity.this,android.R.layout.simple_spinner_item,preview.choices);
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                tiers.setAdapter(adapter);tiers.setSelection(preview.selectedIndex);
                catalogLoaded=true;catalogStatus.setText(preview.summary);
            }});
    }
    private void prepare(){
        if(!selectionLocked){
            Object item=tiers.getSelectedItem();if(!(item instanceof AttendeeFlow.Tier))return;
            int qty;
            try{qty=Integer.parseInt(quantity.getText().toString());}catch(NumberFormatException invalid){status.setText("Enter quantity 1–10.");return;}
            if(qty<1||qty>10){status.setText("Enter quantity 1–10.");return;}
            AttendeeFlow.Tier selected=(AttendeeFlow.Tier)item;
            if(qty>selected.displayedLimit()){status.setText(selected.quantityHint());return;}
            pendingTier=selected.id;pendingQuantity=qty;
            String code=discount.getText().toString();pendingDiscount=code.isEmpty()?null:code;selectionLocked=true;
        }
        run(new Task<AttendeeFlow.Reservation>(){public AttendeeFlow.Reservation run()throws Exception{return flow.reserveForReview(pendingTier,pendingQuantity,pendingDiscount);}},
            new Done<AttendeeFlow.Reservation>(){public void accept(AttendeeFlow.Reservation hold){
                reserved=true;reviewText.setText(hold.reviewText()+"\nQuantity: "+pendingQuantity+"\nReview the order or remove the reservation.");
            }});
    }
    private void reviewReserved(){
        if(!active||busy||!reserved||removalRequested)return;
        checkoutRequested=true;reviewCurrent=false;
        reviewText.setText("Order outcome not yet confirmed. Retry this exact order review or inspect Wallet.");
        run(new Task<AttendeeFlow.Review>(){public AttendeeFlow.Review run()throws Exception{return flow.checkoutReserved();}},
            new Done<AttendeeFlow.Review>(){public void accept(AttendeeFlow.Review result){
                review=result;reviewCurrent=true;if(!result.paymentRequired())terminal=true;reviewText.setText("Order "+result.order+"\nProvider total: "+AttendeeFlow.money(result.total)+"\nState: "+result.state+
                    ("\n"+result.nextStep()));
            }});
    }
    private void removeReservation(){
        if(!active||busy||!reserved||checkoutRequested)return;
        removalRequested=true;
        reviewText.setText("Removal not yet confirmed. Retry this exact removal; checkout stays unavailable.");
        run(new Task<String>(){public String run()throws Exception{return flow.removeReservation();}},new Done<String>(){public void accept(String state){
            resetSelection();reviewText.setText("Reservation removed by Registration-System. Load the current catalog to choose again.");
            status.setText("Removal confirmed. No order was created.");
        }});
    }
    private void resetSelection(){
        review=null;reviewCurrent=false;terminal=false;selectionLocked=false;reserved=false;checkoutRequested=false;removalRequested=false;
        pendingTier=null;pendingDiscount=null;pendingQuantity=0;
        quantity.setText("1");discount.setText("");catalogLoaded=false;tiers.setAdapter(null);catalogStatus.setText("No current catalog loaded.");pay.setText("Confirm synthetic payment");
    }
    private void promptPayment(){
        if(!active||busy||terminal||!reviewCurrent||review==null||!review.paymentRequired())return;
        final AttendeeFlow.Review shown=review;
        confirmation=new AlertDialog.Builder(this).setTitle("Confirm TEST payment")
            .setMessage("Simulate "+AttendeeFlow.money(shown.total)+" for order "+shown.order+"? No funds or card data.")
            .setNegativeButton("Cancel",null).setPositiveButton("Confirm synthetic payment",new android.content.DialogInterface.OnClickListener(){
                public void onClick(android.content.DialogInterface d,int which){
                    if(!active||!reviewCurrent||review!=shown)return;
                    run(new Task<String>(){public String run()throws Exception{return flow.confirmPayment(shown.order,true);}},
                        new Done<String>(){public void accept(String result){
                            reviewText.setText("Order "+shown.order+"\nSynthetic settlement: "+result+"\nRefresh history to verify authoritative status.");
                            if("captured".equals(result)){terminal=true;status.setText("Test payment captured. View Wallet, or verify the final receipt before starting another order.");}
                            else {pay.setText("Retry exact synthetic payment");status.setText("Payment not confirmed. Inspect Wallet or retry only this exact reviewed operation.");}
                        }});
                }}).create();
        confirmation.show();
    }
    private void finishOrder(){
        if(!active||busy||review==null)return;
        run(new Task<String>(){public String run()throws Exception{return flow.finishOrder();}},new Done<String>(){public void accept(String finalState){
            resetSelection();
            reviewText.setText("Previous order is "+finalState+". Load the current catalog for a new selection.");
            status.setText("Owning receipt verified; new checkout is now available. Previous orders remain in Wallet.");
        }});
    }
    private void clearCache(){if(badgeCache!=null)badgeCache.clear();cachedOrder=null;cachedHold=null;cachedSlot=0;}
    private void closeWallet(){clearCache();if(badgeCache!=null)badgeCache.close();badgeCache=null;if(cacheKey!=null)cacheKey.close();cacheKey=null;badgeVerifier=null;}
    private void history(){
        if(busy||!active)return;
        wallet.beginHistoryRefresh();
        run(new Task<AttendeeFlow.History>(){public AttendeeFlow.History run()throws Exception{clearCache();return flow.orderHistory();}},
            new Done<AttendeeFlow.History>(){public void accept(AttendeeFlow.History history){try{wallet.showOrders(WalletData.orders(history.orders),history.truncated);}catch(java.io.IOException invalid){throw new IllegalStateException("Invalid history",invalid);}}});
    }
    private static final class ReceiptResult{
        final String order,receipt;final List<WalletData.Slot> slots;
        ReceiptResult(String order,String receipt,List<WalletData.Slot> slots){this.order=order;this.receipt=receipt;this.slots=slots;}
    }
    private void receipt(){
        WalletData.Order row=wallet.selected();if(row==null)return;final String id=row.id;wallet.clearDetails();
        run(new Task<ReceiptResult>(){public ReceiptResult run()throws Exception{
            clearCache();WalletData.ReviewedReceipt result=flow.walletReceipt(id);
            return new ReceiptResult(id,result.text,result.slots);
        }},new Done<ReceiptResult>(){public void accept(ReceiptResult result){wallet.showReceipt(result.order,result.receipt,result.slots);}});
    }
    private static final class BadgeResult{
        final BadgeDisplay.Verified verified;final boolean cached,cacheAvailable;final long displayMillis;
        BadgeResult(BadgeDisplay.Verified verified,boolean cached,boolean cacheAvailable,long displayMillis){this.verified=verified;this.cached=cached;this.cacheAvailable=cacheAvailable;this.displayMillis=displayMillis;}
    }
    private void badge(final boolean offline){
        final String order=wallet.detailsOrder();final WalletData.Slot slot=wallet.selectedSlot();
        if(order==null||slot==null||!badgeAvailable)return;
        wallet.clearBadge();
        run(new Task<BadgeResult>(){public BadgeResult run()throws Exception{
            if(offline){
                if(badgeCache==null||!order.equals(cachedOrder)||!slot.hold.equals(cachedHold)||slot.number!=cachedSlot)throw new IllegalStateException("No matching cached badge");
                return new BadgeResult(badgeCache.offline(),true,true,badgeCache.remainingMillis());
            }
            clearCache();String token=flow.badge(order,slot.hold,slot.number);
            BadgeDisplay.Verified verified=badgeVerifier.verify(token);
            if(badgeCache!=null){try{
                badgeCache.store(token);cachedOrder=order;cachedHold=slot.hold;cachedSlot=slot.number;
                return new BadgeResult(verified,false,true,verified.validForMillis);
            }catch(Exception unavailable){clearCache();}}
            return new BadgeResult(verified,false,false,verified.validForMillis);
        }},new Done<BadgeResult>(){public void accept(BadgeResult result){wallet.render(result.verified,result.cached,result.cacheAvailable,result.displayMillis,new Runnable(){public void run(){controls();}});}});
    }
    private void leave(){
        if(closing)return;closing=true;active=false;expiryWatch.removeCallbacks(checkExpiry);
        if(confirmation!=null)confirmation.dismiss();
        if(content!=null)content.removeAllViews();
        if(proof!=null)proof.setText("");if(name!=null)name.setText("");if(wallet!=null)wallet.clearDetails();
        if(reviewText!=null)reviewText.setText("");if(account!=null)account.setText("");
        review=null;pendingTier=null;pendingDiscount=null;
        worker.execute(new Runnable(){public void run(){if(flow!=null){flow.close();flow=null;}closeWallet();}});worker.shutdown();
    }
    @Override protected void onPause(){leave();if(!isFinishing())finish();super.onPause();}
    @Override protected void onDestroy(){leave();super.onDestroy();}
}
