package lfc.android;

import lfc.presentation.PublicView;

/** Public-only client; attendee and staff audience are not approved. */
public final class PublicApplication {
    private final AppConfig config;
    private final PublicView view=new PublicView();

    public PublicApplication(AppConfig config) {
        if(config==null)throw new IllegalArgumentException("Configuration required");
        this.config=config;
    }

    public String title(){return view.accessibleTitle();}
    public String status(){return view.status();}
    public void suspend(){view.suspend();}
    public void resume(){view.resume();}
    public void close(){view.close();}

    public String diagnostics(){
        return "{\"service\":\"LFC-Android\",\"version\":\""+AppConfig.VERSION+
            "\",\"foundation_version\":\""+AppConfig.FOUNDATION_VERSION+
            "\",\"profile\":\""+config.profile()+"\",\"audience\":\"public-only\",\"authenticated\":false,\"network\":\"disabled\"}";
    }
}
