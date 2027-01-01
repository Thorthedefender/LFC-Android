package lfc.android.api;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Round4ReservationReviewTest {
    private static final String HOLD="00000000-0000-4000-8000-000000000001";
    private static Map<String,Object> receipt(){
        Map<String,Object> row=new LinkedHashMap<>();
        row.put("status","held");row.put("reservation_id",HOLD);row.put("subtotal_minor",1000L);
        row.put("discount_minor",100L);row.put("total_minor",900L);row.put("currency","USD");
        row.put("expires_at","2027-01-15T08:05:00.000Z");return row;
    }
    private static void require(boolean ok){if(!ok)throw new AssertionError("Reservation review invariant");}
    private static void denied(String key,Object value)throws Exception{
        Map<String,Object> row=receipt();row.put(key,value);
        try{new AttendeeFlow.Reservation(row,HOLD);}catch(IOException expected){return;}
        throw new AssertionError("Accepted invalid "+key);
    }
    public static void main(String[] args)throws Exception{
        AttendeeFlow.Reservation r=new AttendeeFlow.Reservation(receipt(),HOLD);
        require(r.hold.equals(HOLD)&&r.total==900&&r.expiresAt.equals("2027-01-15T08:05:00.000Z"));
        require(r.reviewText().contains("USD 9.00")&&r.reviewText().contains("UTC")&&r.reviewText().contains("No order"));
        denied("status","expired");denied("reservation_id","00000000-0000-4000-8000-000000000002");
        denied("currency","EUR");denied("discount_minor",1100L);denied("total_minor",901L);
        denied("subtotal_minor",-1L);denied("expires_at","2027-02-30T08:05:00.000Z");
        denied("expires_at","2027-01-15T08:05:00+01:00");denied("expires_at",null);denied("extra",true);
        System.out.println("11 reservation review cases passed");
    }
}
