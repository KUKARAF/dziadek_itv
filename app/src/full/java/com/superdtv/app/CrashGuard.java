package com.superdtv.app;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * A crash inside the native library cannot be caught. Count loads that never proved
 * stable and stop loading it after a few, so the box cannot sit in a crash loop.
 * The count is cleared by a stable run or a reboot.
 */
public final class CrashGuard {
    public static final int MAX_ATTEMPTS = 3;
    private static final String KEY = "native_load_attempts";

    private CrashGuard() {
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("superdtv_app", Context.MODE_PRIVATE);
    }

    static boolean tryAcquire(Context context) {
        int attempts = prefs(context).getInt(KEY, 0);
        if (attempts >= MAX_ATTEMPTS) return false;
        // commit(), not apply(): it must be on disk before a possible crash.
        return prefs(context).edit().putInt(KEY, attempts + 1).commit();
    }

    public static void markStable(Context context) {
        prefs(context).edit().putInt(KEY, 0).commit();
    }
}
