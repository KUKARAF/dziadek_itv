package com.superdtv.app;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.TextView;
import androidx.media3.datasource.HttpDataSource;

/** What the centre of the screen says while an IPTV channel is not playing. */
public final class IptvStatus {
    private static final String TAG = "SuperDtv";
    /** A channel that starts sooner than this shows no message at all. */
    private static final long CONNECTING_DELAY_MS = 1000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TextView view;
    private final Runnable connecting = () -> show("Łączenie…");
    private boolean waiting;
    private final Runnable tick = this::tick;
    private String reason;
    private long retryAt;

    public IptvStatus(TextView view) {
        this.view = view;
    }

    /** Replaces an error at once; otherwise waits a moment first. */
    public void connecting() {
        if (reason != null) {
            clear();
            connecting.run();
        } else if (view.getVisibility() != View.VISIBLE && !waiting) {
            waiting = true;
            handler.postDelayed(connecting, CONNECTING_DELAY_MS);
        }
    }

    /** error is null when the stream just ended. The caller does the retrying. */
    public void failed(Throwable error, long retryMs) {
        int code = IptvError.code(error);
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof HttpDataSource.InvalidResponseCodeException) {
                code = ((HttpDataSource.InvalidResponseCodeException) t).responseCode;
            }
        }
        clear();
        reason = IptvError.reason(code, error, online());
        if (code != IptvError.NO_CODE) Log.w(TAG, "IPTV status code " + code);
        retryAt = SystemClock.uptimeMillis() + retryMs;
        tick();
    }

    /** Takes down the message and everything pending. */
    public void clear() {
        handler.removeCallbacksAndMessages(null);
        reason = null;
        waiting = false;
        view.setVisibility(View.GONE);
    }

    private void tick() {
        long left = retryAt - SystemClock.uptimeMillis();
        show(IptvError.countdown(reason, left));
        if (left > 0) handler.postDelayed(tick, (left - 1) % 1000 + 1);
    }

    private void show(String text) {
        view.setText(text);
        view.setVisibility(View.VISIBLE);
    }

    private boolean online() {
        ConnectivityManager manager =
                (ConnectivityManager) view.getContext().getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo network = manager.getActiveNetworkInfo();
        return network != null && network.isConnected();
    }
}
