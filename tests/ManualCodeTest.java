package lfc.android;
import lfc.android.api.AccountConnection;
/** Format is separate from bearer token validation in the exchange response. */
public final class ManualCodeTest {
    public static void main(String[] args){
        String longCode="0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefg";
        if(!AccountConnection.pairingCode("android-attendee","212345678")||
           !AccountConnection.pairingCode("android-staff","312345678")||
           !AccountConnection.pairingCode("android-staff",longCode)||
           AccountConnection.pairingCode("android-staff","212345678")||
           AccountConnection.pairingCode("android-attendee","312345678")||
           AccountConnection.pairingCode("android-attendee","21234567")||
           AccountConnection.pairingCode("android-attendee","２12345678")||
           AccountConnection.pairingCode("android-owner",longCode)||
           AccountConnection.pairingCode("android-attendee",null))throw new AssertionError("Pairing format");
        System.out.println("Manual attendee/staff challenge format, realm separation and legacy format passed.");
    }
}
