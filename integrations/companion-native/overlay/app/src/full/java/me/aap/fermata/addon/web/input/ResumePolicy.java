package me.aap.fermata.addon.web.input;

/** Data-only reconnection policy. No WebView, credentials, URLs or actions are retained. */
public final class ResumePolicy {
    public static final long TTL_MS = 300_000L;
    public static final int MAX_SCROLL = 1_000_000;
    private ResumePolicy() {}
    public static boolean fresh(long captured, long now) {
        return captured > 0 && now >= captured && now - captured <= TTL_MS;
    }
    public static boolean dashboardPath(String path) {
        if (path == null || path.length() > 240 ||
                !path.matches("/[A-Za-z0-9_-]+(?:/[A-Za-z0-9_-]+)*/?")) return false;
        String first = path.substring(1).split("/", 2)[0].toLowerCase(java.util.Locale.ROOT);
        return !java.util.Set.of("auth", "auth-callback", "api", "config", "developer-tools",
                "profile", "onboarding", "login", "logout", "hassio", "energy", "history",
                "logbook", "map", "media-browser", "redirect", "local", "static").contains(first);
    }
    public static int clampScroll(int y) { return Math.max(0, Math.min(MAX_SCROLL, y)); }
}
