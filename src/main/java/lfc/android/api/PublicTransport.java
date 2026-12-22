package lfc.android.api;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.net.URI;

/** Test-profile fixed HTTPS origin; verified TLS, no redirects or credentials. */
public final class PublicTransport {
    private final URI origin;
    private final SSLContext context;

    public PublicTransport(String value,SSLContext context){
        try{origin=new URI(value);}catch(Exception e){throw new IllegalArgumentException("Invalid origin");}
        if(!"https".equals(origin.getScheme())||!"127.0.0.1".equals(origin.getHost())||origin.getPort()<1||origin.getPort()>65535||
            origin.getRawUserInfo()!=null||origin.getRawQuery()!=null||origin.getRawFragment()!=null||!origin.getPath().isEmpty()||context==null)
            throw new IllegalArgumentException("Test HTTPS origin required");
        this.context=context;
    }

    public Object get(String path) throws IOException {return Json.parse(getBytes(path));}

    public byte[] getBytes(String path) throws IOException {
        if(path==null||!(path.matches("/public/v1/events/[a-f0-9-]{36}/(program|vendors)")||path.matches("/public/v1/orgs/[a-f0-9-]{36}/events/[a-f0-9-]{36}/content")))throw new IllegalArgumentException("Invalid public route");
        HttpsURLConnection conn=(HttpsURLConnection)origin.resolve(path).toURL().openConnection();
        conn.setSSLSocketFactory(context.getSocketFactory());
        // Keep default strict HTTPS hostname verification.
        conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(3000);conn.setReadTimeout(3000);
        conn.setRequestMethod("GET");conn.setRequestProperty("Accept","application/json");
        try{
            if(conn.getResponseCode()!=200||!"application/json".equals(conn.getContentType()))throw new IOException("Public provider unavailable");
            try(InputStream stream=conn.getInputStream();ByteArrayOutputStream result=new ByteArrayOutputStream()){
                byte[] buffer=new byte[4096];int n;
                while((n=stream.read(buffer))!=-1){if(result.size()+n>262144)throw new IOException("Response too large");result.write(buffer,0,n);}
                return result.toByteArray();
            }
        }finally{conn.disconnect();}
    }
}
