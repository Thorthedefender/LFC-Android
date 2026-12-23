package lfc.android.api;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Proxy;
import java.net.URI;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.util.function.LongSupplier;

/** One-address development account connection. Independent test CA pin, never trust-all.
 * The gateway credential stays in this memory-only session; provider proofs never enter apps.
 */
public final class AccountConnection implements AutoCloseable {
    private final URI origin;
    private final SSLContext tls;
    private final String client,realm;
    private final LongSupplier wall,tick;
    private String token,actor;
    private long expiry,deadline,fixtureEpoch,fixtureTick;
    private String org,event,device;
    private byte[] badge;
    private Set<String> lanes=Collections.emptySet();

    private AccountConnection(String endpoint,String fingerprint,String client,LongSupplier wall,LongSupplier tick)throws Exception{
        this.origin=new URI(endpoint);this.client=client;this.wall=wall;this.tick=tick;
        if(!"https".equals(origin.getScheme())||origin.getHost()==null||
           !(lfc.bench.BenchProfile.privateIPv4(origin.getHost())||"127.0.0.1".equals(origin.getHost()))||
           origin.getPort()<1||origin.getPort()>65535||origin.getRawUserInfo()!=null||origin.getRawQuery()!=null||
           origin.getRawFragment()!=null||!origin.getRawPath().isEmpty()||fingerprint==null||!fingerprint.matches("[a-f0-9]{64}")||
           wall==null||tick==null||!("android-attendee".equals(client)||"android-staff".equals(client)))
            throw new IllegalArgumentException("Explicit private HTTPS connection required.");
        realm="android-staff".equals(client)?"staff":"attendee";
        // Verify a single self-signed synthetic CA by independently provided 256-bit fingerprint.
        // HttpsURLConnection retains mandatory default hostname/SAN verification.
        X509TrustManager pinned=new X509TrustManager(){
            @Override public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            @Override public void checkClientTrusted(X509Certificate[] chain,String type)throws CertificateException{throw new CertificateException("Client certificate not accepted.");}
            @Override public void checkServerTrusted(X509Certificate[] chain,String type)throws CertificateException{
                try{
                    if(chain==null||chain.length!=1||chain[0]==null)throw new CertificateException("Exact fixture certificate required.");
                    X509Certificate c=chain[0];c.checkValidity();
                    if(c.getBasicConstraints()<0||!c.getIssuerX500Principal().equals(c.getSubjectX500Principal())||
                       !digest(c.getEncoded()).equals(fingerprint))throw new CertificateException("Independent certificate mismatch.");
                    c.verify(c.getPublicKey());
                }catch(CertificateException ex){throw ex;}
                catch(Exception ex){throw new CertificateException("Fixture certificate denied.",ex);}
            }
        };
        tls=SSLContext.getInstance("TLSv1.3");tls.init(null,new TrustManager[]{pinned},null);
    }
    public static AccountConnection pair(String endpoint,String independentFingerprint,String client,String code,
            LongSupplier wall,LongSupplier tick)throws Exception{
        if(!pairingCode(client,code))throw new IllegalArgumentException("One-time test code required.");
        AccountConnection connection=new AccountConnection(endpoint,independentFingerprint,client,wall,tick);
        try{connection.exchange(code);return connection;}
        catch(Exception ex){connection.close();throw ex;}
    }
    public static boolean pairingCode(String client,String code){
        if(code==null||!("android-attendee".equals(client)||"android-staff".equals(client)))return false;
        return code.matches("[A-Za-z0-9_-]{43}")||
            code.matches("android-attendee".equals(client)?"2[0-9]{8}":"3[0-9]{8}");
    }
    private static String digest(byte[] data)throws Exception{
        byte[] d=MessageDigest.getInstance("SHA-256").digest(data);StringBuilder out=new StringBuilder(64);
        for(byte b:d){int v=b&255;out.append("0123456789abcdef".charAt(v>>4)).append("0123456789abcdef".charAt(v&15));}return out.toString();
    }
    private static String text(Map<?,?> row,String key)throws IOException{
        Object v=row.get(key);if(!(v instanceof String))throw new IOException("Invalid connection metadata.");return (String)v;
    }
    private static long number(Map<?,?> row,String key)throws IOException{
        Object v=row.get(key);if(!(v instanceof Long))throw new IOException("Invalid connection metadata.");return (Long)v;
    }
    private static boolean id(String s){return s!=null&&s.matches("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}");}
    private static byte[] unhex(String s)throws IOException{
        if(s==null||!s.matches("[a-f0-9]{64}"))throw new IOException("Invalid public badge key.");
        byte[] result=new byte[32];for(int i=0;i<32;i++)result[i]=(byte)Integer.parseInt(s.substring(i*2,i*2+2),16);return result;
    }
    private void exchange(String code)throws IOException{
        Map<String,Object> request=new LinkedHashMap<>();request.put("code",code);
        Map<String,Object> row=call("exchange",null,CanonicalRequest.encode(request));
        if(row.size()!=5||!realm.equals(text(row,"realm"))||!("lfc-connector-"+client).equals(text(row,"audience"))||
           !id(text(row,"actor_id"))||!text(row,"access_token").matches("[A-Za-z0-9_-]{43}"))throw new IOException("Unexpected account connection.");
        actor=text(row,"actor_id");token=text(row,"access_token");expiry=number(row,"expires_at");
        long now=wall.getAsLong();if(expiry<=now||expiry-now>1600)throw new IOException("Invalid account lifetime.");
        Map<String,Object> profile=call("profile",token,null);
        if(profile.size()!=10||number(profile,"schema_version")!=1||!client.equals(text(profile,"client"))||
            number(profile,"expires_at")!=expiry)throw new IOException("Invalid scoped account profile.");
        org=text(profile,"org");event=text(profile,"event");if(!id(org)||!id(event))throw new IOException("Invalid provider scope.");
        Object rawDevice=profile.get("device");device=rawDevice==null?null:text(profile,"device");if(device!=null&&!id(device))throw new IOException("Invalid device scope.");
        Object raw=profile.get("lanes");if(!(raw instanceof List))throw new IOException("Invalid provider lanes.");
        Set<String> allowed=new HashSet<>();for(Object item:(List<?>)raw){
            if(!(item instanceof String)||!((String)item).matches("android-attendee|android-staff|android-offline|staff-public|website-public")||
                !allowed.add((String)item))throw new IOException("Invalid provider lanes.");
        }
        if(!allowed.contains(client))throw new IOException("Missing owning lane.");
        lanes=Collections.unmodifiableSet(allowed);
        Object rawBadge=profile.get("badge_key");if(rawBadge!=null)badge=unhex(text(profile,"badge_key"));
        fixtureEpoch=number(profile,"fixture_epoch");long remaining=number(profile,"remaining_bench_seconds");
        now=wall.getAsLong();if(fixtureEpoch<=0||remaining<1||remaining>900||expiry<=now)throw new IOException("Invalid fixture lifetime.");
        fixtureTick=tick.getAsLong();deadline=fixtureTick+Math.min(remaining,expiry-now)*1000;
    }
    public synchronized boolean active(){return token!=null&&wall.getAsLong()<expiry&&tick.getAsLong()>=fixtureTick&&tick.getAsLong()<deadline;}
    public String client(){return client;}public String actor(){return actor;}public String org(){return org;}public String event(){return event;}
    public String device(){return device;}public boolean lane(String name){return lanes.contains(name);}
    public byte[] badgeKey(){return badge==null?null:badge.clone();}
    public long fixtureClock(){if(!active())throw new IllegalStateException("Account connection expired.");return fixtureEpoch+(tick.getAsLong()-fixtureTick)/1000;}
    synchronized Map<String,Object> provider(String lane,String path,byte[] body)throws IOException{
        if(!active()||!lanes.contains(lane)||path==null||!path.startsWith("/")||path.startsWith("//")||path.length()>512||
            !path.matches("/[a-zA-Z0-9_./-]+"))throw new IOException("Provider route unavailable.");
        return call("provider/"+lane+path,token,body);
    }
    synchronized byte[] publicBytes(String lane,String path,String type,int max)throws IOException{
        if(!active()||!lanes.contains(lane)||!("staff-public".equals(lane)||"website-public".equals(lane))||
            !path.matches("/[a-zA-Z0-9_./-]+")||path.length()>512||
            !("application/json".equals(type)&&max==262144||"image/png".equals(type)&&max==8*1024*1024))throw new IOException("Public route unavailable.");
        HttpsURLConnection c=(HttpsURLConnection)origin.resolve("/connection/v1/public/provider/"+lane+path).toURL().openConnection(Proxy.NO_PROXY);
        c.setSSLSocketFactory(new AccountTls13(tls.getSocketFactory()));c.setInstanceFollowRedirects(false);c.setConnectTimeout(3000);c.setReadTimeout(5000);c.setUseCaches(false);
        c.setRequestMethod("GET");c.setRequestProperty("Accept",type);
        try{
            if(c.getResponseCode()!=200||!type.equals(c.getContentType()))throw new IOException("Public provider unavailable.");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(out.size()+n>max)throw new IOException("Public response too large.");out.write(buf,0,n);}
                return out.toByteArray();
            }
        }finally{c.disconnect();}
    }
    @SuppressWarnings("unchecked")
    private Map<String,Object> call(String route,String proof,byte[] body)throws IOException{
        HttpsURLConnection c=(HttpsURLConnection)origin.resolve("/connection/v1/"+client+"/"+route).toURL().openConnection(Proxy.NO_PROXY);
        c.setSSLSocketFactory(new AccountTls13(tls.getSocketFactory()));c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(3000);c.setReadTimeout(5000);c.setUseCaches(false);c.setRequestProperty("Accept","application/json");
        if(proof!=null)c.setRequestProperty("Authorization","Bearer "+proof);
        try{
            if(body!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");c.setFixedLengthStreamingMode(body.length);
                try(OutputStream out=c.getOutputStream()){out.write(body);}
            }else c.setRequestMethod("GET");
            if(c.getResponseCode()!=200||!"application/json".equals(c.getContentType()))throw new IOException("Verified account request denied.");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(out.size()+n>262144)throw new IOException("Response too large.");out.write(buf,0,n);}
                Object parsed=Json.parse(out.toByteArray());if(!(parsed instanceof Map))throw new IOException("Invalid response.");
                return (Map<String,Object>)parsed;
            }
        }catch(IllegalArgumentException invalid){throw new IOException("Invalid connection response.",invalid);}
        finally{c.disconnect();if(body!=null)java.util.Arrays.fill(body,(byte)0);}
    }
    private synchronized void clear(){token=null;actor=null;deadline=expiry=0;fixtureEpoch=fixtureTick=0;badge=null;lanes=Collections.emptySet();}
    @Override public synchronized void close(){
        String current=token;clear();if(current!=null)try{call("logout",current,CanonicalRequest.encode(Collections.<String,Object>emptyMap()));}
        catch(IOException unavailable){/* Local access is cleared, bounded server expiry remains. */}
    }
}
