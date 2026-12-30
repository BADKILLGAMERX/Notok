package com.example.vela;

import java.net.URI;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Locale;

final class BrowserPolicy {
    private static final String SEARCH_URL = "https://duckduckgo.com/?q=";

    private BrowserPolicy() {}

    static String addressToUrl(String input) {
        String value = input == null ? "" : input.trim();
        if (value.isEmpty()) return null;

        if (value.regionMatches(true, 0, "http://", 0, 7)) {
            return "https://" + value.substring(7);
        }
        if (value.regionMatches(true, 0, "https://", 0, 8)) {
            return validWebUrl(value) ? value : search(value);
        }
        if (!containsWhitespace(value) && looksLikeHost(value)) {
            return "https://" + value;
        }
        return search(value);
    }

    static String upgradeHttpUrl(String value) {
        if (value == null || !value.regionMatches(true, 0, "http://", 0, 7)) {
            return value;
        }
        return "https://" + value.substring(7);
    }

    private static boolean validWebUrl(String value) {
        try {
            URI uri = URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && uri.getHost() != null
                    && !uri.getHost().isEmpty();
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static boolean looksLikeHost(String value) {
        if (value.indexOf(' ') >= 0 || value.indexOf('.') < 0) return false;
        try {
            URI uri = URI.create("https://" + value);
            return uri.getHost() != null && !uri.getHost().isEmpty();
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static boolean containsWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) return true;
        }
        return false;
    }

    private static String search(String query) {
        try {
            return SEARCH_URL + URLEncoder.encode(query, "UTF-8");
        } catch (UnsupportedEncodingException exception) {
            throw new IllegalStateException("UTF-8 is unavailable", exception);
        }
    }

    static String hostOf(String url) {
        try {
            String host = URI.create(url).getHost();
            return host == null ? "" : host.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException exception) {
            return "";
        }
    }
}
