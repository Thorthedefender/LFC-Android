package lfc.android;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import java.util.Arrays;
import lfc.android.api.CameraCredential;

/** In-process optional Camera2 test scan. Preview and grayscale frames never persist. */
final class StaffCamera implements TextureView.SurfaceTextureListener {
    interface Result {void decoded(String token);void unavailable();}
    private final CameraManager manager;
    private final TextureView view;
    private final Result callback;
    private final boolean pairing;
    private final HandlerThread worker=new HandlerThread("lfc-staff-camera");
    private final Handler background,main=new Handler(android.os.Looper.getMainLooper());
    private volatile boolean closed;
    private boolean opening,delivered;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private Surface preview;
    private long lastFrame;
    private int focusMode=CaptureRequest.CONTROL_AF_MODE_OFF;
    StaffCamera(Context context,TextureView view,Result callback){
        this(context,view,callback,false);
    }
    StaffCamera(Context context,TextureView view,Result callback,boolean pairing){
        manager=(CameraManager)context.getSystemService(Context.CAMERA_SERVICE);this.view=view;this.callback=callback;this.pairing=pairing;
        worker.start();background=new Handler(worker.getLooper());view.setSurfaceTextureListener(this);
        if(view.isAvailable())start(view.getSurfaceTexture());
    }
    private static Size choose(Size[] sizes,Size desired){
        if(sizes==null)throw new IllegalStateException("Camera sizes unavailable");
        Size result=null;long best=Long.MAX_VALUE;
        for(Size size:sizes){
            int w=size.getWidth(),h=size.getHeight();
            if(w<320||h<240||w>1280||h>1280||(long)w*h>1280L*960)continue;
            long score=Math.abs((long)w-desired.getWidth())+Math.abs((long)h-desired.getHeight());
            if(score<best){result=size;best=score;}
        }
        if(result==null)throw new IllegalStateException("Bounded camera output unavailable");
        return result;
    }
    private String cameraId()throws CameraAccessException{
        String fallback=null;
        for(String id:manager.getCameraIdList()){
            CameraCharacteristics c=manager.getCameraCharacteristics(id);
            if(c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)==null)continue;
            if(fallback==null)fallback=id;
            if(Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(c.get(CameraCharacteristics.LENS_FACING)))return id;
        }
        if(fallback==null)throw new IllegalStateException("No camera");return fallback;
    }
    private void start(final SurfaceTexture texture){
        background.post(new Runnable(){public void run(){open(texture);}});
    }
    @SuppressLint("MissingPermission")
    private void open(final SurfaceTexture texture){
        if(closed||opening||texture==null)return;opening=true;
        try{
            String id=cameraId();CameraCharacteristics characteristics=manager.getCameraCharacteristics(id);StreamConfigurationMap map=characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            int[] modes=characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            if(modes!=null)for(int mode:modes){if(mode==CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE){focusMode=mode;break;}if(mode==CaptureRequest.CONTROL_AF_MODE_AUTO)focusMode=mode;}
            if(map==null)throw new IllegalStateException("Camera unavailable");
            Size frame=choose(map.getOutputSizes(ImageFormat.YUV_420_888),new Size(960,720));
            Size display=choose(map.getOutputSizes(SurfaceTexture.class),frame);texture.setDefaultBufferSize(display.getWidth(),display.getHeight());preview=new Surface(texture);
            reader=ImageReader.newInstance(frame.getWidth(),frame.getHeight(),ImageFormat.YUV_420_888,2);
            reader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener(){public void onImageAvailable(ImageReader queue){scan(queue);}},background);
            manager.openCamera(id,new CameraDevice.StateCallback(){
                public void onOpened(CameraDevice device){opening=false;if(closed){device.close();cleanup();return;}camera=device;configure();}
                public void onDisconnected(CameraDevice device){opening=false;device.close();if(closed)cleanup();else fail();}
                public void onError(CameraDevice device,int error){opening=false;device.close();if(closed)cleanup();else fail();}
            },background);
        }catch(Exception error){opening=false;fail();}
    }
    @SuppressWarnings("deprecation")
    private void configure(){
        try{
            final CaptureRequest.Builder request=camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(preview);request.addTarget(reader.getSurface());request.set(CaptureRequest.CONTROL_AF_MODE,focusMode);
            camera.createCaptureSession(Arrays.asList(preview,reader.getSurface()),new CameraCaptureSession.StateCallback(){
                public void onConfigured(CameraCaptureSession configured){
                    if(closed){configured.close();return;}session=configured;
                    try{session.setRepeatingRequest(request.build(),null,background);}catch(Exception e){fail();}
                }
                public void onConfigureFailed(CameraCaptureSession configured){configured.close();fail();}
            },background);
        }catch(Exception error){fail();}
    }
    private void scan(ImageReader queue){
        try(Image image=queue.acquireLatestImage()){
            if(image==null||closed||delivered||SystemClock.elapsedRealtime()-lastFrame<180)return;
            lastFrame=SystemClock.elapsedRealtime();Rect crop=image.getCropRect();Image.Plane plane=image.getPlanes()[0];
            byte[] data=CameraCredential.copyLuma(plane.getBuffer(),plane.getRowStride(),plane.getPixelStride(),crop.left,crop.top,crop.width(),crop.height());
            String token;try{token=pairing?CameraCredential.decodePairing(data,crop.width(),crop.height()):CameraCredential.decode(data,crop.width(),crop.height());}finally{Arrays.fill(data,(byte)0);}
            if(token!=null){delivered=true;main.post(new Runnable(){public void run(){if(!closed){callback.decoded(token);close();}}});}
        }catch(Exception error){if(!closed)fail();}
    }
    private void fail(){main.post(new Runnable(){public void run(){if(!closed){callback.unavailable();close();}}});}
    void close(){
        if(closed)return;closed=true;view.setSurfaceTextureListener(null);
        background.post(new Runnable(){public void run(){if(!opening)cleanup();else background.postDelayed(new Runnable(){public void run(){cleanup();}},4000);}});
    }
    private void cleanup(){
        if(session!=null){session.close();session=null;}if(camera!=null){camera.close();camera=null;}if(reader!=null){reader.close();reader=null;}if(preview!=null){preview.release();preview=null;}worker.quitSafely();
    }
    public void onSurfaceTextureAvailable(SurfaceTexture texture,int width,int height){start(texture);}
    public void onSurfaceTextureSizeChanged(SurfaceTexture texture,int width,int height){}
    public boolean onSurfaceTextureDestroyed(SurfaceTexture texture){close();return true;}
    public void onSurfaceTextureUpdated(SurfaceTexture texture){}
}
