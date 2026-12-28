package com.superdtv.app;

import android.os.Handler;
import android.os.Looper;
import com.superdtv.MW;

/**
 * Receives native callbacks. A single object is registered once per process, because the
 * library keeps a global reference to it.
 */
public final class MwEvents {
    public interface Listener {
        /** status: 0 OK, 1 no channel, 2 no signal, 3 no video, 4 no audio, 5 scrambled. */
        void onPlayStatus(int status);
    }

    private static final MwEvents INSTANCE = new MwEvents();
    private static boolean registered;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Listener listener;

    public static void listen(Listener listener) {
        INSTANCE.listener = listener;
        if (listener != null && Dvb.isAvailable() && !registered) {
            MW.register_event_cb(INSTANCE);
            MW.register_event_type(0, true);
            registered = true;
        }
    }

    /** Called from native code, on a native thread. */
    public void onMwEventCallback(int type, final int subType, int p1, int p2, Object data) {
        if (type != 0) return;
        main.post(() -> {
            Listener l = listener;
            if (l != null) l.onPlayStatus(subType);
        });
    }
}
