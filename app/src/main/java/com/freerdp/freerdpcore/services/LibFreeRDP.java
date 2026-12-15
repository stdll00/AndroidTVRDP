package com.freerdp.freerdpcore.services;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import java.util.Arrays;

/** Client callbacks for the pinned upstream Android JNI bridge. */
public final class LibFreeRDP {
    public interface Listener {
        boolean verify(byte[] pem, String host, int port, int flags);
        boolean authenticate(StringBuilder user, StringBuilder domain, StringBuilder password);
        boolean allowCamera();
        void resize(int width, int height);
        void damage(long instance, int x, int y, int width, int height);
        void networkRtt(long millis);
        void connected();
        void finished(String error);
    }

    static {
        System.loadLibrary("freerdp-android");
        System.loadLibrary("freerdp-client3");
        System.loadLibrary("freerdp3");
        System.loadLibrary("winpr3");
    }

    private static volatile LibFreeRDP active;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private final long instance;
    private final boolean viewOnly;
    private boolean closing;

    // FreeRDP's android_jni_callback.c constructs this object in JNI_OnLoad
    // to resolve static callbacks. It never owns a session or becomes active.
    private LibFreeRDP() {
        this(0, true, null);
    }

    private LibFreeRDP(long instance, boolean viewOnly, Listener listener) {
        this.viewOnly = viewOnly;
        this.instance = instance;
        this.listener = listener;
    }

    public static LibFreeRDP connect(Context context, String[] options, boolean inputFirst,
                                     long shadowSession, boolean control, Listener listener) {
        if (active != null) {
            throw new IllegalStateException("Wait for the previous session to close.");
        }
        long handle = freerdp_new(context.getApplicationContext());
        if (handle == 0) {
            throw new IllegalStateException("FreeRDP could not initialize.");
        }
        if (!freerdp_parse_arguments(handle, options) || !requireCertificate(handle)
                || !checkSessionMode(handle, shadowSession, control)) {
            freerdp_free(handle);
            throw new IllegalStateException("FreeRDP rejected the connection configuration.");
        }
        setInputPriority(handle, inputFirst);
        observeNetworkRtt(handle);
        LibFreeRDP connection = new LibFreeRDP(handle, shadowSession != 0 && !control, listener);
        active = connection;
        if (!freerdp_connect(handle)) {
            active = null;
            freerdp_free(handle);
            throw new IllegalStateException("FreeRDP could not start the connection.");
        }
        return connection;
    }

    public static boolean supportsCamera() {
        return freerdp_has_camera_redirection();
    }

    public void sendKey(int virtualKey, boolean down) {
        if (!viewOnly && !closing && active == this) {
            freerdp_send_key_event(instance, virtualKey, down);
        }
    }

    public void close() {
        if (!closing && active == this) {
            closing = true;
            freerdp_disconnect(instance);
        }
    }

    public static boolean copyDamage(long handle, Bitmap bitmap, int x, int y, int w, int h) {
        return freerdp_update_graphics(handle, bitmap, x, y, w, h);
    }

    private static LibFreeRDP get(long handle) {
        LibFreeRDP current = active;
        return current != null && current.instance == handle ? current : null;
    }

    private static boolean verifyCertificate(long handle, byte[] pem, String host, int port, int flags) {
        LibFreeRDP current = get(handle);
        return current != null && current.listener.verify(pem, host, port, flags);
    }

    private static boolean OnAuthenticate(long handle, StringBuilder user, StringBuilder domain,
                                          StringBuilder password) {
        LibFreeRDP current = get(handle);
        return current != null && current.listener.authenticate(user, domain, password);
    }

    private static boolean OnExperimentalFeature(long handle, int feature) {
        LibFreeRDP current = get(handle);
        return feature == 1 && current != null && current.listener.allowCamera();
    }

    private static void OnSettingsChanged(long handle, int w, int h, int depth) {
        LibFreeRDP current = get(handle);
        if (current != null) {
            current.listener.resize(w, h);
        }
    }

    private static void OnGraphicsResize(long handle, int w, int h, int depth) {
        OnSettingsChanged(handle, w, h, depth);
    }

    private static void OnGraphicsUpdate(long handle, int x, int y, int w, int h) {
        LibFreeRDP current = get(handle);
        if (current != null) {
            current.listener.damage(handle, x, y, w, h);
        }
    }

    private static void OnNetworkRtt(long handle, long millis) {
        LibFreeRDP current = get(handle);
        if (current != null) {
            current.listener.networkRtt(millis);
        }
    }

    private static void OnConnectionSuccess(long handle) {
        LibFreeRDP current = get(handle);
        if (current != null) {
            current.main.post(() -> {
                if (!current.closing && active == current) {
                    current.listener.connected();
                }
            });
        }
    }

    private static void finish(long handle, String error) {
        LibFreeRDP current = get(handle);
        if (current != null) {
            current.main.post(() -> {
                boolean cancelled = current.closing;
                current.closing = true;
                Thread worker = new Thread(() -> {
                    join(handle);
                    freerdp_free(handle);
                    current.main.post(() -> {
                        active = null;
                        current.listener.finished(cancelled ? null : error);
                    });
                }, "rdp-cleanup");
                worker.start();
            });
        }
    }

    private static void OnConnectionFailure(long handle) {
        finish(handle, freerdp_get_last_error_string(handle));
    }

    private static void OnDisconnected(long handle) {
        finish(handle, null);
    }

    private static void OnPreConnect(long handle) {}
    private static void OnDisconnecting(long handle) {}
    private static void OnPointerSet(long handle, int[] pixels, int w, int h, int x, int y) {}
    private static void OnPointerSetNull(long handle) {}
    private static void OnPointerSetDefault(long handle) {}
    private static void OnRailWindowUpdate(long handle, long id, int w, int h, int[] pixels) {}

    private static native long freerdp_new(Context context);
    private static native void freerdp_free(long handle);
    private static native boolean freerdp_parse_arguments(long handle, String[] options);
    private static native boolean freerdp_connect(long handle);
    private static native boolean freerdp_disconnect(long handle);
    private static native boolean freerdp_send_key_event(long handle, int key, boolean down);
    private static native boolean freerdp_has_camera_redirection();
    private static native String freerdp_get_last_error_string(long handle);
    private static native boolean freerdp_update_graphics(long handle, Bitmap bitmap, int x, int y, int w, int h);
    private static native boolean checkSessionMode(long handle, long shadowSession, boolean control);
    private static native boolean requireCertificate(long handle);
    private static native void observeNetworkRtt(long handle);
    private static native void setInputPriority(long handle, boolean enabled);
    public static native String avc420Decoder(long handle);
    private static native void join(long handle);
}
