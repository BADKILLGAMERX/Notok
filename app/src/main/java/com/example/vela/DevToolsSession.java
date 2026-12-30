package com.example.vela;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.webkit.ConsoleMessage;

import java.util.ArrayList;
import java.util.List;

final class DevToolsSession {
    private static final int MAX_ENTRIES = 120;
    private static final int MAX_MESSAGE_LENGTH = 500;
    private final ArrayList<Entry> entries = new ArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private long startedAt;
    private boolean active;
    private boolean notificationPending;
    private Runnable onChange;
    private final Runnable notifyRunnable = () -> {
        Runnable listener;
        synchronized (DevToolsSession.this) {
            notificationPending = false;
            listener = active ? onChange : null;
        }
        if (listener != null) listener.run();
    };

    synchronized void start(Runnable listener) {
        mainHandler.removeCallbacks(notifyRunnable);
        notificationPending = false;
        entries.clear();
        startedAt = SystemClock.elapsedRealtime();
        onChange = listener;
        active = true;
    }

    synchronized void stop() {
        mainHandler.removeCallbacks(notifyRunnable);
        notificationPending = false;
        active = false;
        onChange = null;
        entries.clear();
    }

    void recordRequest(String method, String url, boolean mainFrame, boolean blocked) {
        if (!isActive()) return;
        String location = DevToolsPrivacyPolicy.redactUrl(url);
        if ("[source hidden]".equals(location)) return;
        append(new Entry(
                "NETWORK",
                (blocked ? "BLOCKED " : "REQUEST ")
                        + safeText(method, 12).toUpperCase(java.util.Locale.ROOT)
                        + " " + safeText(location, 350)
                        + (mainFrame ? " · document" : " · resource")
                        + " · response status unavailable"));
    }

    void recordConsole(ConsoleMessage message) {
        if (message == null || !isActive()) return;
        String source = DevToolsPrivacyPolicy.redactUrl(message.sourceId());
        String text = safeText(message.message(), MAX_MESSAGE_LENGTH);
        append(new Entry(
                "CONSOLE",
                message.messageLevel().name() + " " + text
                        + (source.isEmpty() ? "" : "\n" + source + ":" + message.lineNumber())));
    }

    synchronized List<Entry> snapshot() {
        return new ArrayList<>(entries);
    }

    void clear() {
        synchronized (this) {
            entries.clear();
        }
        scheduleNotify();
    }

    private void append(Entry entry) {
        synchronized (this) {
            if (!active) return;
            entries.add(new Entry(entry.category,
                    "+" + (SystemClock.elapsedRealtime() - startedAt) + " ms  " + entry.message));
            if (entries.size() > MAX_ENTRIES) entries.remove(0);
        }
        scheduleNotify();
    }

    private synchronized boolean isActive() {
        return active;
    }

    private void scheduleNotify() {
        synchronized (this) {
            if (!active || notificationPending) return;
            notificationPending = true;
            mainHandler.postDelayed(notifyRunnable, 200);
        }
    }

    private static String safeText(String value, int maxLength) {
        if (value == null) return "";
        String normalized = value.replace('\r', ' ').replace('\n', ' ').trim();
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength) + "…";
    }

    static final class Entry {
        final String category;
        final String message;

        Entry(String category, String message) {
            this.category = category;
            this.message = message;
        }
    }
}
