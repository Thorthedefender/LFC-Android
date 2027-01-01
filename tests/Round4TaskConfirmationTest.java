package lfc.android;

import lfc.android.api.StaffClient;
import lfc.android.api.Workboard;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Portable client on exact current owning disposable Staff HTTPS. */
public final class Round4TaskConfirmationTest {
    public static void main(String[] args)throws Exception{
        if(args.length!=7)throw new IllegalArgumentException("Expected fixture inputs");
        String ca=Base64.getEncoder().encodeToString(Files.readAllBytes(Paths.get(args[3])));
        String proof=new String(Files.readAllBytes(Paths.get(args[4])),StandardCharsets.US_ASCII);
        try(StaffClient client=new StaffClient(args[0],args[0],args[1],args[2],ca)){
            client.connect(proof,"unused-synthetic-reg-proof");
            Workboard.View view=client.workboard();
            Workboard.Task reviewed=view.tasks.stream().filter(t->t.id.equals(args[5])).findFirst().orElseThrow(()->new AssertionError("Missing reviewed fixture task"));
            boolean accepted=false;
            try{
                java.util.concurrent.atomic.AtomicInteger observations=new java.util.concurrent.atomic.AtomicInteger();
                accepted="in-progress".equals(client.advanceTask(reviewed,"in-progress",true,
                    ()->!args[6].equals("expired")&&(!args[6].equals("expiry-during-read")||observations.getAndIncrement()==0)));
            }
            catch(IOException denied){/* held by client or provider */}
            if(accepted!=args[6].equals("exact"))throw new AssertionError("Unexpected task confirmation: "+args[6]);
            System.out.println("PASS portable current Staff task confirmation "+args[6]);
        }
    }
}
