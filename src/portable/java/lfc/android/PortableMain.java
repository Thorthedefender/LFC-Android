package lfc.android;
import lfc.update.NativeOffer;
import lfc.update.NativeOfferSource;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Base64;

public final class PortableMain {
    public static void main(String[] args){
        try{
            if(args.length==12&&"--stage".equals(args[0])){
                NativeOfferSource source=new NativeOfferSource(args[1],args[6],"attendee-staff-android",Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[2]))));
                NativeOfferSource.StageResult offer=source.stageTest(Paths.get(args[11]).toAbsolutePath(),Files.readAllBytes(Paths.get(args[3])),args[4],args[5],args[7],args[8],Long.parseLong(args[9]),Long.parseLong(args[10]));
                if(offer.installAllowed())throw new IllegalStateException("Install gate");
                System.out.println(offer.status+" "+offer.version+" "+offer.sequence);return;
            }
            if(args.length==11&&"--offer".equals(args[0])){
                NativeOfferSource source=new NativeOfferSource(args[1],args[6],"attendee-staff-android",Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[2]))));
                NativeOffer.Verified offer=source.check(Files.readAllBytes(Paths.get(args[3])),args[4],args[5],args[7],args[8],Long.parseLong(args[9]),Long.parseLong(args[10]));
                if(offer.installAllowed())throw new IllegalStateException("Install gate");
                System.out.println(offer.status+" "+offer.version+" "+offer.sequence);return;
            }
            if(args.length>1)throw new IllegalArgumentException("Invalid arguments");
            PublicApplication application=new PublicApplication(new AppConfig(args.length==0?"local":args[0]));
            System.out.println(application.diagnostics());
            application.close();
        }catch(Exception error){
            System.err.println("Invalid development configuration");
            System.exit(2);
        }
    }
}
