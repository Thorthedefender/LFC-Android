package lfc.android;

public final class MobileShellTest {
    private static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args){
        MobileShell view=new MobileShell();
        check(view.destination()==MobileShell.Destination.HOME);
        view.configure(360,1f);check(view.compact());
        view.configure(900,1f);check(!view.compact());
        view.configure(900,2f);check(view.compact());
        check(view.navigate(MobileShell.Destination.SCHEDULE));
        check(view.title().equals("Schedule")&&view.status().equals("Data unavailable"));
        view.suspend();check(view.savedDestination()==MobileShell.Destination.SCHEDULE);check(view.destination()==null&&!view.navigate(MobileShell.Destination.HOME));
        view.resume();check(view.destination()==MobileShell.Destination.SCHEDULE);
        check(!view.navigate(null));
        view.close();check(view.destination()==null);
    }
}
