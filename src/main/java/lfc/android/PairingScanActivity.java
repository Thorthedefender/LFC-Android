package lfc.android;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.TextureView;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import lfc.android.api.AccountConnection;
import lfc.android.api.PairingEnvelope;

/** Scan a locally displayed test QR; never open a URL or initiate a request before review. */
public final class PairingScanActivity extends Activity {
    private static final int CAMERA_REQUEST=4821;
    private TextureView preview;
    private TextView status;
    private Button confirm,rescan;
    private StaffCamera camera;
    private PairingEnvelope pending;
    private boolean active,connecting,permissionRequested;
    private int generation;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(16,16,16,16);
        status=new TextView(this);status.setTextSize(18);status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setText("Scan only from your trusted local LFC test operator screen. No connection is made until you review and confirm.");
        panel.addView(status);
        preview=new TextureView(this);preview.setContentDescription("Private pairing QR camera preview");
        panel.addView(preview,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,0,1f));
        confirm=new Button(this);confirm.setText("Confirm trusted bench and connect");confirm.setEnabled(false);panel.addView(confirm);
        rescan=new Button(this);rescan.setText("Scan fresh code");panel.addView(rescan);
        Button cancel=new Button(this);cancel.setText("Cancel");panel.addView(cancel);
        confirm.setOnClickListener(v->connect());
        rescan.setOnClickListener(v->begin());
        cancel.setOnClickListener(v->finish());
        setContentView(panel);
    }
    @Override protected void onResume(){
        super.onResume();active=true;begin();
    }
    private void discard(){
        if(pending!=null){pending.discard();pending=null;}
        confirm.setEnabled(false);
    }
    private void stopCamera(){if(camera!=null){camera.close();camera=null;}}
    private void begin(){
        if(!active||connecting||isFinishing())return;
        ++generation;discard();stopCamera();
        status.setText("Scan the fresh LFC TEST pairing QR from your own trusted local operator.");
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            if(!permissionRequested){
                permissionRequested=true;requestPermissions(new String[]{Manifest.permission.CAMERA},CAMERA_REQUEST);
            }else status.setText("Camera permission not granted. Manual connection remains available.");
            return;
        }
        final int scan=generation;
        camera=new StaffCamera(this,preview,new StaffCamera.Result(){
            @Override public void decoded(String token){
                if(!active||scan!=generation||connecting)return;
                stopCamera();
                try{
                    pending=PairingEnvelope.parse(token);
                    String role="android-staff".equals(pending.client)?"Staff":"Attendee";
                    status.setText("Review test account: "+role+"\nServer: "+pending.origin+
                        "\nSHA-256: "+pending.fingerprint+"\nConfirm this is your trusted operator's display. The code is single-use and expires shortly.");
                    confirm.setEnabled(true);
                }catch(IllegalArgumentException denied){status.setText("Unrecognized pairing QR. Scan a fresh local test code.");}
            }
            @Override public void unavailable(){if(active&&scan==generation){stopCamera();status.setText("Camera unavailable. Return to manual connection or try again.");}}
        },true);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code!=CAMERA_REQUEST)return;
        if(results.length==1&&results[0]==PackageManager.PERMISSION_GRANTED){if(active&&camera==null)begin();}
        else status.setText("Camera permission not granted. Manual connection remains available.");
    }
    private void connect(){
        if(!active||connecting||pending==null)return;
        PairingEnvelope value=pending;pending=null;
        final String secret=value.takeCode();
        confirm.setEnabled(false);rescan.setEnabled(false);connecting=true;
        int request=++generation;stopCamera();
        status.setText("Verifying exact TLS certificate and scoped test account…");
        new Thread(()->{
            AccountConnection made=null;
            try{made=AccountConnection.pair(value.origin,value.fingerprint,value.client,secret,
                    ()->System.currentTimeMillis()/1000L,()->SystemClock.elapsedRealtime());}
            catch(Exception denied){/* no QR, code or proof in error output */}
            final AccountConnection result=made;
            runOnUiThread(()->{
                if(!active||isFinishing()||isDestroyed()||request!=generation){
                    if(result!=null)new Thread(result::close).start();return;
                }
                connecting=false;rescan.setEnabled(true);
                if(result==null){status.setText("Connection denied or expired. Scan a fresh locally approved test code.");return;}
                try{RuntimeBench.selectAccount(result);finish();}
                catch(IllegalArgumentException expired){new Thread(result::close).start();status.setText("Connection expired before selection. Scan a fresh code.");}
            });
        },"lfc-qr-pair").start();
    }
    @Override protected void onPause(){
        active=false;++generation;connecting=false;stopCamera();discard();
        rescan.setEnabled(true);status.setText("Scan a fresh test code on return.");
        super.onPause();
    }
    @Override protected void onDestroy(){++generation;stopCamera();discard();super.onDestroy();}
}
