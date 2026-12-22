package lfc.android;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Native Android SDK scaffold without a third-party UI framework. */
public final class MainActivity extends Activity {
    private PublicApplication application;
    private TextView status;
    private boolean suspended;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        application=new PublicApplication(new AppConfig("local"));
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        int padding=(int)(20*getResources().getDisplayMetrics().density+0.5f);
        content.setPadding(padding,padding,padding,padding);
        TextView heading=new TextView(this);heading.setText("Louisiana Furry Convention");heading.setTextSize(24);
        if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        TextView description=new TextView(this);description.setText("Public development preview. No accounts, registration or staff operations are enabled.");description.setTextSize(16);
        status=new TextView(this);status.setText(application.status());status.setTextSize(16);
        content.addView(heading);content.addView(description);content.addView(status);
        scroll.addView(content);setContentView(scroll);
    }

    @Override protected void onPause(){
        if(application!=null && !suspended){application.suspend();suspended=true;}
        super.onPause();
    }

    @Override protected void onResume(){
        super.onResume();
        if(application!=null && suspended){application.resume();suspended=false;}
        if(status!=null)status.setText(application.status());
    }

    @Override protected void onDestroy(){
        if(application!=null)application.close();
        super.onDestroy();
    }
}
