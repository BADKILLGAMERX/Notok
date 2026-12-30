package com.example.vela;

import java.net.URI;

final class DevToolsPrivacyPolicy {
    private DevToolsPrivacyPolicy() {}

    static String redactUrl(String value) {
        if (value == null || value.isEmpty()) return "";
        try {
            URI uri = new URI(value);
            String scheme = uri.getScheme();
            if (scheme == null) return "[source hidden]";
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                return scheme + ":[source hidden]";
            }
            String host = uri.getHost();
            if (host == null) return "[source hidden]";
            return new URI(
                    scheme,
                    null,
                    host,
                    uri.getPort(),
                    uri.getPath(),
                    null,
                    null).toASCIIString();
        } catch (Exception exception) {
            return "[source hidden]";
        }
    }
}
