package lfc.android.api;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Proxy;
import java.net.URI;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.util.Base64;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/** Explicit local Android staff endpoint. No cookie, redirects, arbitrary path or credential URL. */
final class StaffTransport {
    private final URI origin;
    private final SSLContext tls;
    private final String scope;
    private final java.util.function.BooleanSupplier valid;
    private AccountConnection gateway;
    StaffTransport(String origin,String org,String event,String ca)throws Exception{
        this(origin,org,event,ca,false,new java.util.function.BooleanSupplier(){public boolean getAsBoolean(){return true;}});
    }
    StaffTransport(String origin,String org,String event,String ca,boolean lan,java.util.function.BooleanSupplier valid)throws Exception{
        if(valid==null)throw new IllegalArgumentException("Missing fixture lifetime");
        this.valid=valid;

        this.origin=new URI(origin);
        if(!"https".equals(this.origin.getScheme())||!(lan?lfc.bench.BenchProfile.privateIPv4(this.origin.getHost()):"127.0.0.1".equals(this.origin.getHost()))||this.origin.getPort()<1||this.origin.getPort()>65535||
              this.origin.getRawUserInfo()!=null||this.origin.getRawQuery()!=null||this.origin.getRawFragment()!=null||!this.origin.getPath().isEmpty())
            throw new IllegalArgumentException("Test HTTPS origin required");
        scope="/android-staff/v1/orgs/"+RegistrationTransport.id(org)+"/events/"+RegistrationTransport.id(event);
        if(ca==null||ca.length()>24000)throw new IllegalArgumentException("Invalid certificate");
        KeyStore store=KeyStore.getInstance(KeyStore.getDefaultType());store.load(null,null);
        try(ByteArrayInputStream in=new ByteArrayInputStream(Base64.getDecoder().decode(ca))){
            store.setCertificateEntry("fixture",CertificateFactory.getInstance("X.509").generateCertificate(in));
        }
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(store);
        tls=SSLContext.getInstance("TLS");tls.init(null,tm.getTrustManagers(),null);
    }
    StaffTransport(AccountConnection connection){
        if(connection==null||!"android-staff".equals(connection.client()))throw new IllegalArgumentException("Staff gateway required");
        gateway=connection;origin=null;tls=null;valid=connection::active;
        scope="/android-staff/v1/orgs/"+RegistrationTransport.id(connection.org())+"/events/"+RegistrationTransport.id(connection.event());
    }
    Map<String,Object> console(String command,String staff,String reg,Map<String,Object> data)throws IOException{
        if(!command.matches("session-info|shifts|shift-apply|desk|program-admin|vendor-admin|operations-dashboard|task-advance"))throw new IllegalArgumentException("Invalid staff command");
        byte[] body=CanonicalRequest.encode(data,32768);
        if(gateway!=null)return gateway.provider("android-staff",scope+"/console/"+command,body);
        return request(scope+"/console/"+command,staff,reg,body);
    }
    Map<String,Object> offline(String device,String command,String staff,String reg,Map<String,Object> data)throws IOException{
        if(!command.matches("enroll|lease|sync|revoke")||(gateway==null&&reg==null))throw new IllegalArgumentException("Invalid offline command");
        byte[] body=CanonicalRequest.encode(data);String path=scope+"/offline-console/"+RegistrationTransport.id(device)+"/"+command;
        if(gateway!=null)return gateway.provider("android-offline",path,body);
        return request(path,staff,reg,body);
    }
    @SuppressWarnings("unchecked")
    private Map<String,Object> request(String path,String staff,String reg,byte[] body)throws IOException{
        if(!valid.getAsBoolean())throw new IOException("Bench profile expired");
        HttpsURLConnection conn=(HttpsURLConnection)origin.resolve(path).toURL().openConnection(Proxy.NO_PROXY);
        conn.setSSLSocketFactory(tls.getSocketFactory());conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(3000);conn.setReadTimeout(3000);
        conn.setUseCaches(false);conn.setRequestProperty("Accept","application/json");
        try{
            conn.setRequestMethod("POST");conn.setDoOutput(true);
            conn.setRequestProperty("Authorization","Bearer "+RegistrationTransport.proof(staff));
            if(reg!=null)conn.setRequestProperty("X-LFC-Reg-Proof",RegistrationTransport.proof(reg));
            conn.setRequestProperty("Content-Type","application/json");conn.setFixedLengthStreamingMode(body.length);
            try(OutputStream out=conn.getOutputStream()){out.write(body);}
            if(conn.getResponseCode()!=200||!"application/json".equals(conn.getContentType()))throw new IOException("Staff request denied or unavailable");
            try(InputStream stream=conn.getInputStream();ByteArrayOutputStream result=new ByteArrayOutputStream()){
                byte[] buffer=new byte[4096];int n;
                while((n=stream.read(buffer))!=-1){if(result.size()+n>262144)throw new IOException("Staff response too large");result.write(buffer,0,n);}
                Object parsed=Json.parse(result.toByteArray());if(!(parsed instanceof Map))throw new IOException("Invalid staff response");
                return (Map<String,Object>)parsed;
            }
        }catch(IllegalArgumentException invalid){throw new IOException("Invalid staff response");}
        finally{conn.disconnect();java.util.Arrays.fill(body,(byte)0);}
    }
}
