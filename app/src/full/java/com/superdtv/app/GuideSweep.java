package com.superdtv.app;

import android.os.Handler;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;

/**
 * The box receives the antenna guide only for the multiplex it is tuned to. While the tuner is
 * idle, this tunes it to each multiplex in turn, showing and playing nothing, and reads what
 * arrives. All on the main thread, like every other tuning, so the two cannot cross.
 */
public final class GuideSweep {
    private static final long START_MS = 5000;
    private static final long LISTEN_MS = 15_000;
    private static final long READ_MS = 3000;
    private static final long REPEAT_MS = 20 * 60_000;

    private final Handler handler;
    private final GuideCache guide;
    private final List<Channel> channels = new ArrayList<>();
    private final List<Dvb.Mux> waiting = new ArrayList<>();
    private Dvb.Mux locked;

    private final Runnable next = this::next;
    private final Runnable read = this::read;

    public GuideSweep(Handler handler, GuideCache guide) {
        this.handler = handler;
        this.guide = guide;
    }

    /** Call only when the tuner is not wanted for a picture; stop() before it is again. */
    public void start(List<Channel> all) {
        stop();
        channels.clear();
        for (Channel c : all) {
            if (c.type == Channel.Type.DVB) channels.add(c);
        }
        handler.postDelayed(next, START_MS);
    }

    public void stop() {
        handler.removeCallbacks(next);
        handler.removeCallbacks(read);
        waiting.clear();
        release();
    }

    private void release() {
        if (locked != null) Dvb.unlock(locked);
        locked = null;
    }

    /** Releases the multiplex in hand and takes the next; after the last, waits a while. */
    private void next() {
        boolean done = locked != null && waiting.isEmpty();
        release();
        if (!done) {
            if (waiting.isEmpty()) waiting.addAll(Dvb.muxes(channels));
            while (!waiting.isEmpty()) {
                Dvb.Mux mux = waiting.remove(0);
                if (Dvb.lock(mux)) {
                    locked = mux;
                    handler.postDelayed(read, LISTEN_MS);
                    return;
                }
                Log.w(Dvb.TAG, "guide: no lock on multiplex " + mux.tp);
            }
        }
        handler.postDelayed(next, REPEAT_MS);
    }

    private void read() {
        for (Channel c : locked.channels) guide.refresh(c);
        Log.i(Dvb.TAG, "guide: collected multiplex " + locked.tp + " (" + locked.channels.size()
                + " channels)");
        handler.postDelayed(next, READ_MS);
    }
}
