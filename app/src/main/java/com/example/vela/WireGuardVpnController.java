package com.example.vela;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.wireguard.android.backend.Backend;
import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.Config;

import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class WireGuardVpnController {
    interface Listener {
        void onState(String message, Boolean connected);
    }

    private static final String TUNNEL_NAME = "VALE";
    private static final WireGuardVpnController INSTANCE = new WireGuardVpnController();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Backend backend;
    private Tunnel tunnel;
    private boolean busy;
    private volatile Boolean currentStatus;
    private volatile Listener statusListener;

    private WireGuardVpnController() {}

    static WireGuardVpnController getInstance() {
        return INSTANCE;
    }

    synchronized boolean isBusy() {
        return busy;
    }

    synchronized void clearListener(Listener listener) {
        if (statusListener == listener) statusListener = null;
    }

    void refresh(Context context, Listener listener) {
        run(context, listener, "Checking VPN…", appContext -> {
            Backend currentBackend = backendFor(appContext);
            Tunnel currentTunnel = tunnelFor();
            Tunnel.State state = currentBackend.getState(currentTunnel);
            return state == Tunnel.State.UP
                    ? new Result("VPN connected", true)
                    : new Result("VPN disconnected", false);
        });
    }

    void connect(Context context, byte[] configBytes, Listener listener) {
        if (configBytes == null || configBytes.length == 0) {
            post(listener, "Import a WireGuard configuration first", false);
            return;
        }
        byte[] configCopy = configBytes.clone();
        boolean accepted = run(context, listener, "Connecting WireGuard…", appContext -> {
            Config config;
            try {
                config = Config.parse(new ByteArrayInputStream(configCopy));
            } finally {
                Arrays.fill(configCopy, (byte) 0);
            }
            Backend currentBackend = backendFor(appContext);
            Tunnel currentTunnel = tunnelFor();
            Tunnel.State result = currentBackend.setState(currentTunnel, Tunnel.State.UP, config);
            if (result != Tunnel.State.UP
                    || currentBackend.getState(currentTunnel) != Tunnel.State.UP) {
                throw new IllegalStateException("Tunnel did not reach the connected state");
            }
            return new Result("VPN connected", true);
        });
        if (!accepted) Arrays.fill(configCopy, (byte) 0);
    }

    void disconnect(Context context, Listener listener) {
        run(context, listener, "Disconnecting WireGuard…", appContext -> {
            Backend currentBackend = backendFor(appContext);
            Tunnel currentTunnel = tunnelFor();
            Tunnel.State result = currentBackend.setState(currentTunnel, Tunnel.State.DOWN, null);
            if (result != Tunnel.State.DOWN
                    || currentBackend.getState(currentTunnel) != Tunnel.State.DOWN) {
                throw new IllegalStateException("Tunnel did not reach the disconnected state");
            }
            return new Result("VPN disconnected", false);
        });
    }

    private boolean run(Context context, Listener listener, String progress, Operation operation) {
        synchronized (this) {
            if (busy) {
                post(listener, "VPN operation already in progress", currentStatus);
                return false;
            }
            busy = true;
            statusListener = listener;
        }
        post(listener, progress, currentStatus);
        executor.execute(() -> {
            try {
                Result result = operation.run(context.getApplicationContext());
                currentStatus = result.connected;
                post(listener, result.message, result.connected);
            } catch (Exception exception) {
                Boolean status = readCurrentStatus(context.getApplicationContext());
                currentStatus = status;
                post(listener,
                        status == null ? "VPN state unavailable" : "VPN operation failed. Check the imported configuration and try again.",
                        status);
            } finally {
                synchronized (WireGuardVpnController.this) {
                    busy = false;
                }
            }
        });
        return true;
    }

    private Boolean readCurrentStatus(Context context) {
        try {
            Backend currentBackend = backendFor(context);
            Tunnel currentTunnel = tunnelFor();
            return currentBackend.getState(currentTunnel) == Tunnel.State.UP;
        } catch (Exception exception) {
            return null;
        }
    }

    private synchronized Backend backendFor(Context context) {
        if (backend == null) backend = new GoBackend(context.getApplicationContext());
        return backend;
    }

    private synchronized Tunnel tunnelFor() {
        if (tunnel == null) {
            tunnel = new Tunnel() {
                @Override
                public String getName() {
                    return TUNNEL_NAME;
                }

                @Override
                public void onStateChange(State newState) {
                    if (newState != State.UP && newState != State.DOWN) return;
                    boolean isConnected = newState == State.UP;
                    currentStatus = isConnected;
                    Listener listener = statusListener;
                    if (listener != null) {
                        post(listener, isConnected ? "VPN connected" : "VPN disconnected", isConnected);
                    }
                }
            };
        }
        return tunnel;
    }

    private void post(Listener listener, String message, Boolean connected) {
        mainHandler.post(() -> listener.onState(message, connected));
    }

    private interface Operation {
        Result run(Context context) throws Exception;
    }

    private static final class Result {
        final String message;
        final boolean connected;

        Result(String message, boolean connected) {
            this.message = message;
            this.connected = connected;
        }
    }
}
