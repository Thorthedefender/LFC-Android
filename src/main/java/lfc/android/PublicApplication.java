package lfc.android;



/** Public-only client; attendee and staff audience are not approved. */
public final class PublicApplication {
    private final AppConfig config;
    private final MobileShell view=new MobileShell();

    public PublicApplication(AppConfig config) {
        if(config==null)throw new IllegalArgumentException("Configuration required");
        this.config=config;
    }

    public String title(){return view.title();}
    public String status(){return view.status();}
    public MobileShell shell(){return view;}
    public void suspend(){view.suspend();}
    public void resume(){view.resume();}
    public void close(){view.close();}

    public String diagnostics(){
        return "{\"service\":\"LFC-Android\",\"version\":\""+AppConfig.VERSION+
            "\",\"foundation_version\":\""+AppConfig.FOUNDATION_VERSION+
            "\",\"profile\":\""+config.profile()+"\",\"audience\":\"public-only\",\"authenticated\":false,\"network\":\"disabled\"}";
    }
}
