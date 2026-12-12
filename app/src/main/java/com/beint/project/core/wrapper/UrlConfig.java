package com.beint.project.core.wrapper;

public final class UrlConfig {
    public static final UrlConfig INSTANCE = new UrlConfig();
    public static final String baseLink = "https://nservices.brilliant.com.bd/zangiServices";
    public static final String hostName = "nservices.brilliant.com.bd";
    public static final String prefix = "ba";
    private static boolean loaded = false;
    private static boolean failed = false;

    private UrlConfig() {}

    public String getUrl(int i) {
        synchronized (UrlConfig.class) {
            if (!loaded && !failed) {
                try {
                    System.loadLibrary("projectcore_light");
                    loaded = true;
                } catch (Throwable t) {
                    failed = true;
                }
            }
        }
        if (loaded) {
            try {
                return getUrlByType(i);
            } catch (Throwable ignored) {}
        }
        if (i == 1) return prefix;
        if (i == 86) return baseLink;
        if (i == 90) return hostName;
        return "";
    }

    public native String getUrlByType(int i);
}
