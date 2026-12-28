package com.superdtv;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.IBinder;
import android.provider.Settings;
import android.util.Log;
import com.superdtv.app.Dvb;

/**
 * Handles standby and the broadcasts the box's firmware may send. The class name and the
 * native declaration are required by the vendor library.
 */
public class DtvService extends Service {
    private static final String PLAY = "com.dtv.player";
    private static final String STOP = "com.dtv.stop";
    private static final String PLAY_STATUS = "com.dtv.play.status";

    public static native int register_dtv_service_cb(Object obj);

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            try {
                handle(context, String.valueOf(intent.getAction()));
            } catch (Throwable t) {
                Log.e(Dvb.TAG, "broadcast failed", t);
            }
        }
    };

    private void handle(Context context, String action) {
        DtvMainActivity activity = DtvMainActivity.visible();
        switch (action) {
            case PLAY:
                if (activity != null) {
                    activity.resumePlayback();
                } else if (Dvb.isAvailable()) {
                    MW.ts_player_play_current(false, true);
                }
                break;
            case STOP:
                if (activity != null) activity.stopPlayback();
                else Dvb.stop();
                break;
            case PLAY_STATUS:
                if (Dvb.isAvailable()) {
                    publishStatus(context, settingsStatus(MW.ts_player_get_play_status()));
                }
                break;
            case Intent.ACTION_SCREEN_OFF:
                if (activity != null) activity.stopPlayback();
                if (Dvb.isAvailable()) MW.enter_standby();
                break;
            case Intent.ACTION_SCREEN_ON:
                if (Dvb.isAvailable()) MW.resume_system();
                if (activity != null) activity.resumePlayback();
                break;
            default:
                break;
        }
    }

    /** Native play status to the values other parts of the firmware read. */
    static int settingsStatus(int status) {
        int[] map = {1, 4, 7, 5, 3, 6};
        return status >= 0 && status < map.length ? map[status] : 0;
    }

    static void publishStatus(Context context, int status) {
        try {
            Settings.System.putInt(context.getContentResolver(), PLAY_STATUS, status);
        } catch (RuntimeException e) {
            Log.w(Dvb.TAG, "cannot write play status", e);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        IntentFilter filter = new IntentFilter();
        filter.addAction(PLAY);
        filter.addAction(STOP);
        filter.addAction(PLAY_STATUS);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(receiver, filter);
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(receiver);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
