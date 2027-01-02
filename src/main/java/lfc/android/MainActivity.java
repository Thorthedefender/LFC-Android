package lfc.android;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.ImageView;
import android.widget.Switch;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.util.HashSet;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;
import lfc.android.api.LaunchUpdateNotice;

/** Native OS controls; only explicit synthetic public feed, no protected credentials. */
public final class MainActivity extends Activity {
    private PublicApplication application;
    private TextView heading,status,description;
    private Button home,schedule,media,notices,vendors,markRead;
    private LinearLayout vendorControls;
    private android.widget.EditText vendorQuery;
    private Button vendorKindButton,vendorSearch,vendorClear,vendorRefresh;
    private VendorDirectory selectedVendors;
    private String vendorKind="",vendorEvent="";
    private Switch optionalNews;
    private LinearLayout gallery,scheduleSearchControls;
    private android.widget.EditText scheduleQuery;
    private Button searchSchedule,clearScheduleSearch,scheduleZoneButton,scheduleDayButton,scheduleRoomButton;
    private java.time.ZoneId scheduleZone=java.time.ZoneId.of("UTC");
    private String scheduleDay="",scheduleRoom="",scheduleEvent="";
    private ScheduleContent selectedSchedule;
    private String section="home";
    private NoticeInbox inbox;
    private java.util.concurrent.Future<?> pending;
    private LinearLayout navigation;
    private boolean suspended;
    private PublicFeed feed;
    private final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private int generation,updateGeneration;
    private Button updateButton,stageButton;
    private TextView updateResult,connectionStatus;
    private Button attendeeButton,staffButton,profileButton,clearProfile,cameraButton;
    private java.util.concurrent.Future<?> updatePending;
    private final LaunchUpdateNotice launchNotice=new LaunchUpdateNotice();
    private android.app.AlertDialog updateNoticeDialog;
    private Runnable updateExpiryWatch;
    private static final int STAFF_CAMERA=4811;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        application=new PublicApplication(new AppConfig("local"));
        try{feed=RuntimeBench.feed();}catch(Exception ignored){feed=null;}
        if(state!=null){
            if("SCHEDULE".equals(state.getString("destination")))application.shell().navigate(MobileShell.Destination.SCHEDULE);
            String prior=state.getString("section");
            if("media".equals(prior)||"notices".equals(prior)||"schedule".equals(prior)||"vendors".equals(prior))section=prior;
        }
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        int padding=dp(20);
        content.setPadding(padding,padding,padding,padding);
        heading=label(24);
        if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        description=label(16);status=label(16);
        if(android.os.Build.VERSION.SDK_INT>=19)status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        navigation=new LinearLayout(this);
        home=button("Home");schedule=button("Schedule");media=button("Maps & media");notices=button("Notices");vendors=button("Vendors");markRead=button("Mark displayed notices read");
        optionalNews=new Switch(this);optionalNews.setText("Show optional news in app");optionalNews.setChecked(getPreferences(MODE_PRIVATE).getBoolean("news",false));
        gallery=new LinearLayout(this);gallery.setOrientation(LinearLayout.VERTICAL);
        scheduleSearchControls=new LinearLayout(this);scheduleSearchControls.setOrientation(LinearLayout.VERTICAL);
        scheduleQuery=new android.widget.EditText(this);scheduleQuery.setSingleLine(true);
        scheduleQuery.setHint("Search title, description or room");
        scheduleQuery.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(ScheduleContent.MAX_QUERY)});
        searchSchedule=button("Search schedule");clearScheduleSearch=button("Clear search and filters");
        searchSchedule.setOnClickListener(v->applyScheduleSearch());
        clearScheduleSearch.setOnClickListener(v->{scheduleQuery.setText("");scheduleDay="";scheduleRoom="";applyScheduleSearch();});
        scheduleZoneButton=button("Time zone: UTC");
        scheduleDayButton=button("All start days");
        scheduleRoomButton=button("All rooms");
        scheduleZoneButton.setOnClickListener(v->chooseScheduleZone());
        scheduleDayButton.setOnClickListener(v->chooseScheduleFilter(true));
        scheduleRoomButton.setOnClickListener(v->chooseScheduleFilter(false));
        scheduleSearchControls.addView(scheduleZoneButton);scheduleSearchControls.addView(scheduleDayButton);scheduleSearchControls.addView(scheduleRoomButton);
        scheduleSearchControls.addView(scheduleQuery);scheduleSearchControls.addView(searchSchedule);scheduleSearchControls.addView(clearScheduleSearch);
        vendorControls=new LinearLayout(this);vendorControls.setOrientation(LinearLayout.VERTICAL);
        vendorQuery=new android.widget.EditText(this);vendorQuery.setSingleLine(true);vendorQuery.setHint("Search published vendors");
        vendorQuery.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(VendorDirectory.MAX_QUERY)});
        vendorKindButton=button("All vendors");vendorSearch=button("Search vendors");vendorClear=button("Clear search and category");vendorRefresh=button("Refresh published vendors");
        vendorRefresh.setOnClickListener(v->render());
        vendorKindButton.setOnClickListener(v->chooseVendorKind());
        vendorSearch.setOnClickListener(v->applyVendorSearch());
        vendorClear.setOnClickListener(v->{vendorQuery.setText("");vendorKind="";applyVendorSearch();});
        for(android.view.View v:new android.view.View[]{vendorRefresh,vendorKindButton,vendorQuery,vendorSearch,vendorClear})vendorControls.addView(v);
        vendors.setOnClickListener(v->{if(application.shell().navigate(MobileShell.Destination.HOME)){section="vendors";render();}});
        home.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){if(application.shell().navigate(MobileShell.Destination.HOME)){section="home";render();}}});
        schedule.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){if(application.shell().navigate(MobileShell.Destination.SCHEDULE)){section="schedule";render();}}});
        media.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){if(application.shell().navigate(MobileShell.Destination.HOME)){section="media";render();}}});
        notices.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){if(application.shell().navigate(MobileShell.Destination.HOME)){section="notices";render();}}});
        optionalNews.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener(){public void onCheckedChanged(android.widget.CompoundButton b,boolean value){getPreferences(MODE_PRIVATE).edit().putBoolean("news",value).apply();render();}});
        markRead.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){
            if(inbox==null)return;
            Set<String> seen=new HashSet<>();for(NoticeInbox.Notice n:inbox.notices)seen.add(n.id);
            for(String previous:getPreferences(MODE_PRIVATE).getStringSet("seen-"+inbox.eventId,java.util.Collections.<String>emptySet())){if(seen.size()>=200)break;seen.add(previous);}
            getPreferences(MODE_PRIVATE).edit().putStringSet("seen-"+inbox.eventId,seen).apply();render();
        }});
        navigation.addView(home);navigation.addView(schedule);navigation.addView(media);navigation.addView(notices);navigation.addView(vendors);
        content.addView(heading);content.addView(navigation);content.addView(scheduleSearchControls);content.addView(vendorControls);content.addView(description);content.addView(optionalNews);content.addView(markRead);content.addView(gallery);content.addView(status);
        TextView connectionHeading=label(20);connectionHeading.setText("Your convention workspace");if(android.os.Build.VERSION.SDK_INT>=28)connectionHeading.setAccessibilityHeading(true);
        connectionStatus=label(16);connectionStatus.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Button accountConnect=button("Pair staff or legacy test account");accountConnect.setOnClickListener(v->AccountSetup.open(MainActivity.this,()->{refreshConnection();render();}));
        Button localAttendee=button("Attendee account • Sign in or create");localAttendee.setOnClickListener(v->openLocalAttendee());
        Button localStaff=button("Staff account • Sign in with authenticator");localStaff.setOnClickListener(v->{AccountSetup.cancel();startActivity(new android.content.Intent(MainActivity.this,LocalStaffActivity.class));});
        Button scanPair=button("Scan test pairing QR");scanPair.setOnClickListener(v->{AccountSetup.cancel();startActivity(new android.content.Intent(MainActivity.this,PairingScanActivity.class));});
        profileButton=button("Import private test bench profile");profileButton.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){AccountSetup.cancel();BenchProfilePicker.open(MainActivity.this);}});
        clearProfile=button("Disconnect test connection");clearProfile.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){AccountSetup.cancel();RuntimeBench.clear();refreshConnection();render();}});
        attendeeButton=button("Attendee • Registration, tickets & badge wallet");
        attendeeButton.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){if(RuntimeBench.attendeeEnabled())startActivity(new android.content.Intent(MainActivity.this,AttendeeActivity.class));else showDisconnected();}});
        staffButton=button("Staff • Operations, shifts & admission");
        staffButton.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){if(RuntimeBench.staffEnabled())startActivity(new android.content.Intent(MainActivity.this,StaffActivity.class));else showDisconnected();}});
        cameraButton=button("Staff • Camera check-in setup");
        cameraButton.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){
            if(!RuntimeBench.staffEnabled()){showDisconnected();return;}
            if(checkSelfPermission(android.Manifest.permission.CAMERA)==android.content.pm.PackageManager.PERMISSION_GRANTED)openStaffCamera();
            else requestPermissions(new String[]{android.Manifest.permission.CAMERA},STAFF_CAMERA);
        }});
        content.addView(connectionHeading);content.addView(connectionStatus);content.addView(localAttendee);content.addView(localStaff);content.addView(scanPair);content.addView(accountConnect);content.addView(profileButton);content.addView(clearProfile);
        content.addView(attendeeButton);content.addView(staffButton);content.addView(cameraButton);
        refreshConnection();
        updateButton=button("Check signed app update offer");
        updateResult=label(16);updateResult.setText(RuntimeBench.updateDescription());
        updateResult.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        updateButton.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){checkUpdate(false);}});
        stageButton=button("Stage signed test APK (no install)");
        stageButton.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){
            new android.app.AlertDialog.Builder(MainActivity.this).setTitle("Stage signed TEST APK?")
                .setMessage("Check the signed test offer and stage exact bytes only. Do not install or remove the existing app.").setNegativeButton("Cancel",null)
                .setPositiveButton("Stage",new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){checkUpdate(true);}}).show();
        }});
        content.addView(updateButton);content.addView(stageButton);content.addView(updateResult);
        scroll.addView(content);setContentView(scroll);
        configure();render();
    }

    private java.nio.file.Path privateStageRoot()throws java.io.IOException{
        java.nio.file.Path root=getFilesDir().toPath().resolve("native-update-test");
        if(!java.nio.file.Files.exists(root,java.nio.file.LinkOption.NOFOLLOW_LINKS)){
            java.nio.file.Files.createDirectory(root,java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                java.nio.file.attribute.PosixFilePermissions.fromString("rwx------")));
        }
        return root.toAbsolutePath();
    }
    @SuppressWarnings("deprecation") // API 26–27 package version code and legacy package-info overload.
    private void checkUpdate(final boolean staging){
        if(suspended||updateButton==null)return;
        if(!RuntimeBench.updateEnabled()){closeUpdateNotice();++updateGeneration;if(updatePending!=null)updatePending.cancel(true);updateResult.setText(RuntimeBench.updateDescription());return;}
        final lfc.android.api.BenchSession captured=RuntimeBench.current();
        if(updatePending!=null)updatePending.cancel(true);
        closeUpdateNotice();
        final int request=++updateGeneration;updateButton.setEnabled(false);stageButton.setEnabled(false);updateResult.setText(staging?"Staging verified test APK only…":"Checking signed test offer…");
        String version=null;long code=-1;
        try{android.content.pm.PackageInfo info=getPackageManager().getPackageInfo(getPackageName(),0);
            version=info.versionName;code=android.os.Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;
        }catch(android.content.pm.PackageManager.NameNotFoundException|RuntimeException unavailable){}
        final String installedVersion=version;final long installedCode=code;
        updatePending=worker.submit(new Runnable(){public void run(){
            LaunchUpdateNotice.Observation result;
            try{result=RuntimeBench.update(captured,staging,staging?privateStageRoot():null,installedVersion,installedCode);}catch(Exception unavailable){result=LaunchUpdateNotice.textOnly("No verified current test update offer. Installation remains disabled.");}
            final LaunchUpdateNotice.Observation reply=result;
            runOnUiThread(new Runnable(){public void run(){
                if(suspended||isDestroyed()||isFinishing()||request!=updateGeneration)return;
                boolean same=sameUpdateSelection(captured);
                long wall=System.currentTimeMillis(),elapsed=android.os.SystemClock.elapsedRealtime();
                long now=wall/1000L;
                LaunchUpdateNotice.LiveReview review=reply.reviewAt(wall,elapsed);
                boolean fresh=same&&(review==null||review.fresh(true,wall,elapsed));
                updateResult.setText(!same?RuntimeBench.updateDescription():fresh?reply.visibleText(now):LaunchUpdateNotice.unavailableText());
                updateButton.setEnabled(true);stageButton.setEnabled(true);
                if(fresh&&review!=null)watchUpdateReview(captured,request,review);
                if(fresh&&!staging){
                    String prompt=launchNotice.takePrompt(reply,now);
                    if(prompt!=null)updateNoticeDialog=new android.app.AlertDialog.Builder(MainActivity.this)
                        .setTitle("Newer signed TEST version").setMessage(prompt)
                        .setNegativeButton("Not now",null).setPositiveButton("View details",(d,w)->{
                            if(request!=updateGeneration||suspended||isDestroyed()||isFinishing())return;
                            if(!updateReviewFresh(captured,request,review)){expireUpdateReview();return;}
                            updateResult.requestRectangleOnScreen(new android.graphics.Rect(0,0,updateResult.getWidth(),updateResult.getHeight()),false);
                        }).show();
                }
            }});
        }});
    }

    private boolean sameUpdateSelection(lfc.android.api.BenchSession captured){
        return captured==null?!RuntimeBench.hasSelection():RuntimeBench.valid(captured);
    }
    private boolean updateReviewFresh(lfc.android.api.BenchSession captured,int request,LaunchUpdateNotice.LiveReview review){
        return !suspended&&!isDestroyed()&&!isFinishing()&&request==updateGeneration&&review!=null
            &&review.fresh(sameUpdateSelection(captured),System.currentTimeMillis(),android.os.SystemClock.elapsedRealtime());
    }
    private void watchUpdateReview(lfc.android.api.BenchSession captured,int request,LaunchUpdateNotice.LiveReview review){
        updateExpiryWatch=new Runnable(){public void run(){
            if(updateExpiryWatch!=this)return;
            if(!updateReviewFresh(captured,request,review)){expireUpdateReview();return;}
            updateResult.postDelayed(this,500);
        }};
        updateResult.postDelayed(updateExpiryWatch,500);
    }
    private void expireUpdateReview(){
        closeUpdateNotice();
        if(updateResult!=null)updateResult.setText(LaunchUpdateNotice.unavailableText());
    }
    private void closeUpdateNotice(){
        if(updateExpiryWatch!=null){if(updateResult!=null)updateResult.removeCallbacks(updateExpiryWatch);updateExpiryWatch=null;}
        if(updateNoticeDialog!=null){updateNoticeDialog.dismiss();updateNoticeDialog=null;}
    }

    private void openStaffCamera(){if(RuntimeBench.staffEnabled())startActivity(new android.content.Intent(this,StaffActivity.class));}
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==STAFF_CAMERA&&RuntimeBench.staffEnabled()&&results.length==1){
            if(results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)openStaffCamera();
            else android.widget.Toast.makeText(this,"Camera not enabled; manual scanner is still available.",android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void openLocalAttendee(){
        LocalAttendeeSetup.open(this,()->{
            refreshConnection();render();
            if(RuntimeBench.localAttendeeSelected())startActivity(new android.content.Intent(this,AttendeeActivity.class));
        });
    }
    private void showDisconnected(){
        new android.app.AlertDialog.Builder(this).setTitle("Connect test bench first")
            .setMessage("This workspace is disconnected. Sign in to a synthetic attendee account, pair an approved test account code, or import the legacy signed test profile. Do not enter real account or payment details.")
            .setNegativeButton("Cancel",null).setNeutralButton("Pair test code",(d,w)->AccountSetup.open(MainActivity.this,()->{refreshConnection();render();}))
            .setPositiveButton("Attendee sign in",(d,w)->openLocalAttendee()).show();
    }
    private void refreshConnection(){
        if(connectionStatus==null)return;
        lfc.android.api.BenchSession active=RuntimeBench.current();
        connectionStatus.setText(RuntimeBench.accountSelected()?(RuntimeBench.selectionActive()?(RuntimeBench.localAttendeeSelected()?"Verified attendee test account: "+RuntimeBench.localAttendeeHandle():("android-staff".equals(RuntimeBench.accountRole())?"Verified staff test connection.":"Verified paired attendee test connection.")):"Account connection expired."):(active!=null?"Verified test profile: "+active.profile().host()+" • expires "+new java.util.Date(active.profile().expiresEpoch()*1000L):
            RuntimeBench.staffEnabled()||RuntimeBench.attendeeEnabled()?"Explicit local fixture configured.":"Disconnected • Public preview available. Connect to the LFC test server or import a legacy profile."));
        clearProfile.setEnabled(RuntimeBench.hasSelection());
        if(updateResult!=null){closeUpdateNotice();++updateGeneration;if(updatePending!=null)updatePending.cancel(true);updateResult.setText(RuntimeBench.updateDescription());
            updateButton.setEnabled(true);stageButton.setEnabled(true);}
        try{feed=RuntimeBench.feed();}catch(Exception unavailable){feed=null;}
    }
    @Override protected void onActivityResult(int code,int result,android.content.Intent data){
        super.onActivityResult(code,result,data);
        if(code==BenchProfilePicker.REQUEST&&result==RESULT_OK)BenchProfilePicker.result(this,data,new Runnable(){public void run(){refreshConnection();render();if(RuntimeBench.updateEnabled())checkUpdate(false);}});
    }
    private int dp(int value){return (int)(value*getResources().getDisplayMetrics().density+0.5f);}
    private TextView label(int size){TextView view=new TextView(this);view.setTextSize(size);return view;}
    private Button button(String text){Button view=new Button(this);view.setText(text);view.setMinHeight(dp(48));view.setAllCaps(false);return view;}

    private void configure(){
        int width=getResources().getConfiguration().screenWidthDp;
        float fontScale=getResources().getConfiguration().fontScale;
        application.shell().configure(Math.max(200,Math.min(10000,width)),Math.max(.5f,Math.min(5f,fontScale)));
        boolean compact=application.shell().compact();
        navigation.setOrientation(compact?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        for(Button b:new Button[]{home,schedule,media,notices,vendors}){
            b.setLayoutParams(compact?new LinearLayout.LayoutParams(-1,-2):new LinearLayout.LayoutParams(0,-2,1));
        }
    }

    private void chooseScheduleZone(){
        if(selectedSchedule==null)return;
        final ScheduleContent viewed=selectedSchedule;
        final java.time.ZoneId device=java.time.ZoneId.systemDefault();
        new android.app.AlertDialog.Builder(this).setTitle("Display schedule times")
            .setItems(new String[]{"UTC","Device time ("+device.getId()+")"},(dialog,which)->{
                if(selectedSchedule!=viewed||suspended||isDestroyed())return;
                scheduleZone=which==0?java.time.ZoneId.of("UTC"):device;
                scheduleDay="";applyScheduleSearch();
            }).show();
    }

    private void chooseScheduleFilter(boolean day){
        if(selectedSchedule==null)return;
        final ScheduleContent viewed=selectedSchedule;
        final List<String> values=day?viewed.days(scheduleZone):viewed.rooms();
        final String[] labels=new String[values.size()+1];
        labels[0]=day?"All start days":"All rooms";
        for(int i=0;i<values.size();i++)labels[i+1]=values.get(i);
        new android.app.AlertDialog.Builder(this).setTitle(day?"Session start day":"Published room")
            .setItems(labels,(dialog,which)->{
                if(selectedSchedule!=viewed||suspended||isDestroyed())return;
                String selection=which==0?"":values.get(which-1);
                if(day)scheduleDay=selection;else scheduleRoom=selection;
                applyScheduleSearch();
            }).show();
    }

    private void applyScheduleSearch(){
        if(suspended||isDestroyed()||selectedSchedule==null||!"schedule".equals(section))return;
        if(!scheduleEvent.equals(selectedSchedule.eventId)){
            scheduleEvent=selectedSchedule.eventId;scheduleDay="";scheduleRoom="";
        }
        ScheduleContent result=selectedSchedule.filter(scheduleQuery.getText().toString(),scheduleZone,scheduleDay,scheduleRoom);
        scheduleZoneButton.setText("Time zone: "+scheduleZone.getId());
        scheduleDayButton.setText(scheduleDay.isEmpty()?"All start days":"Starts on: "+scheduleDay);
        scheduleRoomButton.setText(scheduleRoom.isEmpty()?"All rooms":"Room: "+scheduleRoom);
        description.setText(result.body);status.setText(result.status);
    }
    private void scheduleSearchAvailable(boolean available){
        scheduleQuery.setEnabled(available);searchSchedule.setEnabled(available);clearScheduleSearch.setEnabled(available);scheduleZoneButton.setEnabled(available);scheduleDayButton.setEnabled(available);scheduleRoomButton.setEnabled(available);
    }
    private void chooseVendorKind(){
        final VendorDirectory viewed=selectedVendors;
        if(viewed==null)return;
        new android.app.AlertDialog.Builder(this).setTitle("Vendor category")
            .setItems(new String[]{"All vendors","Artists","Dealers"},(dialog,which)->{
                if(selectedVendors!=viewed||suspended||isDestroyed())return;
                vendorKind=which==1?"artist":which==2?"dealer":"";
                applyVendorSearch();
            }).show();
    }
    private void applyVendorSearch(){
        if(suspended||isDestroyed()||selectedVendors==null||!"vendors".equals(section))return;
        if(!vendorEvent.equals(selectedVendors.eventId)){vendorEvent=selectedVendors.eventId;vendorKind="";vendorQuery.setText("");}
        VendorDirectory result=selectedVendors.filter(vendorQuery.getText().toString(),vendorKind);
        vendorKindButton.setText("artist".equals(vendorKind)?"Artists":"dealer".equals(vendorKind)?"Dealers":"All vendors");
        description.setText(result.body);status.setText(result.status);
    }
    private void vendorControlsAvailable(boolean available){
        vendorQuery.setEnabled(available);vendorKindButton.setEnabled(available);vendorSearch.setEnabled(available);vendorClear.setEnabled(available);
    }
    private void render(){
        MobileShell.Destination destination=application.shell().destination();
        if(pending!=null)pending.cancel(true);
        final String view=section;
        selectedSchedule=null;scheduleSearchAvailable(false);
        selectedVendors=null;vendorControlsAvailable(false);
        vendorControls.setVisibility("vendors".equals(view)?android.view.View.VISIBLE:android.view.View.GONE);
        if(!"vendors".equals(view)){vendorQuery.setText("");vendorKind="";vendorEvent="";}
        scheduleSearchControls.setVisibility("schedule".equals(view)?android.view.View.VISIBLE:android.view.View.GONE);
        if(!"schedule".equals(view)){scheduleQuery.setText("");scheduleDay="";scheduleRoom="";scheduleEvent="";}
        optionalNews.setVisibility("notices".equals(view)?android.view.View.VISIBLE:android.view.View.GONE);
        markRead.setVisibility("notices".equals(view)?android.view.View.VISIBLE:android.view.View.GONE);markRead.setEnabled(false);
        gallery.removeAllViews();inbox=null;
        heading.setText("vendors".equals(view)?"Published vendors":"notices".equals(view)?"Public notices":"media".equals(view)?"Maps & media":destination==MobileShell.Destination.SCHEDULE?"Event schedule":"Louisiana Furry Convention");
        description.setText("vendors".equals(view)?"No published vendor directory is connected yet.":destination==MobileShell.Destination.SCHEDULE?
            "No published schedule is connected yet.":"Public information and event tools. Attendee and staff have separate sign-ins; import a private signed test profile to connect.");
        status.setText(application.status());
        final int request=++generation;final boolean news=optionalNews.isChecked();
        final PublicFeed currentFeed=feed;
        if(currentFeed!=null&&destination!=null){
            status.setText("Loading test public feed…");
            pending=worker.submit(new Runnable(){public void run(){
                String body,state;ScheduleContent scheduleResult=null;VendorDirectory vendorsResult=null;NoticeInbox noticeList=null;List<Bitmap> images=new ArrayList<>();List<String> descriptions=new ArrayList<>();
                try{
                    if(destination==MobileShell.Destination.SCHEDULE){
                        scheduleResult=currentFeed.schedule(getCacheDir().toPath().resolve("public"),System.currentTimeMillis()/1000);
                        body=scheduleResult.body;state=scheduleResult.status;
                    }else if("vendors".equals(view)){
                        vendorsResult=currentFeed.vendorDirectory();body=vendorsResult.body;state=vendorsResult.status;
                    }else if("notices".equals(view)){
                        lfc.android.api.PublicContent data=currentFeed.published();
                        Set<String> saved=getPreferences(MODE_PRIVATE).getStringSet("seen-"+data.eventId,java.util.Collections.<String>emptySet());
                        noticeList=new NoticeInbox(data,news,new HashSet<>(saved));body=noticeList.text();state="Current public notices at "+data.asOf+"; no push delivery";
                    }else if("media".equals(view)){
                        lfc.android.api.PublicContent data=currentFeed.published();GalleryContent result=new GalleryContent(currentFeed,data);
                        for(GalleryContent.Entry entry:result.entries){
                            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
                            BitmapFactory.decodeByteArray(entry.png,0,entry.png.length,opts);
                            if(opts.outWidth<1||opts.outWidth>2048||opts.outHeight<1||opts.outHeight>2048)continue;
                            opts.inSampleSize=(opts.outWidth>1024||opts.outHeight>1024)?2:1;opts.inJustDecodeBounds=false;
                            Bitmap bitmap=BitmapFactory.decodeByteArray(entry.png,0,entry.png.length,opts);
                            if(bitmap!=null){images.add(bitmap);descriptions.add(entry.meta.title+" — "+entry.meta.altText+" ("+entry.meta.attribution+")");}
                        }
                        body=images.isEmpty()?"No current approved media.":"Current approved media preview (up to three images).";state="Website publication checked at "+data.asOf;
                    }else{
                        EditorialContent result=currentFeed.content();body=result.body;state=result.status;
                    }
                }catch(Exception unavailable){body="vendors".equals(view)?"Current vendor directory unavailable.":"Public content unavailable.";state="No verified current feed";}
                final String rendered=body,verifiedStatus=state;final NoticeInbox current=noticeList;final ScheduleContent currentSchedule=scheduleResult;final VendorDirectory currentVendors=vendorsResult;
                runOnUiThread(new Runnable(){public void run(){if(!suspended&&!isDestroyed()&&request==generation){description.setText(rendered);status.setText(verifiedStatus);selectedSchedule=currentSchedule;scheduleSearchAvailable(currentSchedule!=null);if(currentSchedule!=null){heading.setText(currentSchedule.title);applyScheduleSearch();}selectedVendors=currentVendors;vendorControlsAvailable(currentVendors!=null);if(currentVendors!=null){applyVendorSearch();}inbox=current;markRead.setEnabled(inbox!=null&&!inbox.notices.isEmpty());
                    for(int i=0;i<images.size();i++){ImageView image=new ImageView(MainActivity.this);image.setAdjustViewBounds(true);image.setMaxHeight(dp(420));image.setImageBitmap(images.get(i));image.setContentDescription(descriptions.get(i));gallery.addView(image);TextView caption=label(14);caption.setText(descriptions.get(i));gallery.addView(caption);}}}});
            }});
        }
        home.setSelected("home".equals(view));media.setSelected("media".equals(view));notices.setSelected("notices".equals(view));vendors.setSelected("vendors".equals(view));
        schedule.setSelected(destination==MobileShell.Destination.SCHEDULE);
    }

    @Override protected void onSaveInstanceState(Bundle state){
        MobileShell.Destination dest=application.shell().savedDestination();
        if(dest!=null)state.putString("destination",dest.name());state.putString("section",section);
        super.onSaveInstanceState(state);
    }

    @Override protected void onPause(){
        closeUpdateNotice();
        AccountSetup.cancel();LocalAttendeeSetup.closePending();
        if(application!=null&&!suspended){application.suspend();suspended=true;selectedSchedule=null;scheduleSearchAvailable(false);selectedVendors=null;vendorControlsAvailable(false);++generation;++updateGeneration;if(updatePending!=null)updatePending.cancel(true);if(updateResult!=null)updateResult.setText("No verified current test update offer.");}
        super.onPause();
    }

    @Override protected void onResume(){
        super.onResume();
        if(application!=null&&suspended){application.resume();suspended=false;}
        if(status!=null){configure();refreshConnection();render();if(updateButton!=null){updateButton.setEnabled(true);stageButton.setEnabled(true);if(RuntimeBench.updateEnabled())checkUpdate(false);}}
    }

    @Override protected void onDestroy(){
        closeUpdateNotice();
        AccountSetup.cancel();LocalAttendeeSetup.closePending();
        ++generation;++updateGeneration;if(pending!=null)pending.cancel(true);if(updatePending!=null)updatePending.cancel(true);worker.shutdownNow();
        if(application!=null)application.close();
        super.onDestroy();
    }
}
