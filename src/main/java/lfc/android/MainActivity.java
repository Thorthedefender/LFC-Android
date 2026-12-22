package lfc.android;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Native OS controls; public-only and no credential or network path. */
public final class MainActivity extends Activity {
    private PublicApplication application;
    private TextView heading,status,description;
    private Button home,schedule;
    private LinearLayout navigation;
    private boolean suspended;
    private PublicFeed feed;
    private final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private int generation;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        application=new PublicApplication(new AppConfig("local"));
        try{feed=FixtureFeedConfig.open();}catch(Exception ignored){feed=null;}
        if(state!=null && "SCHEDULE".equals(state.getString("destination")))application.shell().navigate(MobileShell.Destination.SCHEDULE);
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        int padding=dp(20);
        content.setPadding(padding,padding,padding,padding);
        heading=label(24);
        if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        description=label(16);status=label(16);
        if(android.os.Build.VERSION.SDK_INT>=19)status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        navigation=new LinearLayout(this);
        home=button("Home");schedule=button("Schedule");
        home.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){if(application.shell().navigate(MobileShell.Destination.HOME))render();}});
        schedule.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){if(application.shell().navigate(MobileShell.Destination.SCHEDULE))render();}});
        navigation.addView(home);navigation.addView(schedule);
        content.addView(heading);content.addView(navigation);content.addView(description);content.addView(status);
        scroll.addView(content);setContentView(scroll);
        configure();render();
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
        for(Button b:new Button[]{home,schedule}){
            b.setLayoutParams(compact?new LinearLayout.LayoutParams(-1,-2):new LinearLayout.LayoutParams(0,-2,1));
        }
    }

    private void render(){
        MobileShell.Destination destination=application.shell().destination();
        heading.setText(destination==MobileShell.Destination.SCHEDULE?"Event schedule":"Louisiana Furry Convention");
        description.setText(destination==MobileShell.Destination.SCHEDULE?
            "No published schedule is connected yet.":"Public development preview. No accounts, registration or staff operations are enabled.");
        status.setText(application.status());
        final int request=++generation;
        if(feed!=null&&destination!=null){
            status.setText("Loading test public feed…");
            worker.execute(new Runnable(){public void run(){
                String body,state;
                try{
                    if(destination==MobileShell.Destination.SCHEDULE){
                        ScheduleContent result=feed.schedule(getCacheDir().toPath().resolve("public"),System.currentTimeMillis()/1000);
                        body=result.body;state=result.status;
                    }else{
                        EditorialContent result=feed.content();body=result.body+"\n\nPublished vendors\n"+feed.vendors();state=result.status;
                    }
                }catch(Exception unavailable){body="Public content unavailable.";state="No verified current feed";}
                final String rendered=body,verifiedStatus=state;
                runOnUiThread(new Runnable(){public void run(){if(!suspended&&!isDestroyed()&&request==generation){description.setText(rendered);status.setText(verifiedStatus);}}});
            }});
        }
        home.setSelected(destination==MobileShell.Destination.HOME);
        schedule.setSelected(destination==MobileShell.Destination.SCHEDULE);
    }

    @Override protected void onSaveInstanceState(Bundle state){
        MobileShell.Destination dest=application.shell().savedDestination();
        if(dest!=null)state.putString("destination",dest.name());
        super.onSaveInstanceState(state);
    }

    @Override protected void onPause(){
        if(application!=null&&!suspended){application.suspend();suspended=true;++generation;}
        super.onPause();
    }

    @Override protected void onResume(){
        super.onResume();
        if(application!=null&&suspended){application.resume();suspended=false;}
        if(status!=null){configure();render();}
    }

    @Override protected void onDestroy(){
        ++generation;worker.shutdownNow();
        if(application!=null)application.close();
        super.onDestroy();
    }
}
