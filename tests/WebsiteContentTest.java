package lfc.android;

import lfc.android.api.PublicContent;
import lfc.android.api.PublicTransport;
import java.io.FileInputStream;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

public final class WebsiteContentTest {
    public static void main(String[] a)throws Exception{
        KeyStore keys=KeyStore.getInstance(KeyStore.getDefaultType());keys.load(null,null);
        try(FileInputStream in=new FileInputStream(a[3])){
            keys.setCertificateEntry("test",CertificateFactory.getInstance("X.509").generateCertificate(in));
        }
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(keys);
        SSLContext ssl=SSLContext.getInstance("TLS");ssl.init(null,tm.getTrustManagers(),null);
        PublicTransport client=new PublicTransport(a[0],ssl);
        PublicContent content=PublicContent.fetch(client,a[1],a[2]);
        PublicFeed feed=new PublicFeed(a[0],a[0],a[1],a[2],java.util.Base64.getEncoder().encodeToString(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[3]))));
        if(!feed.content().body.contains("Synthetic venue travel"))throw new AssertionError();
        if(content.pages.size()!=1||!content.pages.get(0).slug.equals("venue-travel")||
           !new EditorialContent(content).body.contains("Synthetic venue travel"))throw new AssertionError();
        try{PublicContent.fetch(client,a[1],a[4]);throw new AssertionError();}catch(java.io.IOException expected){}
        try{PublicContent.fetch(new PublicTransport(a[0],SSLContext.getDefault()),a[1],a[2]);throw new AssertionError();}catch(java.io.IOException expected){}
    }
}
