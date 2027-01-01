package lfc.android.api;

public final class Round4UpdateReviewLifetimeTest {
    private static final String DIGEST="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    private static LaunchUpdateNotice.Observation offer(long expires){
        return LaunchUpdateNotice.testObservation("update-available-test-only","0.1.0-dev.32",1,expires,DIGEST,DIGEST,"0.1.0-dev.31",31);
    }
    public static void main(String[] args){
        LaunchUpdateNotice.Observation row=offer(100);
        LaunchUpdateNotice.LiveReview r=row.reviewAt(99000,5000);
        check(r.fresh(true,99000,5000),"fresh at initial observation");
        check(r.fresh(true,99999,5999),"before exact deadline");
        check(!r.fresh(true,100000,6000),"wall and monotonic boundary");
        check(!r.fresh(true,99000,5000),"expired review cannot return");
        r=row.reviewAt(99000,5000);
        check(!r.fresh(true,99000,6000),"frozen wall cannot extend receipt");
        r=row.reviewAt(99000,5000);
        check(!r.fresh(true,98999,5001),"wall rollback denied");
        check(!r.fresh(true,99001,5002),"wall rollback terminal");
        r=row.reviewAt(99000,5000);
        check(!r.fresh(true,99001,4999),"elapsed rollback denied");
        r=row.reviewAt(99000,5000);
        check(!r.fresh(false,99001,5001),"profile lost");
        check(!r.fresh(true,99002,5002),"profile reselect cannot resurrect old review");
        check(!row.reviewAt(100000,5000).fresh(true,100000,5000),"receipt expired before display");
        check(!row.reviewAt(0,1).fresh(true,1,2),"invalid wall clock");
        check(!row.reviewAt(99000,-1).fresh(true,99001,0),"invalid elapsed clock");
        check(!row.reviewAt(99000,Long.MAX_VALUE).fresh(true,99000,Long.MAX_VALUE),"overflow denied");
        check(!offer(999999).reviewAt(99000,5000).fresh(true,99000,5000),"excessive observed lifetime denied");
        check(offer(Long.MAX_VALUE).reviewAt(99000,5000)==null,"invalid receipt expiry cannot create review");
        check(LaunchUpdateNotice.textOnly("Stage complete").reviewAt(99000,5000)==null,"historical text no receipt watch");
        check(row.visibleText(0).contains("No verified"),"invalid wall cannot show receipt");
        System.out.println("18 TEST offer display lifetime checks passed");
    }
}
