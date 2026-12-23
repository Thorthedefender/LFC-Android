package lfc.android.api;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** Bounded QR text extraction only. Reg authoritative signature verification happens later. */
public final class CameraCredential {
    private static final int MAX_PIXELS=1280*960;
    private CameraCredential(){}
    private static void dimensions(int width,int height){
        if(width<32||height<32||width>1280||height>1280||(long)width*height>MAX_PIXELS)throw new IllegalArgumentException("Invalid bounded frame");
    }
    public static byte[] copyLuma(ByteBuffer plane,int rowStride,int pixelStride,int left,int top,int width,int height){
        dimensions(width,height);
        if(plane==null||rowStride<=0||pixelStride<=0||pixelStride>4||left<0||top<0)throw new IllegalArgumentException("Invalid luma layout");
        long first=(long)top*rowStride+(long)left*pixelStride;
        long last=first+(long)(height-1)*rowStride+(long)(width-1)*pixelStride;
        if(((long)left+width-1)*pixelStride>=rowStride||last>=plane.remaining())throw new IllegalArgumentException("Truncated image");
        ByteBuffer source=plane.duplicate();int base=source.position();byte[] out=new byte[width*height];
        for(int y=0;y<height;y++){int start=base+(int)(first+(long)y*rowStride);for(int x=0;x<width;x++)out[y*width+x]=source.get(start+x*pixelStride);}
        return out;
    }
    public static String decode(byte[] luminance,int width,int height){
        return decode(luminance,width,height,false);
    }
    public static String decodePairing(byte[] luminance,int width,int height){
        return decode(luminance,width,height,true);
    }
    private static String decode(byte[] luminance,int width,int height,boolean pairing){
        dimensions(width,height);
        if(luminance==null||luminance.length!=width*height)throw new IllegalArgumentException("Invalid frame size");
        byte[] current=luminance;int w=width,h=height;
        try{
            for(int turn=0;turn<4;turn++){
                QRCodeReader decoder=new QRCodeReader();
                try{
                    BinaryBitmap image=new BinaryBitmap(new HybridBinarizer(new PlanarYUVLuminanceSource(current,w,h,0,0,w,h,false)));
                    String result=decoder.decode(image).getText();
                    if(pairing){
                        try{PairingEnvelope parsed=PairingEnvelope.parse(result);parsed.discard();return result;}
                        catch(IllegalArgumentException unsuitable){return null;}
                    }
                    return result!=null&&result.length()<=2048&&result.matches("LFCB1\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]{86}")?result:null;
                }catch(ReaderException miss){/* try rotated pixels; no raw data is retained */}
                finally{decoder.reset();}
                if(turn==3)break;
                byte[] rotated=new byte[current.length];
                for(int y=0;y<h;y++)for(int x=0;x<w;x++)rotated[x*h+(h-1-y)]=current[y*w+x];
                if(current!=luminance)Arrays.fill(current,(byte)0);current=rotated;int next=w;w=h;h=next;
            }
            return null;
        }finally{if(current!=luminance)Arrays.fill(current,(byte)0);}
    }
}
