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
    private final boolean localAttendee;
    private String handle;
    private final LongSupplier wall,tick;
    private String token,actor;
    private long expiry,deadline,fixtureEpoch,fixtureTick;
    private String org,event,device;
    private byte[] badge;
    private Set<String> lanes=Collections.emptySet();

    private AccountConnection(String endpoint,String fingerprint,String client,LongSupplier wall,LongSupplier tick,boolean localAttendee)throws Exception{
        this.origin=new URI(endpoint);this.client=client;this.wall=wall;this.tick=tick;this.localAttendee=localAttendee;
        if(!"https".equals(origin.getScheme())||origin.getHost()==null||
           !(lfc.bench.BenchProfile.privateIPv4(origin.getHost())||"127.0.0.1".equals(origin.getHost()))||
           origin.getPort()<1||origin.getPort()>65535||origin.getRawUserInfo()!=null||origin.getRawQuery()!=null||
           origin.getRawFragment()!=null||!origin.getRawPath().isEmpty()||fingerprint==null||!fingerprint.matches("[a-f0-9]{64}")||
           wall==null||tick==null||!("android-attendee".equals(client)||"android-staff".equals(client))||(localAttendee&&!"android-attendee".equals(client)))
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
        AccountConnection connection=new AccountConnection(endpoint,independentFingerprint,client,wall,tick,false);
        try{connection.exchange(code);return connection;}
        catch(Exception ex){connection.close();throw ex;}
    }
    /** Exact reviewed private synthetic account lane. No fallback to pairing or public issuer. */
    public static void createLocalAttendee(String endpoint,String pin,String handle,char[] password,
            LongSupplier wall,LongSupplier tick)throws Exception{
        AccountConnection c=null;
        try{
            c=new AccountConnection(endpoint,pin,"android-attendee",wall,tick,true);
            c.localStatus();
            Map<String,Object> data=credentialFields(handle,password);
            Map<String,Object> reply=c.call("local-account/create",null,CanonicalRequest.encode(data,4096),201);
            if(reply.size()!=1||!"created".equals(reply.get("state")))throw new IOException("Unknown synthetic account creation outcome.");
        } finally {if(password!=null)java.util.Arrays.fill(password,'\0');if(c!=null)c.close();}
    }
    public static AccountConnection loginLocalAttendee(String endpoint,String pin,String handle,char[] password,
            LongSupplier wall,LongSupplier tick)throws Exception{
        AccountConnection c=null;boolean success=false;
        try{
            c=new AccountConnection(endpoint,pin,"android-attendee",wall,tick,true);
            c.localStatus();
            Map<String,Object> row=c.call("local-account/login",null,CanonicalRequest.encode(credentialFields(handle,password),4096));
            String token=text(row,"access_token");
            if(!token.matches("[A-Za-z0-9_-]{43}"))throw new IOException("Invalid account proof.");
            c.token=token;c.acceptLocal(row,true);
            if(!c.handle.equals(handle.toLowerCase(java.util.Locale.ROOT)))throw new IOException("Wrong attendee account.");
            c.verifyLocalAccount();
            success=true;return c;
        } finally {if(password!=null)java.util.Arrays.fill(password,'\0');if(!success&&c!=null)c.close();}
    }
    static String passphrase(char[] value){
        if(value==null||value.length<15||value.length>256)throw new IllegalArgumentException("Use a synthetic passphrase of 15–128 characters.");
        String password=new String(value);
        String normalized=java.text.Normalizer.normalize(password,java.text.Normalizer.Form.NFC);
        int count=normalized.codePointCount(0,normalized.length());
        if(count<15||count>128||normalized.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>512)
            throw new IllegalArgumentException("Use a synthetic passphrase of 15–128 characters.");
        return normalized;
    }
    private static Map<String,Object> credentialFields(String handle,char[] password){
        if(handle==null||!handle.toLowerCase(java.util.Locale.ROOT).matches("test-[a-z0-9][a-z0-9._-]{2,31}"))
            throw new IllegalArgumentException("Use a synthetic test- handle, not a real email.");
        Map<String,Object> data=new LinkedHashMap<>();data.put("handle",handle.toLowerCase(java.util.Locale.ROOT));
        data.put("password",passphrase(password));return data;
    }
    private void localStatus()throws IOException{
        Map<String,Object> row=call("local-account/status",null,null);
        Object raw=row.get("scope");
        if(!localAttendee||row.size()!=7||!"synthetic-test".equals(row.get("profile"))||
            !"android-attendee".equals(row.get("client"))||!"attendee".equals(row.get("realm"))||
            !Boolean.TRUE.equals(row.get("account_login"))||!Boolean.FALSE.equals(row.get("session_persistent"))||
            !Boolean.FALSE.equals(row.get("production_authorized"))||!(raw instanceof Map))
            throw new IOException("Reviewed synthetic account lane unavailable.");
        Map<?,?> scope=(Map<?,?>)raw;
        if(scope.size()!=2||!id(text(scope,"org"))||!id(text(scope,"event")))throw new IOException("Invalid attendee scope.");
        org=text(scope,"org");event=text(scope,"event");
    }
    private void acceptLocal(Map<String,Object> row,boolean initial)throws IOException{
        String a=text(row,"actor_id"),h=text(row,"handle");
        long epoch=number(row,"fixture_epoch"),limit=number(row,"expires_at_epoch"),remaining=number(row,"remaining_seconds");
        if(!localAttendee||row.size()!=(initial?11:10)||!id(a)||!h.matches("test-[a-z0-9][a-z0-9._-]{2,31}")||
           !org.equals(text(row,"org"))||!event.equals(text(row,"event"))||!client.equals(text(row,"client"))||
           !realm.equals(text(row,"realm"))||epoch<=0||limit<=epoch||limit-epoch>900||remaining<1||remaining>limit-epoch)
            throw new IOException("Invalid bounded attendee account metadata.");
        byte[] b=unhex(text(row,"badge_key"));long t=tick.getAsLong();
        if(initial){
            actor=a;handle=h;expiry=limit;fixtureEpoch=epoch;fixtureTick=t;deadline=t+remaining*1000;badge=b;
            Set<String> publicLanes=new HashSet<>();Collections.addAll(publicLanes,"android-attendee","staff-public","website-public");
            lanes=Collections.unmodifiableSet(publicLanes);
        }else{
            if(!a.equals(actor)||!h.equals(handle)||limit!=expiry||!java.util.Arrays.equals(b,badge)||t<fixtureTick||
                epoch<fixtureEpoch||Math.abs(epoch-(fixtureEpoch+(t-fixtureTick)/1000))>5)
                throw new IOException("Attendee account scope changed.");
            // An authenticated fresh owning context can advance the bounded
            // fixture sample, never roll it back or extend local access.
            long projected=fixtureEpoch+(t-fixtureTick)/1000;
            if(epoch>projected){fixtureEpoch=epoch;fixtureTick=t;}
            deadline=Math.min(deadline,t+remaining*1000);
        }
    }
    public boolean localAttendee(){return localAttendee;}
    public synchronized String localHandle(){return active()&&localAttendee?handle:"";}
    public synchronized void verifyLocalAccount()throws IOException{
        if(!active()||!localAttendee)throw new IOException("Fresh attendee account required.");
        acceptLocal(call("local-account/account",token,CanonicalRequest.encode(Collections.<String,Object>emptyMap())),false);
    }
    public synchronized void changeLocalPassword(char[] current,char[] next)throws IOException{
        try{
            if(!localAttendee||!active())throw new IOException("Fresh attendee account required.");
            Map<String,Object> data=new LinkedHashMap<>();data.put("current_password",passphrase(current));data.put("new_password",passphrase(next));
            Map<String,Object> result=call("local-account/change-password",token,CanonicalRequest.encode(data,4096));
            if(result.size()!=2||!"password-changed".equals(result.get("state"))||!Boolean.TRUE.equals(result.get("login_required")))
                throw new IOException("Password change outcome unconfirmed.");
        }finally{
            if(current!=null)java.util.Arrays.fill(current,'\0');if(next!=null)java.util.Arrays.fill(next,'\0');
            if(localAttendee)close();
        }
    }
    private static final String RECOVERY_CONTRACT="b0c8e2685ca7263fb6ead6425b63d7decb73bf3c179ea60d0fb9754f1e0d9dbb";
    private void recoveryStatus()throws IOException{
        Map<String,Object> row=call("local-recovery/status",null,null);
        Object raw=row.get("scope");
        if(!localAttendee||row.size()!=6||!"synthetic-test".equals(row.get("profile"))||
           !"android-attendee".equals(row.get("client"))||!"attendee".equals(row.get("realm"))||
           !RECOVERY_CONTRACT.equals(row.get("contract_sha256"))||!Boolean.FALSE.equals(row.get("production_authorized"))||
           !(raw instanceof Map))throw new IOException("Optional TEST attendee recovery unavailable.");
        Map<?,?> scope=(Map<?,?>)raw;
        if(scope.size()!=2||!org.equals(text(scope,"org"))||!event.equals(text(scope,"event")))
            throw new IOException("Unexpected recovery scope.");
    }
    /** Returns a one-display code to explicit UI; never stored in the connection. Caller must wipe. */
    public synchronized char[] issueLocalRecovery(char[] current)throws IOException{
        try{
            if(!localAttendee||!active())throw new IOException("Fresh attendee account required.");
            verifyLocalAccount();recoveryStatus();
            Map<String,Object> data=new LinkedHashMap<>();data.put("current_password",passphrase(current));
            Map<String,Object> reply=call("local-recovery/issue",token,CanonicalRequest.encode(data,4096));
            String code=text(reply,"recovery_code");long expiry=number(reply,"expires_at_epoch"),now=fixtureClock();
            if(reply.size()!=3||!client.equals(reply.get("client"))||!code.matches("[A-Za-z0-9_-]{43}")||
               expiry<=now||expiry-now>604805)throw new IOException("Unknown recovery issue outcome.");
            return code.toCharArray();
        }finally{if(current!=null)java.util.Arrays.fill(current,'\0');}
    }
    /** Exact TEST native recovery cannot use a browser/paired or Staff proof. No automatic retry. */
    public static void recoverLocalAttendee(String endpoint,String pin,String handle,char[] code,char[] next,
            LongSupplier wall,LongSupplier tick)throws Exception{
        AccountConnection c=null;
        try{
            if(code==null||!new String(code).matches("[A-Za-z0-9_-]{43}"))throw new IllegalArgumentException("Exact one-use native recovery code required.");
            c=new AccountConnection(endpoint,pin,"android-attendee",wall,tick,true);
            c.localStatus();c.recoveryStatus();
            Map<String,Object> fields=credentialFields(handle,next);
            Map<String,Object> body=new LinkedHashMap<>();body.put("handle",fields.get("handle"));
            body.put("new_password",fields.get("password"));body.put("recovery_code",new String(code));
            Map<String,Object> reply=c.call("local-recovery/recover",null,CanonicalRequest.encode(body,4096));
            if(reply.size()!=2||!"password-recovered".equals(reply.get("state"))||!Boolean.TRUE.equals(reply.get("login_required")))
                throw new IOException("Recovery outcome unconfirmed.");
        }finally{
            if(code!=null)java.util.Arrays.fill(code,'\0');if(next!=null)java.util.Arrays.fill(next,'\0');if(c!=null)c.close();
        }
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
    public synchronized boolean active(){return token!=null&&(localAttendee||wall.getAsLong()<expiry)&&tick.getAsLong()>=fixtureTick&&tick.getAsLong()<deadline;}
    public String client(){return client;}public String actor(){return actor;}public String org(){return org;}public String event(){return event;}
    public String device(){return device;}public boolean lane(String name){return lanes.contains(name);}
    public byte[] badgeKey(){return badge==null?null:badge.clone();}
    public synchronized long fixtureClock(){if(!active())throw new IllegalStateException("Account connection expired.");return fixtureEpoch+(tick.getAsLong()-fixtureTick)/1000;}
    synchronized Map<String,Object> provider(String lane,String path,byte[] body)throws IOException{
        if(!active()||!lanes.contains(lane)||path==null||!path.startsWith("/")||path.startsWith("//")||path.length()>512||
            !path.matches("/[a-zA-Z0-9_./-]+"))throw new IOException("Provider route unavailable.");
        if(localAttendee){
            String scope="/v1/orgs/"+org+"/events/"+event;
            if(!"android-attendee".equals(lane))throw new IOException("Local attendee scope only.");
            if(body==null&&path.equals("/public"+scope+"/catalog"))
                return request("/connection/v1/public/provider/android-attendee"+path,null,null,200);
            String base="/android-attendee"+scope+"/registration/";
            if(body==null||!path.startsWith(base)||!path.substring(base.length()).matches(
                "profile-current|profile-create|history|reserve|cart-create|cart-add|cart-remove|checkout|test-payment|badge-issue|order-lines|receipt"))
                throw new IOException("Exact local attendee registration command required.");
            String command=path.substring(base.length());
            Map<String,Object> response=call("local-account/registration/"+command,token,body);
            // Issue may cross a provider whole-second boundary. Re-sample
            // the authenticated, same-account clock after this exact owning
            // operation, before the strict badge verifier sees the credential.
            // Cached or arbitrary credentials get no acceptance tolerance.
            if("badge-issue".equals(command))verifyLocalAccount();
            return response;
        }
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
    /** Transport only; local Staff proofs cannot enter the paired RuntimeBench lanes. */
    static AccountConnection localStaffTransport(String endpoint,String pin,LongSupplier wall,LongSupplier tick)throws Exception{
        return new AccountConnection(endpoint,pin,"android-staff",wall,tick,false);
    }
    synchronized Map<String,Object> localStaffRequest(String route,String proof,byte[] body)throws IOException{
        if(!"android-staff".equals(client)||token!=null||
           !route.matches("status|login|account|logout|change-password|console/session-info|console/shifts|console/shift-apply")||
           ("status".equals(route)!=(body==null))||
           (("status".equals(route)||"login".equals(route))!=(proof==null))||
           (proof!=null&&!proof.matches("[A-Za-z0-9_-]{43}")))
            throw new IOException("Exact native Staff lane required.");
        return call("local-account/"+route,proof,body);
    }
    synchronized Map<String,Object> localStaffRecoveryRequest(String route,String proof,byte[] body)throws IOException{
        if(!"android-staff".equals(client)||token!=null||!route.matches("status|issue|recover")||
            ("status".equals(route)!=(body==null))||("issue".equals(route)!=(proof!=null))||
            (proof!=null&&!proof.matches("[A-Za-z0-9_-]{43}")))throw new IOException("Exact private Staff recovery lane required.");
        return call("local-recovery/"+route,proof,body);
    }
    private Map<String,Object> call(String route,String proof,byte[] body)throws IOException{return call(route,proof,body,200);}
    private Map<String,Object> call(String route,String proof,byte[] body,int expected)throws IOException{
        return request("/connection/v1/"+client+"/"+route,proof,body,expected);
    }
    @SuppressWarnings("unchecked")
    private Map<String,Object> request(String path,String proof,byte[] body,int expected)throws IOException{
        HttpsURLConnection c=null;
        try{
            c=(HttpsURLConnection)origin.resolve(path).toURL().openConnection(Proxy.NO_PROXY);
            c.setSSLSocketFactory(new AccountTls13(tls.getSocketFactory()));c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(3000);c.setReadTimeout(5000);c.setUseCaches(false);c.setRequestProperty("Accept","application/json");
            if(proof!=null)c.setRequestProperty("Authorization","Bearer "+proof);
            if(body!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");c.setFixedLengthStreamingMode(body.length);
                try(OutputStream out=c.getOutputStream()){out.write(body);}
            }else c.setRequestMethod("GET");
            if(c.getResponseCode()!=expected||!"application/json".equals(c.getContentType()))throw new IOException("Verified account request denied.");
            if((path.startsWith("/connection/v1/android-attendee/local-recovery/")||path.startsWith("/connection/v1/android-staff/local-recovery/"))&&
               (!"no-store".equals(c.getHeaderField("Cache-Control"))||c.getHeaderField("Location")!=null||c.getHeaderField("Set-Cookie")!=null))
                throw new IOException("Unexpected recovery response.");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(out.size()+n>262144)throw new IOException("Response too large.");out.write(buf,0,n);}
                Object parsed=Json.parse(out.toByteArray());if(!(parsed instanceof Map))throw new IOException("Invalid response.");
                return (Map<String,Object>)parsed;
            }
        }catch(IllegalArgumentException invalid){throw new IOException("Invalid connection response.",invalid);}
        finally{if(c!=null)c.disconnect();if(body!=null)java.util.Arrays.fill(body,(byte)0);}
    }
    private synchronized void clear(){token=null;actor=null;handle=null;deadline=expiry=0;fixtureEpoch=fixtureTick=0;badge=null;lanes=Collections.emptySet();}
    @Override public synchronized void close(){
        String current=token;clear();if(current!=null)try{call(localAttendee?"local-account/logout":"logout",current,CanonicalRequest.encode(Collections.<String,Object>emptyMap()));}
        catch(IOException unavailable){/* Local access is cleared, bounded server expiry remains. */}
    }
}
