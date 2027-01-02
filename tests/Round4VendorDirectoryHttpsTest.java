package lfc.android;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Base64;

public final class Round4VendorDirectoryHttpsTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError("Unexpected public vendor directory");}
    public static void main(String[] args)throws Exception{
        String cert=Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[3])));
        PublicFeed feed=new PublicFeed(args[0],args[0],args[1],args[2],cert);
        if("closed".equals(args[4])){
            try{feed.vendorDirectory();throw new AssertionError("Closed event directory returned");}
            catch(java.io.IOException expected){}
        }else if("empty".equals(args[4])){
            check(feed.vendorDirectory().body.equals("No published vendors."));
        }else{
            VendorDirectory d=feed.vendorDirectory();
            check(d.eventId.equals(args[2])&&d.body.contains("Éclair Works")&&d.body.contains("ÉCLAIR WORKS"));
            check(!d.body.contains("Pending vendor")&&!d.body.contains("Hidden allocated")&&!d.body.contains("Other event"));
            check(d.filter("éCLAIR","artist").body.contains("Éclair Works")&&!d.filter("éCLAIR","artist").body.contains("ÉCLAIR WORKS"));
            check(d.filter("","dealer").body.contains("ÉCLAIR WORKS")&&d.status.contains("2 published total"));
            check(d.filter("","artist").status.contains("1 of 1 matching vendors"));
        }
        System.out.println("Verified actual pinned Staff HTTPS directory: "+args[4]);
    }
}
