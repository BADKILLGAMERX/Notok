package com.example.vela;

import android.webkit.WebView;

final class BrowserTab {
    final WebView webView;
    final DevToolsSession devToolsSession = new DevToolsSession();
    String title;
    String url;
    boolean home;

    BrowserTab(WebView webView) {
        this.webView = webView;
        this.title = "VALE";
        this.url = "";
        this.home = true;
    }
}
