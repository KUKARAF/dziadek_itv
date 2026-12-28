package com.superdtv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import com.superdtv.app.CrashGuard;
import com.superdtv.app.SystemProps;

/** Starts television after boot, honouring the vendor app's auto-start setting. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        CrashGuard.markStable(context);
        if (SystemProps.get("persist.sys.oobe.running").equals("1")
                || SystemProps.get("sys.dtv.auto.start.disable").equals("1")) {
            return;
        }
        boolean autoStart = context.getSharedPreferences("dtv_preferences", Context.MODE_PRIVATE)
                .getBoolean("AUTO_START", !SystemProps.get("persist.dtv.d.auto.start").equals("0"));
        if (autoStart) {
            context.startActivity(new Intent(context, DtvMainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        }
    }
}
