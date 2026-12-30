package com.example.vela;

import java.util.Locale;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

final class TrackerBlocker {
    private static final Set<String> BLOCKED_HOSTS = new HashSet<>(Arrays.asList(
            "doubleclick.net",
            "google-analytics.com",
            "googletagmanager.com",
            "googlesyndication.com",
            "adservice.google.com",
            "ads.google.com",
            "facebook.net",
            "connect.facebook.net",
            "scorecardresearch.com",
            "amazon-adsystem.com",
            "criteo.com",
            "taboola.com",
            "outbrain.com",
            "hotjar.com",
            "mixpanel.com",
            "segment.io",
            "segment.com",
            "branch.io",
            "adjust.com",
            "appsflyer.com",
            "quantserve.com",
            "moatads.com",
            "adsrvr.org",
            "adnxs.com",
            "rubiconproject.com",
            "pubmatic.com",
            "openx.net",
            "casalemedia.com",
            "yieldmo.com"));

    private TrackerBlocker() {}

    static boolean isBlockedHost(String host) {
        if (host == null) return false;
        String normalized = host.toLowerCase(Locale.ROOT);
        for (String blocked : BLOCKED_HOSTS) {
            if (normalized.equals(blocked) || normalized.endsWith("." + blocked)) {
                return true;
            }
        }
        return false;
    }
}
