package com.example.vela;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.wireguard.config.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends ComponentActivity {
    private static final int MAX_TABS = 12;
    private static final int BACKGROUND = Color.rgb(11, 20, 40);
    private static final int SURFACE = Color.rgb(20, 32, 54);
    private static final int ACCENT = Color.rgb(66, 230, 196);
    private static final int TEXT = Color.rgb(245, 248, 255);
    private static final int MUTED = Color.rgb(166, 179, 202);
    private static final String HOME_URL = "https://vale.invalid/";
    private static final int MAX_CONFIG_BYTES = 1024 * 1024;

    private final ArrayList<BrowserTab> tabs = new ArrayList<>();
    private final WireGuardVpnController vpnController = WireGuardVpnController.getInstance();
    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private BookmarkStore bookmarkStore;
    private EncryptedConfigStore configStore;
    private PageInspector pageInspector;
    private LinearLayout root;
    private EditText addressBar;
    private FrameLayout pageContainer;
    private ProgressBar progressBar;
    private TextView tabCounter;
    private TextView vpnStatus;
    private TextView bookmarkButton;
    private BrowserTab selectedTab;
    private boolean sessionCookiesAllowed;
    private boolean vpnConnected;
    private boolean developerToolsEnabled;
    private String pendingDownloadUrl;
    private String pendingDownloadUserAgent;
    private String pendingDownloadDisposition;
    private String pendingDownloadMimeType;
    private ActivityResultLauncher<String[]> configPicker;
    private ActivityResultLauncher<Intent> vpnPermissionLauncher;
    private ActivityResultLauncher<String> notificationPermissionLauncher;

    private final WireGuardVpnController.Listener vpnListener = (message, connected) -> {
        if (vpnStatus != null) {
            if (connected != null) {
                vpnConnected = connected;
                vpnStatus.setText(connected ? R.string.vpn_on : R.string.vpn_off);
                vpnStatus.setTextColor(connected ? ACCENT : MUTED);
            } else {
                vpnStatus.setText(R.string.vpn_unknown);
            }
            vpnStatus.setContentDescription(message);
        }
        if (message.contains("failed") || message.contains("unavailable")) {
            showToast(message);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 35) {
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
            window.setDecorFitsSystemWindows(false);
            window.setNavigationBarContrastEnforced(false);
        } else {
            window.setStatusBarColor(BACKGROUND);
            window.setNavigationBarColor(BACKGROUND);
        }
        window.getDecorView().setSystemUiVisibility(0);
        bookmarkStore = new BookmarkStore(this);
        configStore = new EncryptedConfigStore(this);
        configPicker = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri != null) importConfig(uri);
                });
        vpnPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK) startVpnWithSavedConfig();
                    else showToast("Android VPN permission was not granted");
                });
        notificationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (!granted) showToast("Download will continue without VALE notifications");
                    if (pendingDownloadUrl != null) {
                        queueDownload(
                                pendingDownloadUrl,
                                pendingDownloadUserAgent,
                                pendingDownloadDisposition,
                                pendingDownloadMimeType);
                        pendingDownloadUrl = null;
                        pendingDownloadUserAgent = null;
                        pendingDownloadDisposition = null;
                        pendingDownloadMimeType = null;
                    }
                });
        developerToolsEnabled = getPreferences(MODE_PRIVATE).getBoolean("developer_tools", false);
        WebView.setWebContentsDebuggingEnabled(developerToolsEnabled);

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(false);
        cookies.removeAllCookies(null);
        cookies.flush();
        WebStorage.getInstance().deleteAllData();

        buildInterface();
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBackNavigation();
            }
        });
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets systemBars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(
                        dp(12) + systemBars.left,
                        dp(8) + systemBars.top,
                        dp(12) + systemBars.right,
                        dp(8) + systemBars.bottom);
                return insets;
            });
            root.requestApplyInsets();
        }
        addTab(null);
        startEntranceAnimation();
        vpnController.refresh(getApplicationContext(), vpnListener);

        String initialTarget = initialTarget(getIntent());
        if (initialTarget != null) loadAddress(initialTarget);
    }

    private void buildInterface() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACKGROUND);
        root.setPadding(dp(12), dp(8), dp(12), dp(8));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(2), dp(0), dp(2), dp(6));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.vale_logo);
        logo.setContentDescription("VALE logo");
        header.addView(logo, new LinearLayout.LayoutParams(dp(38), dp(38)));

        TextView brand = new TextView(this);
        brand.setText(R.string.app_name);
        brand.setTextColor(TEXT);
        brand.setTextSize(19);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        brand.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams brandParams = new LinearLayout.LayoutParams(0, -2, 1f);
        brandParams.leftMargin = dp(8);
        header.addView(brand, brandParams);

        vpnStatus = new TextView(this);
        vpnStatus.setText(R.string.vpn_unknown);
        vpnStatus.setTextColor(MUTED);
        vpnStatus.setTextSize(12);
        vpnStatus.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        vpnStatus.setGravity(Gravity.CENTER);
        vpnStatus.setPadding(dp(12), dp(9), dp(12), dp(9));
        vpnStatus.setBackground(rounded(SURFACE, dp(20), 0));
        vpnStatus.setContentDescription("WireGuard VPN disconnected. Tap to connect or disconnect.");
        vpnStatus.setOnClickListener(view -> toggleVpn());
        header.addView(vpnStatus, new LinearLayout.LayoutParams(-2, -2));
        root.addView(header);

        LinearLayout addressRow = new LinearLayout(this);
        addressRow.setGravity(Gravity.CENTER_VERTICAL);
        addressBar = new EditText(this);
        addressBar.setSingleLine(true);
        addressBar.setTextSize(15);
        addressBar.setTextColor(TEXT);
        addressBar.setHintTextColor(MUTED);
        addressBar.setHint("Search or enter address");
        addressBar.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addressBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        addressBar.setSelectAllOnFocus(true);
        addressBar.setPadding(dp(14), 0, dp(12), 0);
        addressBar.setBackground(rounded(SURFACE, dp(18), Color.rgb(38, 54, 78)));
        addressBar.setContentDescription("Search or enter a website address");
        addressBar.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                hideKeyboard();
                loadAddress(addressBar.getText().toString());
                return true;
            }
            return false;
        });
        addressRow.addView(addressBar, new LinearLayout.LayoutParams(0, dp(48), 1f));

        TextView go = pill("Go", "Navigate to the entered address", this::loadAddressFromBar);
        LinearLayout.LayoutParams goParams = new LinearLayout.LayoutParams(dp(54), dp(44));
        goParams.leftMargin = dp(8);
        addressRow.addView(go, goParams);
        root.addView(addressRow);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        progressBar.setVisibility(View.INVISIBLE);
        root.addView(progressBar, new LinearLayout.LayoutParams(-1, dp(2)));

        pageContainer = new FrameLayout(this);
        LinearLayout.LayoutParams pageParams = new LinearLayout.LayoutParams(-1, 0, 1f);
        pageParams.topMargin = dp(6);
        pageParams.bottomMargin = dp(6);
        root.addView(pageContainer, pageParams);

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setGravity(Gravity.CENTER);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        addBarButton(bottomBar, "‹", "Back", this::goBack);
        addBarButton(bottomBar, "›", "Forward", this::goForward);
        addBarButton(bottomBar, "+", "New tab", () -> addTab(null));
        tabCounter = addBarButton(bottomBar, "1", "Show tabs", this::showTabs);
        bookmarkButton = addBarButton(bottomBar, "☆", "Add bookmark", this::addBookmark);
        addBarButton(bottomBar, "⋯", "More browser options", this::showMoreMenu);
        root.addView(bottomBar, new LinearLayout.LayoutParams(-1, dp(46)));
        setContentView(root);
    }

    private TextView addBarButton(LinearLayout bar, String label, String description, Runnable action) {
        TextView button = pill(label, description, action);
        button.setTextSize(18);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(42), 1f);
        params.leftMargin = dp(2);
        params.rightMargin = dp(2);
        bar.addView(button, params);
        return button;
    }

    private TextView pill(String label, String description, Runnable action) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextColor(TEXT);
        button.setTextSize(14);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(8), dp(4), dp(8), dp(4));
        button.setBackground(rounded(SURFACE, dp(14), 0));
        button.setContentDescription(description);
        button.setFocusable(true);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private GradientDrawable rounded(int color, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        if (stroke != 0) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private void startEntranceAnimation() {
        float scale = Settings.Global.getFloat(
                getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        if (scale <= 0f) return;
        root.setAlpha(0f);
        root.setTranslationY(dp(5));
        root.animate().alpha(1f).translationY(0f).setDuration(180).start();

        FrameLayout splash = new FrameLayout(this);
        splash.setBackgroundColor(BACKGROUND);
        LinearLayout brand = new LinearLayout(this);
        brand.setGravity(Gravity.CENTER);
        brand.setOrientation(LinearLayout.VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.vale_logo);
        brand.addView(logo, new LinearLayout.LayoutParams(dp(76), dp(76)));
        TextView name = new TextView(this);
        name.setText(R.string.app_name);
        name.setTextColor(TEXT);
        name.setTextSize(25);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        name.setLetterSpacing(0.16f);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(-2, -2);
        nameParams.topMargin = dp(12);
        brand.addView(name, nameParams);
        TextView tagline = new TextView(this);
        tagline.setText(R.string.homepage_tagline);
        tagline.setTextColor(MUTED);
        tagline.setTextSize(10);
        tagline.setLetterSpacing(0.12f);
        tagline.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams taglineParams = new LinearLayout.LayoutParams(-2, -2);
        taglineParams.topMargin = dp(7);
        brand.addView(tagline, taglineParams);
        FrameLayout.LayoutParams brandParams = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        splash.addView(brand, brandParams);
        pageContainer.addView(splash, new FrameLayout.LayoutParams(-1, -1));
        splash.setAlpha(0f);
        splash.setScaleX(0.97f);
        splash.setScaleY(0.97f);
        splash.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).withEndAction(
                () -> splash.animate().alpha(0f).setStartDelay(240).setDuration(170)
                        .withEndAction(() -> pageContainer.removeView(splash)).start()).start();
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private void addTab(String target) {
        if (tabs.size() >= MAX_TABS) {
            showToast("Close a tab before opening another. VALE keeps up to " + MAX_TABS + " tabs in memory.");
            return;
        }
        WebView webView = new WebView(this);
        webView.setBackgroundColor(BACKGROUND);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(false);
        settings.setDatabaseEnabled(false);
        settings.setSaveFormData(false);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setGeolocationEnabled(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(sessionCookiesAllowed);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false);

        BrowserTab tab = new BrowserTab(webView);
        FrameLayout.LayoutParams webParams = new FrameLayout.LayoutParams(-1, -1);
        pageContainer.addView(webView, webParams);
        tabs.add(tab);
        webView.setWebViewClient(createWebViewClient(tab));
        webView.setWebChromeClient(createWebChromeClient(tab));
        webView.setDownloadListener(createDownloadListener());
        selectTab(tabs.size() - 1);
        if (target == null || target.trim().isEmpty()) {
            loadHomepage(tab);
        } else {
            navigate(tab, target);
        }
    }

    private WebViewClient createWebViewClient(BrowserTab tab) {
        return new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleNavigation(view, request.getUrl().toString());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleNavigation(view, url);
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String host = request.getUrl().getHost();
                boolean blocked = TrackerBlocker.isBlockedHost(host);
                tab.devToolsSession.recordRequest(
                        request.getMethod(),
                        request.getUrl().toString(),
                        request.isForMainFrame(),
                        blocked);
                if (blocked) {
                    return new WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            new ByteArrayInputStream(new byte[0]));
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (tab == selectedTab && pageInspector != null) pageInspector.onNavigationStarted();
                if (!HOME_URL.equals(url)) {
                    tab.home = false;
                    tab.url = url;
                }
                if (tab == selectedTab) {
                    addressBar.setText(HOME_URL.equals(url) ? "" : url);
                    addressBar.setSelection(addressBar.length());
                    progressBar.setVisibility(View.VISIBLE);
                    updateBookmarkButton();
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (HOME_URL.equals(url)) {
                    tab.home = true;
                    tab.url = "";
                    tab.title = "VALE";
                } else {
                    tab.url = url;
                    tab.home = false;
                    String pageTitle = view.getTitle();
                    if (pageTitle != null && !pageTitle.trim().isEmpty()) tab.title = pageTitle;
                }
                if (tab == selectedTab) {
                    progressBar.setVisibility(View.INVISIBLE);
                    updateBookmarkButton();
                    updateTabCounter();
                }
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, android.net.http.SslError error) {
                handler.cancel();
                showToast("VALE blocked an invalid or untrusted certificate");
            }

        };
    }

    private boolean handleNavigation(WebView view, String url) {
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme();
        if (HOME_URL.equals(url)) return false;
        if ("http".equalsIgnoreCase(scheme)) {
            view.loadUrl(BrowserPolicy.upgradeHttpUrl(url));
            return true;
        }
        if ("https".equalsIgnoreCase(scheme)) return false;
        showToast("VALE blocked an unsupported or external link");
        return true;
    }

    private WebChromeClient createWebChromeClient(BrowserTab tab) {
        return new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int progress) {
                if (tab == selectedTab) {
                    progressBar.setProgress(progress);
                    progressBar.setVisibility(progress >= 100 ? View.INVISIBLE : View.VISIBLE);
                }
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                if (title != null && !title.trim().isEmpty()) tab.title = title;
                updateTabCounter();
            }

            @Override
            public boolean onConsoleMessage(android.webkit.ConsoleMessage message) {
                tab.devToolsSession.recordConsole(message);
                return true;
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                showToast("Pop-up blocked");
                return false;
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                request.deny();
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(
                    String origin,
                    GeolocationPermissions.Callback callback) {
                callback.invoke(origin, false, false);
            }
        };
    }

    private DownloadListener createDownloadListener() {
        return (url, userAgent, contentDisposition, mimeType, contentLength) -> {
            Uri uri = Uri.parse(url);
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                showToast("For safety, VALE only downloads files over HTTPS");
                return;
            }
            pendingDownloadUrl = url;
            pendingDownloadUserAgent = userAgent;
            pendingDownloadDisposition = contentDisposition;
            pendingDownloadMimeType = mimeType;
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            } else {
                queueDownload(url, userAgent, contentDisposition, mimeType);
                pendingDownloadUrl = null;
                pendingDownloadUserAgent = null;
                pendingDownloadDisposition = null;
                pendingDownloadMimeType = null;
            }
        };
    }

    private void queueDownload(String url, String userAgent, String disposition, String mimeType) {
        try {
            DownloadManager manager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
            request.setTitle(URLUtil.guessFileName(url, disposition, mimeType));
            request.setDescription("Downloaded by VALE");
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setAllowedOverMetered(true);
            request.setAllowedOverRoaming(false);
            if (mimeType != null) request.setMimeType(mimeType);
            if (userAgent != null && !userAgent.isEmpty()) request.addRequestHeader("User-Agent", userAgent);
            manager.enqueue(request);
            showToast("Download started");
        } catch (RuntimeException exception) {
            showToast("Could not start download");
        }
    }

    private void loadAddressFromBar() {
        hideKeyboard();
        loadAddress(addressBar.getText().toString());
    }

    private void loadAddress(String input) {
        String destination = BrowserPolicy.addressToUrl(input);
        if (destination == null) {
            if (selectedTab != null) loadHomepage(selectedTab);
            return;
        }
        navigate(selectedTab, destination);
    }

    private void navigate(BrowserTab tab, String destination) {
        if (tab == null) return;
        String safeDestination = BrowserPolicy.addressToUrl(destination);
        if (safeDestination == null) {
            loadHomepage(tab);
            return;
        }
        Uri uri = Uri.parse(safeDestination);
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            showToast("VALE only opens secure HTTPS websites");
            return;
        }
        tab.home = false;
        tab.url = safeDestination;
        if (tab == selectedTab) addressBar.setText(safeDestination);
        tab.webView.loadUrl(safeDestination);
    }

    private void loadHomepage(BrowserTab tab) {
        if (tab == null) return;
        tab.home = true;
        tab.url = "";
        tab.title = "VALE";
        if (tab == selectedTab) {
            addressBar.setText("");
            updateBookmarkButton();
        }
        tab.webView.loadDataWithBaseURL(HOME_URL, homepageHtml(), "text/html", "UTF-8", null);
    }

    private String homepageHtml() {
        String time = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(new Date());
        String date = DateFormat.getDateInstance(DateFormat.FULL, Locale.getDefault()).format(new Date());
        StringBuilder html = new StringBuilder(2048);
        html.append("<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>")
                .append("<meta name='color-scheme' content='dark'><style>")
                .append("html,body{margin:0;min-height:100%;background:#0b1428;color:#f5f8ff;font-family:sans-serif}")
                .append(".wrap{max-width:680px;margin:0 auto;padding:48px 22px 36px;text-align:center}")
                .append(".mark{color:#42e6c4;font-size:14px;letter-spacing:5px;font-weight:700}")
                .append("h1{font-size:34px;letter-spacing:5px;margin:18px 0 6px} .clock{font-size:28px;color:#42e6c4;margin-top:30px}")
                .append(".date,.note{color:#a6b3ca;font-size:14px}.note{margin:40px 0 26px}")
                .append(".grid{display:flex;flex-wrap:wrap;gap:10px;justify-content:center}")
                .append("a{box-sizing:border-box;display:block;min-width:130px;max-width:100%;padding:14px 16px;border:1px solid #26364e;border-radius:16px;background:#142036;color:#f5f8ff;text-decoration:none;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}")
                .append("</style></head><body><main class='wrap'><div class='mark'>PRIVATE BY DESIGN</div>")
                .append("<h1>VALE</h1><div class='note'>Your web. Your privacy.</div><div class='clock'>")
                .append(escapeHtml(time)).append("</div><div class='date'>")
                .append(escapeHtml(date)).append("</div><div class='note'>No history. No recently visited sites.</div>");
        List<BookmarkStore.Bookmark> bookmarks = bookmarkStore.all();
        if (bookmarks.isEmpty()) {
            html.append("<div class='note'>Your bookmarks will appear here.</div>");
        } else {
            html.append("<section class='grid'>");
            for (int i = 0; i < Math.min(bookmarks.size(), 8); i++) {
                BookmarkStore.Bookmark bookmark = bookmarks.get(i);
                html.append("<a href=\"").append(escapeHtml(bookmark.url)).append("\">")
                        .append(escapeHtml(bookmark.title)).append("</a>");
            }
            html.append("</section>");
        }
        return html.append("</main></body></html>").toString();
    }

    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private void selectTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        BrowserTab nextTab = tabs.get(index);
        if (pageInspector != null && !pageInspector.owns(nextTab.webView)) pageInspector.dispose();
        selectedTab = tabs.get(index);
        for (BrowserTab tab : tabs) {
            tab.webView.setVisibility(tab == selectedTab ? View.VISIBLE : View.GONE);
        }
        if (selectedTab.home) addressBar.setText("");
        else addressBar.setText(selectedTab.url);
        updateTabCounter();
        updateBookmarkButton();
        progressBar.setVisibility(View.INVISIBLE);
    }

    private void updateTabCounter() {
        if (tabCounter != null) {
            tabCounter.setText(String.valueOf(tabs.size()));
            tabCounter.setContentDescription(getResources().getQuantityString(
                    R.plurals.tab_count, tabs.size(), tabs.size()) + ". Show tabs.");
        }
    }

    private void closeTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        BrowserTab closing = tabs.remove(index);
        if (pageInspector != null && pageInspector.owns(closing.webView)) pageInspector.dispose();
        pageContainer.removeView(closing.webView);
        closing.webView.stopLoading();
        closing.webView.clearHistory();
        closing.webView.destroy();
        if (tabs.isEmpty()) {
            selectedTab = null;
            addTab(null);
            return;
        }
        if (closing == selectedTab) selectTab(Math.min(index, tabs.size() - 1));
        else selectTab(tabs.indexOf(selectedTab));
    }

    private void closeOtherTabs(int keepIndex) {
        if (keepIndex < 0 || keepIndex >= tabs.size()) return;
        BrowserTab keep = tabs.get(keepIndex);
        for (int i = tabs.size() - 1; i >= 0; i--) {
            if (tabs.get(i) == keep) continue;
            BrowserTab closing = tabs.remove(i);
            if (pageInspector != null && pageInspector.owns(closing.webView)) pageInspector.dispose();
            pageContainer.removeView(closing.webView);
            closing.webView.stopLoading();
            closing.webView.clearHistory();
            closing.webView.destroy();
        }
        selectTab(0);
    }

    private void showTabs() {
        if (tabs.isEmpty()) return;
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Tabs (" + tabs.size() + ")")
                .setView(scroll)
                .setPositiveButton("New tab", (d, which) -> addTab(null))
                .setNegativeButton("Done", null)
                .create();
        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            BrowserTab tab = tabs.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(8), dp(8), dp(8));
            TextView title = new TextView(this);
            title.setText(getString(
                    R.string.tab_overview_item,
                    tab == selectedTab ? "●  " : "",
                    tab.title,
                    tab.home ? getString(R.string.homepage_label) : tab.url));
            title.setTextColor(tab == selectedTab ? ACCENT : TEXT);
            title.setTextSize(14);
            title.setMaxLines(2);
            row.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView close = new TextView(this);
            close.setText("×");
            close.setTextSize(22);
            close.setTextColor(MUTED);
            close.setGravity(Gravity.CENTER);
            close.setContentDescription("Close tab");
            close.setPadding(dp(12), dp(4), dp(12), dp(4));
            close.setOnClickListener(view -> {
                dialog.dismiss();
                closeTab(index);
            });
            row.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
            row.setOnClickListener(view -> {
                dialog.dismiss();
                selectTab(index);
            });
            row.setOnLongClickListener(view -> {
                showTabActions(index);
                return true;
            });
            list.addView(row);
        }
        dialog.show();
    }

    private void showTabActions(int index) {
        if (index < 0 || index >= tabs.size()) return;
        final BrowserTab tab = tabs.get(index);
        String[] actions = {"Switch to tab", "Duplicate tab", "Close tab", "Close other tabs"};
        new AlertDialog.Builder(this)
                .setTitle(tab.title)
                .setItems(actions, (dialog, action) -> {
                    if (action == 0) selectTab(index);
                    else if (action == 1) addTab(tab.home ? null : tab.url);
                    else if (action == 2) closeTab(index);
                    else closeOtherTabs(index);
                })
                .show();
    }

    private void goBack() {
        if (selectedTab != null && selectedTab.webView.canGoBack()) selectedTab.webView.goBack();
        else if (selectedTab != null && !selectedTab.home) loadHomepage(selectedTab);
    }

    private void goForward() {
        if (selectedTab != null && selectedTab.webView.canGoForward()) selectedTab.webView.goForward();
    }

    private void updateBookmarkButton() {
        if (bookmarkButton == null) return;
        boolean saved = selectedTab != null && isBookmarked(selectedTab.url);
        bookmarkButton.setText(saved ? "★" : "☆");
        bookmarkButton.setContentDescription(saved ? "Manage current bookmark" : "Add bookmark");
    }

    private boolean isBookmarked(String url) {
        if (url == null || url.isEmpty()) return false;
        for (BookmarkStore.Bookmark item : bookmarkStore.all()) {
            if (item.url.equals(url)) return true;
        }
        return false;
    }

    private void addBookmark() {
        if (selectedTab == null || selectedTab.home || !selectedTab.url.startsWith("https://")) {
            showToast("Open a secure website before bookmarking");
            return;
        }
        for (BookmarkStore.Bookmark bookmark : bookmarkStore.all()) {
            if (bookmark.url.equals(selectedTab.url)) {
                showBookmarkActions(bookmark);
                return;
            }
        }
        EditText title = new EditText(this);
        title.setSingleLine(true);
        title.setText(selectedTab.title);
        title.setSelection(title.length());
        title.setPadding(dp(18), dp(8), dp(18), dp(8));
        new AlertDialog.Builder(this)
                .setTitle("Add bookmark")
                .setView(title)
                .setPositiveButton("Save", (dialog, which) -> {
                    String name = title.getText().toString().trim();
                    if (name.isEmpty()) name = selectedTab.title;
                    bookmarkStore.add(name, selectedTab.url);
                    updateBookmarkButton();
                    refreshHomeTabs();
                    showToast("Bookmark saved");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showBookmarks() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(4), dp(12), dp(4));
        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("Search bookmarks");
        search.setTextColor(TEXT);
        search.setHintTextColor(MUTED);
        search.setPadding(dp(12), dp(8), dp(12), dp(8));
        content.addView(search, new LinearLayout.LayoutParams(-1, dp(48)));
        ScrollView scroll = new ScrollView(this);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, dp(360)));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Bookmarks")
                .setView(content)
                .setNegativeButton("Done", null)
                .create();
        Runnable render = () -> {
            rows.removeAllViews();
            String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            for (BookmarkStore.Bookmark bookmark : bookmarkStore.all()) {
                if (!bookmark.title.toLowerCase(Locale.ROOT).contains(query)
                        && !bookmark.url.toLowerCase(Locale.ROOT).contains(query)) continue;
                TextView row = new TextView(this);
                row.setText(getString(R.string.bookmark_row, bookmark.title, bookmark.url));
                row.setTextColor(TEXT);
                row.setTextSize(14);
                row.setPadding(dp(10), dp(12), dp(10), dp(12));
                row.setOnClickListener(view -> {
                    dialog.dismiss();
                    loadAddress(bookmark.url);
                });
                row.setOnLongClickListener(view -> {
                    showBookmarkActions(bookmark);
                    return true;
                });
                rows.addView(row);
            }
            if (rows.getChildCount() == 0) {
                TextView empty = new TextView(this);
                empty.setText(R.string.no_matching_bookmarks);
                empty.setTextColor(MUTED);
                empty.setPadding(dp(10), dp(18), dp(10), dp(18));
                rows.addView(empty);
            }
        };
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { render.run(); }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        render.run();
        dialog.show();
    }

    private void showBookmarkActions(BookmarkStore.Bookmark bookmark) {
        new AlertDialog.Builder(this)
                .setTitle(bookmark.title)
                .setItems(new String[]{"Open", "Edit title", "Remove bookmark"}, (dialog, action) -> {
                    if (action == 0) loadAddress(bookmark.url);
                    else if (action == 1) editBookmark(bookmark);
                    else {
                        bookmarkStore.remove(bookmark.url);
                        updateBookmarkButton();
                        refreshHomeTabs();
                        showToast("Bookmark removed");
                    }
                })
                .show();
    }

    private void editBookmark(BookmarkStore.Bookmark bookmark) {
        EditText title = new EditText(this);
        title.setSingleLine(true);
        title.setText(bookmark.title);
        new AlertDialog.Builder(this)
                .setTitle("Edit bookmark")
                .setView(title)
                .setPositiveButton("Save", (dialog, which) -> {
                    String name = title.getText().toString().trim();
                    if (name.isEmpty()) {
                        showToast("Bookmark title cannot be empty");
                        return;
                    }
                    bookmarkStore.remove(bookmark.url);
                    bookmarkStore.add(name, bookmark.url);
                    updateBookmarkButton();
                    refreshHomeTabs();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void refreshHomeTabs() {
        for (BrowserTab tab : tabs) {
            if (tab.home) loadHomepage(tab);
        }
    }

    private void showMoreMenu() {
        Dialog panel = new Dialog(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(14), dp(18), dp(12));
        content.setBackground(rounded(BACKGROUND, dp(24), 0));

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.vale_logo);
        heading.addView(logo, new LinearLayout.LayoutParams(dp(34), dp(34)));
        TextView title = new TextView(this);
        title.setText(R.string.settings_title);
        title.setTextColor(TEXT);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setLetterSpacing(0.04f);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1f);
        titleParams.leftMargin = dp(10);
        heading.addView(title, titleParams);
        TextView close = new TextView(this);
        close.setText("×");
        close.setTextColor(MUTED);
        close.setTextSize(26);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("Close settings");
        close.setOnClickListener(view -> panel.dismiss());
        heading.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        content.addView(heading);

        ScrollView scroll = new ScrollView(this);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(0, dp(8), 0, dp(8));
        scroll.addView(rows);

        addSettingsSection(rows, "BROWSING");
        addSettingsAction(rows, panel, "Bookmarks", "Manage saved links, separate from browsing activity", this::showBookmarks);
        addSettingsAction(rows, panel, "Share current page", "Open Android's share sheet", this::shareCurrentPage);
        addSettingsAction(rows, panel, "Downloads", "Open Android's download manager", this::openDownloads);

        addSettingsSection(rows, "PRIVACY");
        addSettingsToggle(rows, "Session cookies",
                "Allow first-party cookies until VALE exits; third-party cookies stay blocked",
                sessionCookiesAllowed, (button, checked) -> {
                    if (checked != sessionCookiesAllowed) toggleSessionCookies();
                });
        addSettingsAction(rows, panel, "Clear private data",
                "Clear open tabs, cookies, cache, and site storage", this::confirmClearPrivateData);

        addSettingsSection(rows, "VPN");
        String vpnSummary;
        try {
            int count = configStore.profiles().size();
            vpnSummary = count + (count == 1 ? " encrypted WireGuard profile" : " encrypted WireGuard profiles")
                    + " · " + (vpnConnected ? "connected" : "not connected");
        } catch (Exception exception) {
            vpnSummary = "Could not read encrypted profiles";
            showToast("Could not read VPN profiles");
        }
        addSettingsAction(rows, panel, "VPN profiles", vpnSummary, this::showVpnProfiles);

        addSettingsSection(rows, "DEVELOPER");
        addSettingsAction(rows, panel, "Page inspector",
                "Inspect DOM attributes and box styles, edit CSS, and run page expressions", this::requestPageInspector);
        addSettingsAction(rows, panel,
                developerToolsEnabled ? "Disable remote debugging" : "Enable remote debugging",
                "Use desktop Chrome DevTools over an authorized USB debugging connection",
                this::toggleDeveloperTools);

        TextView footer = new TextView(this);
        footer.setText(R.string.settings_footer);
        footer.setTextColor(MUTED);
        footer.setTextSize(10);
        footer.setGravity(Gravity.CENTER);
        footer.setLetterSpacing(0.08f);
        footer.setPadding(0, dp(8), 0, dp(4));
        rows.addView(footer);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        panel.setContentView(content);
        panel.setCanceledOnTouchOutside(true);
        panel.show();
        Window window = panel.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0.55f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            int screenHeight = getResources().getDisplayMetrics().heightPixels;
            window.setLayout(-1, Math.min(dp(720), screenHeight - dp(40)));
            window.setGravity(Gravity.BOTTOM);
        }
    }

    private void addSettingsSection(LinearLayout parent, String label) {
        TextView section = new TextView(this);
        section.setText(label);
        section.setTextColor(ACCENT);
        section.setTextSize(11);
        section.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        section.setLetterSpacing(0.1f);
        section.setPadding(dp(4), dp(12), dp(4), dp(6));
        parent.addView(section);
    }

    private void addSettingsAction(
            LinearLayout parent, Dialog panel, String title, String subtitle, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.setBackground(rounded(SURFACE, dp(15), 0));
        row.setFocusable(true);
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(TEXT);
        label.setTextSize(14);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView summary = new TextView(this);
        summary.setText(subtitle);
        summary.setTextColor(MUTED);
        summary.setTextSize(11);
        summary.setPadding(0, dp(2), 0, 0);
        labels.addView(label);
        labels.addView(summary);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextColor(MUTED);
        arrow.setTextSize(22);
        arrow.setGravity(Gravity.CENTER);
        row.addView(arrow, new LinearLayout.LayoutParams(dp(26), dp(40)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        parent.addView(row, params);
        row.setOnClickListener(view -> {
            panel.dismiss();
            action.run();
        });
    }

    private void addSettingsToggle(
            LinearLayout parent, String title, String subtitle, boolean checked,
            android.widget.CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(10), dp(10));
        row.setBackground(rounded(SURFACE, dp(15), 0));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(TEXT);
        label.setTextSize(14);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView summary = new TextView(this);
        summary.setText(subtitle);
        summary.setTextColor(MUTED);
        summary.setTextSize(11);
        summary.setPadding(0, dp(2), 0, 0);
        labels.addView(label);
        labels.addView(summary);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch toggle = new Switch(this);
        toggle.setChecked(checked);
        toggle.setContentDescription(title);
        toggle.setOnCheckedChangeListener(listener);
        row.addView(toggle);
        row.setOnClickListener(view -> toggle.setChecked(!toggle.isChecked()));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        parent.addView(row, params);
    }

    private void toggleSessionCookies() {
        sessionCookiesAllowed = !sessionCookiesAllowed;
        CookieManager manager = CookieManager.getInstance();
        manager.setAcceptCookie(sessionCookiesAllowed);
        for (BrowserTab tab : tabs) manager.setAcceptThirdPartyCookies(tab.webView, false);
        if (!sessionCookiesAllowed) {
            manager.removeAllCookies(null);
            manager.flush();
        }
        showToast(sessionCookiesAllowed
                ? "First-party cookies allowed until VALE exits; third-party cookies remain blocked"
                : "Cookies disabled and cleared");
    }

    private void confirmClearPrivateData() {
        new AlertDialog.Builder(this)
                .setTitle("Clear private data?")
                .setMessage("This clears open tabs, page cache, cookies, and WebView storage. Bookmarks are kept.")
                .setPositiveButton("Clear", (dialog, which) -> clearPrivateData())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void clearPrivateData() {
        if (pageInspector != null) pageInspector.dispose();
        sessionCookiesAllowed = false;
        CookieManager manager = CookieManager.getInstance();
        manager.setAcceptCookie(false);
        manager.removeAllCookies(null);
        manager.flush();
        WebStorage.getInstance().deleteAllData();
        for (BrowserTab tab : tabs) {
            tab.webView.stopLoading();
            tab.webView.clearHistory();
            tab.webView.clearCache(true);
            tab.webView.clearFormData();
            tab.webView.destroy();
        }
        tabs.clear();
        pageContainer.removeAllViews();
        addTab(null);
        showToast("Private browsing data cleared. Bookmarks were kept.");
    }

    private void shareCurrentPage() {
        if (selectedTab == null || selectedTab.home || !selectedTab.url.startsWith("https://")) {
            showToast("Open a secure website before sharing");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, selectedTab.url);
        startActivity(Intent.createChooser(intent, "Share link"));
    }

    private void openDownloads() {
        try {
            startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS));
        } catch (RuntimeException exception) {
            showToast("Android downloads are unavailable");
        }
    }

    private void requestPageInspector() {
        if (selectedTab == null || selectedTab.home || !selectedTab.url.startsWith("https://")) {
            showToast("Open an HTTPS page before using the inspector");
            return;
        }
        Runnable launchInspector = () -> {
            if (pageInspector != null) pageInspector.dispose();
            pageInspector = new PageInspector(
                    this, selectedTab.webView, selectedTab.devToolsSession, pageContainer,
                    () -> pageInspector = null);
            pageInspector.show();
        };
        if (getPreferences(MODE_PRIVATE).getBoolean("page_inspector_consent", false)) {
            launchInspector.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Enable the page inspector?")
                .setMessage("While the inspector is open, VALE temporarily captures page console messages and observed request URLs in memory. Query strings, fragments, headers, and bodies are excluded; response status is unavailable. If you run a console expression, it executes in the page's JavaScript context. Nothing is saved or sent by VALE. Use only on pages you trust.")
                .setPositiveButton("Continue", (dialog, which) -> {
                    getPreferences(MODE_PRIVATE).edit().putBoolean("page_inspector_consent", true).apply();
                    launchInspector.run();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void toggleDeveloperTools() {
        if (developerToolsEnabled) {
            setDeveloperToolsEnabled(false);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Enable remote debugging?")
                .setMessage("This allows authorized Android debugging tools to inspect open WebView pages while VALE is running. It is separate from the in-app page inspector. Disable it when you are done.")
                .setPositiveButton("Enable", (dialog, which) -> {
                    setDeveloperToolsEnabled(true);
                    showRemoteDebuggingInstructions();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showRemoteDebuggingInstructions() {
        new AlertDialog.Builder(this)
                .setTitle("Open desktop DevTools")
                .setMessage("1. Enable Android USB debugging and authorize your computer.\n2. Connect the device by USB and keep VALE open.\n3. In desktop Chrome, open chrome://inspect/#devices and choose Inspect for VALE.\n\nThis uses the authorized ADB connection, not a public network listener. Turn Remote debugging off in VALE settings when finished.")
                .setPositiveButton("Got it", null)
                .show();
    }

    private void setDeveloperToolsEnabled(boolean enabled) {
        developerToolsEnabled = enabled;
        getPreferences(MODE_PRIVATE).edit().putBoolean("developer_tools", enabled).apply();
        WebView.setWebContentsDebuggingEnabled(enabled);
        showToast(enabled ? "Remote WebView debugging enabled" : "Remote WebView debugging disabled");
    }

    private void openConfigPicker() {
        configPicker.launch(new String[]{"application/octet-stream", "text/plain", "*/*"});
    }

    private void importConfig(Uri uri) {
        EditText profileName = new EditText(this);
        profileName.setSingleLine(true);
        profileName.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        profileName.setHint("Profile name (for example: Free US)");
        profileName.setText(R.string.wireguard_profile_default_name);
        new AlertDialog.Builder(this)
                .setTitle("Import WireGuard profile")
                .setMessage("Choose a local label. VALE does not provide VPN servers.")
                .setView(profileName)
                .setPositiveButton("Import", (dialog, which) -> {
                    String label = profileName.getText().toString().trim();
                    if (label.isEmpty() || label.length() > 64) {
                        showToast("Profile name must be between 1 and 64 characters");
                        return;
                    }
                    saveImportedConfig(uri, label);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void saveImportedConfig(Uri uri, String profileName) {
        new Thread(() -> {
            byte[] raw = null;
            byte[] normalized = null;
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IllegalStateException("Configuration could not be opened");
                raw = readLimited(input, MAX_CONFIG_BYTES);
                Config config = Config.parse(new ByteArrayInputStream(raw));
                normalized = config.toWgQuickString().getBytes(StandardCharsets.UTF_8);
                String profileId = configStore.addProfile(profileName, normalized);
                mainHandler.post(() -> {
                    try {
                        if (!vpnConnected) configStore.setSelectedProfile(profileId);
                        showToast(vpnConnected
                                ? "Encrypted profile saved. Disconnect VPN before selecting it."
                                : "Encrypted WireGuard profile saved and selected");
                        showVpnProfiles();
                    } catch (Exception exception) {
                        showToast("Profile was saved, but VALE could not select it");
                    }
                });
            } catch (Exception exception) {
                mainHandler.post(() -> showToast(
                        "Configuration import failed; check that it is a valid WireGuard file and storage is available"));
            } finally {
                if (raw != null) java.util.Arrays.fill(raw, (byte) 0);
                if (normalized != null) java.util.Arrays.fill(normalized, (byte) 0);
            }
        }, "vale-config-import").start();
    }

    private void showVpnProfiles() {
        List<EncryptedConfigStore.Profile> profiles;
        String selectedId;
        try {
            profiles = configStore.profiles();
            selectedId = configStore.selectedProfileId();
        } catch (Exception exception) {
            showToast("Could not read encrypted VPN profiles");
            return;
        }

        Dialog panel = new Dialog(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(16), dp(18), dp(12));
        content.setBackground(rounded(BACKGROUND, dp(24), 0));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText(R.string.wireguard_profiles_title);
        title.setTextColor(TEXT);
        title.setTextSize(15);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setLetterSpacing(0.05f);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView close = new TextView(this);
        close.setText("×");
        close.setTextColor(MUTED);
        close.setTextSize(26);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("Close VPN profiles");
        close.setOnClickListener(view -> panel.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        content.addView(header);

        TextView explanation = new TextView(this);
        explanation.setText(R.string.wireguard_profiles_explanation);
        explanation.setTextColor(MUTED);
        explanation.setTextSize(12);
        explanation.setPadding(0, 0, 0, dp(12));
        content.addView(explanation);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        if (profiles.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.wireguard_profiles_empty);
            empty.setTextColor(TEXT);
            empty.setTextSize(14);
            empty.setPadding(dp(14), dp(16), dp(14), dp(16));
            empty.setBackground(rounded(SURFACE, dp(15), 0));
            list.addView(empty);
        }
        for (EncryptedConfigStore.Profile profile : profiles) {
            boolean selected = profile.id.equals(selectedId);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(8), dp(8), dp(8));
            row.setBackground(rounded(SURFACE, dp(15), selected ? ACCENT : 0));
            LinearLayout details = new LinearLayout(this);
            details.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(this);
            name.setText(profile.name);
            name.setTextColor(selected ? ACCENT : TEXT);
            name.setTextSize(14);
            name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            details.addView(name);
            TextView status = new TextView(this);
            status.setText(selected ? (vpnConnected ? "Selected · Connected" : "Selected · Disconnected")
                    : "Not selected");
            status.setTextColor(MUTED);
            status.setTextSize(11);
            details.addView(status);
            row.addView(details, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView use = new TextView(this);
            use.setText(selected ? "SELECTED" : "USE");
            use.setTextColor(selected ? ACCENT : TEXT);
            use.setTextSize(11);
            use.setGravity(Gravity.CENTER);
            use.setPadding(dp(8), dp(9), dp(8), dp(9));
            use.setContentDescription(selected ? "Currently selected VPN profile" : "Use this VPN profile");
            use.setOnClickListener(view -> {
                if (vpnConnected && !selected) {
                    showToast("Disconnect the current VPN before switching profiles");
                    return;
                }
                try {
                    configStore.setSelectedProfile(profile.id);
                    panel.dismiss();
                    showVpnProfiles();
                } catch (Exception exception) {
                    showToast("Could not select VPN profile");
                }
            });
            row.addView(use, new LinearLayout.LayoutParams(-2, dp(44)));
            TextView remove = new TextView(this);
            remove.setText("×");
            remove.setTextColor(MUTED);
            remove.setTextSize(22);
            remove.setGravity(Gravity.CENTER);
            remove.setContentDescription("Remove " + profile.name);
            remove.setOnClickListener(view -> confirmRemoveVpnProfile(profile, panel));
            row.addView(remove, new LinearLayout.LayoutParams(dp(40), dp(44)));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.bottomMargin = dp(7);
            list.addView(row, rowParams);
        }
        content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        TextView importButton = settingsDialogButton("Import WireGuard profile", true);
        importButton.setOnClickListener(view -> {
            panel.dismiss();
            openConfigPicker();
        });
        content.addView(importButton, new LinearLayout.LayoutParams(-1, dp(48)));
        if (!profiles.isEmpty()) {
            TextView connect = settingsDialogButton(vpnConnected ? "Disconnect VPN" : "Connect selected profile", false);
            connect.setOnClickListener(view -> {
                panel.dismiss();
                toggleVpn();
            });
            LinearLayout.LayoutParams connectParams = new LinearLayout.LayoutParams(-1, dp(44));
            connectParams.topMargin = dp(7);
            content.addView(connect, connectParams);
        }
        TextView guide = new TextView(this);
        guide.setText(R.string.wireguard_free_profile_guide);
        guide.setTextColor(ACCENT);
        guide.setTextSize(12);
        guide.setGravity(Gravity.CENTER);
        guide.setPadding(0, dp(10), 0, dp(4));
        guide.setOnClickListener(view -> {
            panel.dismiss();
            addTab("https://protonvpn.com/support/wireguard-configurations/");
        });
        content.addView(guide);

        panel.setContentView(content);
        panel.setCanceledOnTouchOutside(true);
        panel.show();
        Window window = panel.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0.55f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            int screenHeight = getResources().getDisplayMetrics().heightPixels;
            window.setLayout(-1, Math.min(dp(650), screenHeight - dp(40)));
            window.setGravity(Gravity.BOTTOM);
        }
    }

    private void confirmRemoveVpnProfile(EncryptedConfigStore.Profile profile, Dialog panel) {
        String selectedProfileId = safeSelectedVpnProfileId();
        if (vpnConnected && (selectedProfileId == null || profile.id.equals(selectedProfileId))) {
            showToast("Disconnect the VPN before removing its active profile");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Remove VPN profile?")
                .setMessage("Remove the encrypted profile \"" + profile.name + "\" from this device?")
                .setPositiveButton("Remove", (dialog, which) -> {
                    try {
                        configStore.removeProfile(profile.id);
                        panel.dismiss();
                        showVpnProfiles();
                    } catch (Exception exception) {
                        showToast("Could not remove VPN profile");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String safeSelectedVpnProfileId() {
        try {
            return configStore.selectedProfileId();
        } catch (Exception exception) {
            return null;
        }
    }

    private TextView settingsDialogButton(String label, boolean primary) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextColor(primary ? BACKGROUND : TEXT);
        button.setTextSize(14);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setBackground(rounded(primary ? ACCENT : SURFACE, dp(14), 0));
        button.setFocusable(true);
        return button;
    }

    private static byte[] readLimited(InputStream input, int maxBytes) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            total += count;
            if (total > maxBytes) throw new IllegalArgumentException("Configuration exceeds size limit");
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }

    private void toggleVpn() {
        if (vpnController.isBusy()) {
            showToast("WireGuard VPN is busy");
            return;
        }
        if (vpnConnected) {
            vpnController.disconnect(getApplicationContext(), vpnListener);
            return;
        }
        try {
            if (configStore.selectedProfileId() == null) {
                showVpnProfiles();
                return;
            }
        } catch (Exception exception) {
            showToast("Could not read the selected VPN profile");
            return;
        }
        Intent prepare = VpnService.prepare(this);
        if (prepare != null) {
            vpnPermissionLauncher.launch(prepare);
        } else {
            startVpnWithSavedConfig();
        }
    }

    private void startVpnWithSavedConfig() {
        new Thread(() -> {
            byte[] config = null;
            try {
                config = configStore.loadSelectedProfile();
                if (config == null) {
                    mainHandler.post(() -> showToast("Import a WireGuard configuration first"));
                    return;
                }
                vpnController.connect(getApplicationContext(), config, vpnListener);
            } catch (Exception exception) {
                mainHandler.post(() -> showToast("Could not read the encrypted WireGuard configuration"));
            } finally {
                if (config != null) java.util.Arrays.fill(config, (byte) 0);
            }
        }, "vale-vpn-config").start();
    }

    private void showToast(String message) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        } else {
            mainHandler.post(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show());
        }
    }

    private void hideKeyboard() {
        InputMethodManager manager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        manager.hideSoftInputFromWindow(addressBar.getWindowToken(), 0);
        addressBar.clearFocus();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private String initialTarget(Intent intent) {
        if (intent == null) return null;
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            return intent.getData().toString();
        }
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            return text == null ? null : text.toString();
        }
        return null;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String target = initialTarget(intent);
        if (target != null) loadAddress(target);
    }

    private void handleBackNavigation() {
        if (selectedTab != null && selectedTab.webView.canGoBack()) {
            selectedTab.webView.goBack();
        } else if (selectedTab != null && !selectedTab.home) {
            loadHomepage(selectedTab);
        } else if (tabs.size() > 1) {
            closeTab(tabs.indexOf(selectedTab));
        } else {
            finish();
        }
    }

    @Override
    protected void onPause() {
        for (BrowserTab tab : tabs) tab.webView.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        for (BrowserTab tab : tabs) tab.webView.onResume();
        vpnController.refresh(getApplicationContext(), vpnListener);
    }

    @Override
    protected void onDestroy() {
        if (pageInspector != null) pageInspector.dispose();
        vpnController.clearListener(vpnListener);
        CookieManager manager = CookieManager.getInstance();
        manager.setAcceptCookie(false);
        manager.removeAllCookies(null);
        manager.flush();
        WebStorage.getInstance().deleteAllData();
        for (BrowserTab tab : tabs) {
            tab.webView.stopLoading();
            tab.webView.clearHistory();
            tab.webView.clearCache(true);
            tab.webView.clearFormData();
            tab.webView.destroy();
        }
        tabs.clear();
        super.onDestroy();
    }
}
