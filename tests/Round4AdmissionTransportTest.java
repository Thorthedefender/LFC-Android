package lfc.android;

import lfc.android.api.StaffClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

/** Actual native Staff TLS lane rejects a contradictory receipt. */
public final class Round4AdmissionTransportTest {
    private static String read(String path)throws Exception{return new String(Files.readAllBytes(Paths.get(path)),StandardCharsets.US_ASCII);}
    public static void main(String[] args)throws Exception{
        String ca=Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[3])));
        try(StaffClient client=new StaffClient(args[0],args[0],args[1],args[2],ca)){
            client.connect(read(args[4]),read(args[5]));
            try{client.checkIn(UUID.randomUUID().toString(),UUID.randomUUID().toString(),read(args[6]));}
            catch(IOException held){System.out.println("PASS contradictory native Staff receipt held");return;}
            throw new AssertionError("Contradictory owning receipt accepted");
        }
    }
}
