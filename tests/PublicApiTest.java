package lfc.android;

import lfc.android.api.Json;
import lfc.android.api.PublicSchedule;
import lfc.android.api.PublicTransport;
import lfc.android.api.PublicScheduleCache;
import lfc.android.api.PublicVendors;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.io.FileInputStream;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

public final class PublicApiTest {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    private static void invalid(String source){
        try{Json.parse(source.getBytes(StandardCharsets.UTF_8));throw new AssertionError();}
        catch(IllegalArgumentException ok){}
    }
    public static void main(String[] args) throws Exception{
        invalid("{\"x\":1,\"x\":2}");invalid("{\"x\":1.2}");invalid("[01]");invalid("{\"x\":\"\\uD800\"}");
        KeyStore keys=KeyStore.getInstance(KeyStore.getDefaultType());keys.load(null,null);
        try(FileInputStream in=new FileInputStream(args[2])){
            keys.setCertificateEntry("test",CertificateFactory.getInstance("X.509").generateCertificate(in));
        }
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(keys);
        SSLContext tls=SSLContext.getInstance("TLS");tls.init(null,tm.getTrustManagers(),null);
        PublicTransport client=new PublicTransport(args[0],tls);
        PublicSchedule result=PublicSchedule.fetch(client,args[1]);
        check(result.eventId.equals(args[1])&&result.eventLabel.equals("Synthetic event"));
        check(result.entries.size()==1&&result.entries.get(0).title.equals("Synthetic public panel"));
        PublicVendors vendors=PublicVendors.fetch(client,args[1]);
        check(vendors.entries.size()==1&&vendors.entries.get(0).name.equals("Synthetic artist"));
        Path root=Files.createTempDirectory("lfc-public-cache");
        try{
            PublicScheduleCache cache=new PublicScheduleCache(root);
            PublicScheduleCache.Snapshot current=cache.refresh(client,args[1],1000);
            check(!current.cached&&current.schedule.entries.size()==1);
            PublicScheduleCache.Snapshot cached=cache.refresh(new PublicTransport("https://127.0.0.1:1",tls),args[1],1001);
            check(cached.cached&&new ScheduleContent(cached).status.contains("not current"));
            try{cache.load(args[1],100000);throw new AssertionError();}catch(java.io.IOException expected){}
            Path file=root.resolve(args[1]+".schedule");
            byte[] tampered=Files.readAllBytes(file);tampered[tampered.length-1]^=1;Files.write(file,tampered);
            try{cache.load(args[1],1002);throw new AssertionError();}catch(java.io.IOException expected){}
        }finally{
            Files.deleteIfExists(root.resolve(args[1]+".schedule"));Files.deleteIfExists(root);
        }

        try{client.get("/staff/operations");throw new AssertionError();}catch(IllegalArgumentException expected){}
        try{new PublicTransport("http://127.0.0.1:1",tls);throw new AssertionError();}catch(IllegalArgumentException expected){}
        // Default OS trust must reject the synthetic self-signed server.
        try{PublicSchedule.fetch(new PublicTransport(args[0],SSLContext.getDefault()),args[1]);throw new AssertionError();}
        catch(java.io.IOException expected){}
    }
}
