package lfc.android;

import lfc.presentation.PublicView;

/** Portable public navigation and layout. No protected destination exists. */
public final class MobileShell {
    private final PublicView view = new PublicView();

    public enum Destination { HOME, SCHEDULE }
    private Destination last=Destination.HOME;

    public boolean navigate(Destination destination) {
        if (destination==null) return false;
        boolean accepted=view.navigate(destination==Destination.HOME?PublicView.Route.HOME:PublicView.Route.SCHEDULE);
        if(accepted)last=destination;
        return accepted;
    }

    public Destination destination() {
        PublicView.Route route=view.route();
        if(route==null)return null;
        return route==PublicView.Route.HOME?Destination.HOME:Destination.SCHEDULE;
    }

    public Destination savedDestination(){return last;}
    public void configure(int widthDp,float fontScale) {view.configure(widthDp,fontScale);}
    public boolean compact(){return view.compact();}
    public String title(){return view.accessibleTitle();}
    public String status(){return view.status();}
    public void suspend(){view.suspend();}
    public void resume(){view.resume();}
    public void close(){view.close();last=Destination.HOME;}
}
