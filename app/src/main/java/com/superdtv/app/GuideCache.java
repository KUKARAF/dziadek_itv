package com.superdtv.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * The guide of each channel, fetched away from the UI thread when asked for and out of date.
 * All methods are for one thread; results come back to it through the main executor.
 */
public final class GuideCache {
    /** Where a kind of channel gets its guide. Called on a background thread. */
    public interface Source {
        List<Programme> fetch(Channel channel, boolean full) throws Exception;
    }

    /** Keeps a kind of channel's guide beyond the process. Main thread. */
    public interface Store {
        List<Programme> load(Channel channel);

        void save(Channel channel, List<Programme> programmes);
    }

    public interface Clock {
        long now();
    }

    /** How long an answer holds: for IPTV, then DVB, whose guide fills in as it is received. */
    static final long IPTV_MS = 10 * 60_000;
    static final long IPTV_EMPTY_MS = 60_000;
    static final long DVB_MS = 10_000;
    static final long DVB_EMPTY_MS = 3000;

    private static final class Entry {
        List<Programme> programmes = Collections.emptyList();
        long briefUntil;
        long fullUntil;
    }

    private final Map<Integer, Entry> entries = new HashMap<>();
    private final Map<Integer, Entry> dvbEntries = new HashMap<>();
    private final Set<String> pending = new HashSet<>();
    private final Source iptv;
    private final Source dvb;
    private final Executor iptvThreads;
    private final Executor dvbThread;
    private final Executor main;
    private final Clock clock;
    private Runnable listener = () -> { };
    /** For DVB only. */
    private Store store;

    public GuideCache(Source iptv, Source dvb, Executor iptvThreads, Executor dvbThread,
            Executor main, Clock clock) {
        this.iptv = iptv;
        this.dvb = dvb;
        this.iptvThreads = iptvThreads;
        this.dvbThread = dvbThread;
        this.main = main;
        this.clock = clock;
    }

    /** Run on the main thread after an answer arrives. */
    public void setListener(Runnable listener) {
        this.listener = listener;
    }

    public void setStore(Store store) {
        this.store = store;
    }

    /** Reads this channel's whole guide again, however fresh the last answer. */
    public void refresh(Channel channel) {
        entry(channel);
        fetch(channel, true);
    }

    /** The antenna guide has changed: the next get() reads it again. */
    public void expireDvb() {
        for (Entry entry : dvbEntries.values()) {
            entry.briefUntil = 0;
            entry.fullUntil = 0;
        }
    }

    /** The channel's entry, filled from the store at first; null if there is nothing yet. */
    private Entry entry(Channel channel) {
        Entry entry = entries.get(channel.number);
        if (entry == null && store != null && channel.type == Channel.Type.DVB) {
            List<Programme> saved = store.load(channel);
            if (!saved.isEmpty()) {
                entry = new Entry();
                entry.programmes = saved;
                entries.put(channel.number, entry);
                dvbEntries.put(channel.number, entry);
            }
        }
        return entry;
    }

    public long now() {
        return clock.now();
    }

    /**
     * What is known now: the programme on air and later ones, maybe none. Null if the channel
     * has not been answered yet. Starts a fetch if that is out of date.
     */
    public List<Programme> get(Channel channel, boolean full) {
        Entry entry = entry(channel);
        long now = clock.now();
        if (entry == null || now >= (full ? entry.fullUntil : entry.briefUntil)) {
            fetch(channel, full);
            entry = entries.get(channel.number); // a direct executor has answered already
        }
        return entry == null ? null : Schedule.upcoming(entry.programmes, now);
    }

    private void fetch(Channel channel, boolean full) {
        boolean isDvb = channel.type == Channel.Type.DVB;
        Source source = isDvb ? dvb : iptv;
        String key = channel.number + (full ? "f" : "b");
        if (source == null || !pending.add(key)) return;
        (isDvb ? dvbThread : iptvThreads).execute(() -> {
            List<Programme> result;
            try {
                result = Schedule.normalise(source.fetch(channel, full));
            } catch (Exception e) {
                // The message may quote the address.
                System.err.println("SuperDtv: no guide for channel " + channel.number + ": "
                        + e.getClass().getSimpleName());
                result = new ArrayList<>();
            }
            List<Programme> answer = result;
            main.execute(() -> {
                pending.remove(key);
                keep(channel, full, answer);
                listener.run();
            });
        });
    }

    private void keep(Channel channel, boolean full, List<Programme> news) {
        Entry entry = entries.get(channel.number);
        if (entry == null) entries.put(channel.number, entry = new Entry());
        long now = clock.now();
        entry.programmes = Schedule.merge(entry.programmes, news, now);
        boolean isDvb = channel.type == Channel.Type.DVB;
        long holds = news.isEmpty() ? (isDvb ? DVB_EMPTY_MS : IPTV_EMPTY_MS)
                : (isDvb ? DVB_MS : IPTV_MS);
        entry.briefUntil = now + holds;
        if (full) entry.fullUntil = now + holds;
        if (isDvb) {
            dvbEntries.put(channel.number, entry);
            if (store != null) store.save(channel, entry.programmes);
        }
    }
}
