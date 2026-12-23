package lfc.android;
import lfc.android.api.PairingEnvelope;
import lfc.android.api.CameraCredential;
import io.nayuki.qrcodegen.QrCode;
public final class PairingQrTest {
    private static final String PIN="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String CODE="0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefg";
    private static String text(String role,String host){
        return "LFC-PAIR-TEST-1:{\"client\":\""+role+"\",\"code\":\""+CODE+"\",\"fingerprint\":\""+PIN+"\",\"origin\":\"https://"+host+":54321\"}";
    }
    private static void denied(String raw){try{PairingEnvelope.parse(raw);throw new AssertionError("Invalid pairing QR accepted");}catch(IllegalArgumentException ok){}}
    public static void main(String[] args){
        String a=text("android-attendee","192.168.1.143");
        PairingEnvelope parsed=PairingEnvelope.parse(a);
        if(!parsed.client.equals("android-attendee")||!parsed.fingerprint.equals(PIN)||!parsed.takeCode().equals(CODE))throw new AssertionError();
        try{parsed.takeCode();throw new AssertionError("Local code re-read");}catch(IllegalArgumentException ok){}
        denied(text("windows-staff","192.168.1.143"));
        denied(text("owner-android","192.168.1.143"));
        denied(text("android-staff","8.8.8.8"));
        denied(a.replace("192.168.1.143","192.168.001.143"));
        denied(a.replace("https://","http://"));denied(a+" ");denied(a.replace(CODE,"212345678"));
        denied(a.replace("\"client\":","\"client\":\"android-staff\",\"client\":"));
        denied(a.replace("\"code\":","\"bad\":0,\"code\":"));
        // Actual QR decode via the same in-process bounded image reader.
        QrCode qr=QrCode.encodeText(a,QrCode.Ecc.MEDIUM);
        int n=(qr.size+8)*4;byte[] img=new byte[n*n];
        for(int y=0;y<n;y++)for(int x=0;x<n;x++)img[y*n+x]=(byte)(qr.getModule(x/4-4,y/4-4)?0:255);
        if(!a.equals(CameraCredential.decodePairing(img,n,n))||CameraCredential.decode(img,n,n)!=null)throw new AssertionError("Pairing scanner separation");
        QrCode owner=QrCode.encodeText(text("owner-android","192.168.1.143"),QrCode.Ecc.MEDIUM);
        n=(owner.size+8)*4;img=new byte[n*n];
        for(int y=0;y<n;y++)for(int x=0;x<n;x++)img[y*n+x]=(byte)(owner.getModule(x/4-4,y/4-4)?0:255);
        if(CameraCredential.decodePairing(img,n,n)!=null)throw new AssertionError("Owner QR accepted");
        System.out.println("Strict Android ordinary QR parse, single local handoff, real pixel decode and owner/admission separation passed.");
    }
}
