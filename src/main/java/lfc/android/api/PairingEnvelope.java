package lfc.android.api;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Strict ordinary synthetic QR payload. It is a proposal, not verified server trust. */
public final class PairingEnvelope {
    private static final String PREFIX="LFC-PAIR-TEST-1:";
    public final String client,origin,fingerprint;
    private String code;
    private PairingEnvelope(String client,String origin,String fingerprint,String code){
        this.client=client;this.origin=origin;this.fingerprint=fingerprint;this.code=code;
    }
    public static PairingEnvelope parse(String raw){
        if(raw==null||raw.length()>256||!raw.startsWith(PREFIX)||!raw.matches("[\\x20-\\x7e]+"))throw invalid();
        String json=raw.substring(PREFIX.length());
        Object value=Json.parse(json.getBytes(StandardCharsets.US_ASCII));
        if(!(value instanceof Map))throw invalid();
        Map<?,?> row=(Map<?,?>)value;
        if(row.size()!=4)throw invalid();
        String client=text(row,"client"),origin=text(row,"origin"),pin=text(row,"fingerprint"),code=text(row,"code");
        if(!("android-attendee".equals(client)||"android-staff".equals(client))||!pin.matches("[a-f0-9]{64}")||
           !code.matches("[A-Za-z0-9_-]{43}")||!origin.matches("https://[0-9.]+:[1-9][0-9]{0,4}"))throw invalid();
        URI uri=URI.create(origin);String host=uri.getHost();
        if(host==null||uri.getPort()<1||uri.getPort()>65535||
           !(lfc.bench.BenchProfile.privateIPv4(host)||"127.0.0.1".equals(host))||
           !origin.equals("https://"+host+":"+uri.getPort()))throw invalid();
        // Require the identical canonical layout used by the local operator;
        // all field values have a strict ASCII alphabet, so none needs escaping.
        String canonical="{\"client\":\""+client+"\",\"code\":\""+code+"\",\"fingerprint\":\""+pin+"\",\"origin\":\""+origin+"\"}";
        if(!json.equals(canonical))throw invalid();
        return new PairingEnvelope(client,origin,pin,code);
    }
    private static String text(Map<?,?> row,String key){Object v=row.get(key);if(!(v instanceof String))throw invalid();return (String)v;}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("Invalid private test pairing QR.");}
    /** In-memory single local handoff. The server still consumes and validates. */
    public synchronized String takeCode(){if(code==null)throw invalid();String result=code;code=null;return result;}
    public synchronized void discard(){code=null;}
}
