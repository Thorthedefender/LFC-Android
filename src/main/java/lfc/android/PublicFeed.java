package lfc.android;

import lfc.android.api.PublicContent;
import lfc.android.api.PublicScheduleCache;
import lfc.android.api.PublicTransport;
import lfc.android.api.PublicVendors;
import java.nio.file.Path;
import java.io.ByteArrayInputStream;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.util.Base64;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/** Test fixture feed uses one explicit certificate and event; no credentials. */
public final class PublicFeed {
    private final PublicTransport staff,website;
    private final String org,event;
    public PublicFeed(String staffOrigin,String websiteOrigin,String org,String event,String certificateBase64)throws Exception{
        if(!validId(org)||!validId(event)||certificateBase64.length()>24000)throw new IllegalArgumentException("Invalid test feed");
        SSLContext tls=tls(certificateBase64);
        staff=new PublicTransport(staffOrigin,tls);website=new PublicTransport(websiteOrigin,tls);
        this.org=org;this.event=event;
    }
    public PublicFeed(lfc.android.api.BenchSession scope,java.util.function.BooleanSupplier valid)throws Exception{
        lfc.bench.BenchProfile p=scope.profile();SSLContext tls=tls(p.certificateBase64());
        staff=new PublicTransport(scope,"port_staff_public",tls,valid);website=new PublicTransport(scope,"port_website_public",tls,valid);
        org=p.org();event=p.event();
    }
    public PublicFeed(lfc.android.api.AccountConnection c){
        org=c.org();event=c.event();staff=new PublicTransport(c,"staff-public");website=new PublicTransport(c,"website-public");
    }
    private static SSLContext tls(String certificateBase64)throws Exception{
        if(certificateBase64==null||certificateBase64.length()>24000)throw new IllegalArgumentException("Invalid certificate");
        KeyStore ks=KeyStore.getInstance(KeyStore.getDefaultType());ks.load(null,null);
        try(ByteArrayInputStream in=new ByteArrayInputStream(Base64.getDecoder().decode(certificateBase64))){
            ks.setCertificateEntry("fixture",CertificateFactory.getInstance("X.509").generateCertificate(in));
        }
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(ks);
        SSLContext tls=SSLContext.getInstance("TLS");tls.init(null,tm.getTrustManagers(),null);
        return tls;
    }
    private static boolean validId(String id){return id!=null&&id.matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");}
    public PublicContent published()throws Exception{return PublicContent.fetch(website,org,event);}
    public EditorialContent content()throws Exception{return new EditorialContent(published());}
    public byte[] media(PublicContent.Media asset)throws Exception{if(!asset.path.equals("/events/"+org+"/"+event+"/media/"+asset.id+".png"))throw new IllegalArgumentException("Wrong scope");return website.getImage(asset);}
    public ScheduleContent schedule(Path cache,long epoch)throws Exception{return new ScheduleContent(new PublicScheduleCache(cache).refresh(staff,event,epoch));}
    public String vendors()throws Exception{
        StringBuilder b=new StringBuilder();
        for(PublicVendors.Entry entry:PublicVendors.fetch(staff,event).entries){
            if(b.length()+entry.name.length()>60000)break;
            b.append(entry.name).append(" (").append(entry.kind).append(")\n");
        }
        return b.length()==0?"No published vendors.":b.toString();
    }
}
