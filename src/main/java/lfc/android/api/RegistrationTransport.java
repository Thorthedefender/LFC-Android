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

/** Explicit synthetic attendee endpoint, pinned CA, exact path and bounded JSON. */
final class RegistrationTransport {
    private final URI origin;
    private final SSLContext tls;
    private final String base,publicPath;
    private final java.util.function.BooleanSupplier valid;
    private AccountConnection gateway;
    RegistrationTransport(String origin,String org,String event,String ca)throws Exception{
        this(origin,org,event,ca,false,new java.util.function.BooleanSupplier(){public boolean getAsBoolean(){return true;}});
    }
    RegistrationTransport(String origin,String org,String event,String ca,boolean lan,java.util.function.BooleanSupplier valid)throws Exception{
        if(valid==null)throw new IllegalArgumentException("Missing fixture lifetime");
        this.valid=valid;

        this.origin=new URI(origin);
        if(!"https".equals(this.origin.getScheme())||!(lan?lfc.bench.BenchProfile.privateIPv4(this.origin.getHost()):"127.0.0.1".equals(this.origin.getHost()))||this.origin.getPort()<1||this.origin.getPort()>65535||
            this.origin.getRawUserInfo()!=null||this.origin.getRawQuery()!=null||this.origin.getRawFragment()!=null||!this.origin.getPath().isEmpty())
            throw new IllegalArgumentException("Test HTTPS origin required");
        id(org);id(event);
        if(ca==null||ca.length()>24000)throw new IllegalArgumentException("Invalid test certificate");
        KeyStore ks=KeyStore.getInstance(KeyStore.getDefaultType());ks.load(null,null);
        try(ByteArrayInputStream in=new ByteArrayInputStream(Base64.getDecoder().decode(ca))){
            ks.setCertificateEntry("fixture",CertificateFactory.getInstance("X.509").generateCertificate(in));
        }
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(ks);
        tls=SSLContext.getInstance("TLS");tls.init(null,tm.getTrustManagers(),null);
        String scope="/v1/orgs/"+org+"/events/"+event;
        base="/android-attendee"+scope+"/registration/";publicPath="/public"+scope+"/catalog";
    }
    RegistrationTransport(AccountConnection connection){
        if(connection==null||!"android-attendee".equals(connection.client()))throw new IllegalArgumentException("Attendee gateway required");
        this.gateway=connection;this.origin=null;this.tls=null;this.valid=connection::active;
        String scope="/v1/orgs/"+id(connection.org())+"/events/"+id(connection.event());
        base="/android-attendee"+scope+"/registration/";publicPath="/public"+scope+"/catalog";
    }
    static String id(String value){
        if(value==null||!value.matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"))throw new IllegalArgumentException("Invalid identifier");
        return value;
    }
    static String proof(String value){
        if(value==null||!value.matches("[!-~]{1,4096}"))throw new IllegalArgumentException("Invalid synthetic proof");
        return value;
    }
    Map<String,Object> catalog() throws IOException{return gateway!=null?gateway.provider("android-attendee",publicPath,null):request(publicPath,null,null);}
    Map<String,Object> post(String action,String proof,Map<String,Object> data)throws IOException{
        if(!action.matches("[a-z-]{1,40}"))throw new IllegalArgumentException("Invalid command");
        byte[] raw=CanonicalRequest.encode(data);if(gateway!=null)return gateway.provider("android-attendee",base+action,raw);
        return request(base+action,proof(proof),raw);
    }
    @SuppressWarnings("unchecked")
    private Map<String,Object> request(String path,String token,byte[] body)throws IOException{
        if(!valid.getAsBoolean())throw new IOException("Bench profile expired");
        HttpsURLConnection conn=(HttpsURLConnection)origin.resolve(path).toURL().openConnection(Proxy.NO_PROXY);
        conn.setSSLSocketFactory(tls.getSocketFactory());
        conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(3000);conn.setReadTimeout(3000);
        conn.setUseCaches(false);conn.setRequestProperty("Accept","application/json");
        try{
            if(body!=null){
                conn.setRequestMethod("POST");conn.setDoOutput(true);
                conn.setRequestProperty("Authorization","Bearer "+token);conn.setRequestProperty("Content-Type","application/json");
                conn.setFixedLengthStreamingMode(body.length);
                try(OutputStream out=conn.getOutputStream()){out.write(body);}
            }else conn.setRequestMethod("GET");
            if(conn.getResponseCode()!=200||!"application/json".equals(conn.getContentType()))throw new IOException("Registration request denied or unavailable");
            try(InputStream stream=conn.getInputStream();ByteArrayOutputStream result=new ByteArrayOutputStream()){
                byte[] buffer=new byte[4096];int n;
                while((n=stream.read(buffer))!=-1){if(result.size()+n>262144)throw new IOException("Registration response too large");result.write(buffer,0,n);}
                Object parsed=Json.parse(result.toByteArray());
                if(!(parsed instanceof Map))throw new IOException("Invalid registration response");
                return (Map<String,Object>)parsed;
            }
        }catch(IllegalArgumentException malformed){throw new IOException("Invalid registration response");}
        finally{conn.disconnect();if(body!=null)java.util.Arrays.fill(body,(byte)0);}
    }
}
