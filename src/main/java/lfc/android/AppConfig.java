package lfc.android;

/** Local/test preview only. No credentials or backend endpoints. */
public final class AppConfig {
    public static final String VERSION="0.1.0-dev.17";
    public static final String FOUNDATION_VERSION="0.1.0-dev.18";
    private final String profile;

    public AppConfig(String profile) {
        if (!"local".equals(profile) && !"test".equals(profile)) throw new IllegalArgumentException("Invalid development profile");
        this.profile=profile;
    }

    public String profile() {return profile;}
}
