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
    private final java.util.function.BooleanSupplier valid;
    private AccountConnection gateway;
    private String lane;

    public PublicTransport(String value,SSLContext context){this(value,context,false,new java.util.function.BooleanSupplier(){public boolean getAsBoolean(){return true;}});}
    public PublicTransport(BenchSession scope,String port,SSLContext context,java.util.function.BooleanSupplier valid)throws Exception{
        this(scope.profile().origin(port),context,true,valid);
    }
    private PublicTransport(String value,SSLContext context,boolean lan,java.util.function.BooleanSupplier valid){
        try{origin=new URI(value);}catch(Exception e){throw new IllegalArgumentException("Invalid origin");}
        if(!"https".equals(origin.getScheme())||!(lan?lfc.bench.BenchProfile.privateIPv4(origin.getHost()):"127.0.0.1".equals(origin.getHost()))||origin.getPort()<1||origin.getPort()>65535||
            origin.getRawUserInfo()!=null||origin.getRawQuery()!=null||origin.getRawFragment()!=null||!origin.getPath().isEmpty()||context==null||valid==null)
            throw new IllegalArgumentException("Test HTTPS origin required");
        this.context=context;this.valid=valid;
    }

    public PublicTransport(AccountConnection connection,String lane){
        if(connection==null||!("staff-public".equals(lane)||"website-public".equals(lane))||!connection.lane(lane))
            throw new IllegalArgumentException("Public gateway lane unavailable.");
        this.gateway=connection;this.lane=lane;this.origin=null;this.context=null;this.valid=connection::active;
    }
    public Object get(String path) throws IOException {return Json.parse(getBytes(path));}

    public byte[] getBytes(String path) throws IOException {
        if(path==null||!(path.matches("/public/v1/events/[a-f0-9-]{36}/(program|vendors)")||path.matches("/public/v1/orgs/[a-f0-9-]{36}/events/[a-f0-9-]{36}/content")))throw new IllegalArgumentException("Invalid public route");
        return bytes(path,"application/json",262144);
    }
    public byte[] getImage(PublicContent.Media asset) throws IOException {
        if(asset==null||!asset.path.matches("/events/[a-f0-9-]{36}/[a-f0-9-]{36}/media/[a-f0-9-]{36}\\.png"))throw new IllegalArgumentException("Invalid media path");
        byte[] raw=bytes(asset.path,"image/png",8*1024*1024);
        if(raw.length<33||raw[0]!=(byte)137||raw[1]!=80||raw[2]!=78||raw[3]!=71||raw[4]!=13||raw[5]!=10||raw[6]!=26||raw[7]!=10
            ||raw[12]!=73||raw[13]!=72||raw[14]!=68||raw[15]!=82)throw new IOException("Invalid PNG");
        java.nio.ByteBuffer header=java.nio.ByteBuffer.wrap(raw);int width=header.getInt(16),height=header.getInt(20);
        if(width<1||width>2048||height<1||height>2048)throw new IOException("Invalid PNG dimensions");
        return raw;
    }
    private byte[] bytes(String path,String type,int max) throws IOException {
        if(!valid.getAsBoolean())throw new IOException("Bench profile expired");
        if(gateway!=null)return gateway.publicBytes(lane,path,type,max);
        HttpsURLConnection conn=(HttpsURLConnection)origin.resolve(path).toURL().openConnection(java.net.Proxy.NO_PROXY);
        conn.setSSLSocketFactory(context.getSocketFactory());
        // Keep default strict HTTPS hostname verification.
        conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(3000);conn.setReadTimeout(3000);
        conn.setRequestMethod("GET");conn.setRequestProperty("Accept",type);
        try{
            if(conn.getResponseCode()!=200||!type.equals(conn.getContentType()))throw new IOException("Public provider unavailable");
            try(InputStream stream=conn.getInputStream();ByteArrayOutputStream result=new ByteArrayOutputStream()){
                byte[] buffer=new byte[4096];int n;
                while((n=stream.read(buffer))!=-1){if(result.size()+n>max)throw new IOException("Response too large");result.write(buffer,0,n);}
                return result.toByteArray();
            }
        }finally{conn.disconnect();}
    }
}
