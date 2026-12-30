package com.example.vela;

import java.util.Locale;
import java.util.regex.Pattern;

final class DevToolsPolicy {
    private static final Pattern CSS_PROPERTY = Pattern.compile("(?:[a-zA-Z][a-zA-Z-]{0,63}|--[a-zA-Z0-9_-]{1,62})");
    private static final Pattern UNSAFE_CSS_VALUE = Pattern.compile(
            "(?i)(?:url\\s*\\(|expression\\s*\\(|javascript\\s*:|@import)");

    private DevToolsPolicy() {}

    static boolean isSafeCssProperty(String property) {
        return property != null && CSS_PROPERTY.matcher(property.trim()).matches();
    }

    static boolean isSafeCssValue(String value) {
        if (value == null) return false;
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > 256) return false;
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isISOControl(trimmed.charAt(i))) return false;
        }
        return !UNSAFE_CSS_VALUE.matcher(trimmed.toLowerCase(Locale.ROOT)).find();
    }
}
