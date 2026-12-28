package com.superdtv.app;

import android.util.Log;

/** android.os.SystemProperties is hidden from the SDK; platform-signed apps may use it. */
public final class SystemProps {
    private SystemProps() {
    }

    public static String get(String key) {
        try {
            return (String) Class.forName("android.os.SystemProperties")
                    .getMethod("get", String.class, String.class).invoke(null, key, "");
        } catch (Exception e) {
            Log.w(Dvb.TAG, "cannot read " + key, e);
            return "";
        }
    }

    public static void set(String key, String value) {
        try {
            Class.forName("android.os.SystemProperties")
                    .getMethod("set", String.class, String.class).invoke(null, key, value);
        } catch (Exception e) {
            Log.w(Dvb.TAG, "cannot set " + key, e);
        }
    }
}
