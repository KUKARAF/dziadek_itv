package com.superdtv.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;
import org.junit.Test;

public class GuideCacheTest {
    private final Channel channel = new Channel(3, "x", Channel.Type.IPTV, null, "u");
    private final List<Runnable> queued = new ArrayList<>();
    private long now = 1000;
    private int fetches;
    private boolean fail;

    private final GuideCache cache = new GuideCache((c, full) -> {
        fetches++;
        if (fail) throw new IOException("secret address");
        return Collections.singletonList(new Programme(0, 10_000_000, "a"));
    }, null, queued::add, null, (Executor) Runnable::run, () -> now);

    private void runQueued() {
        while (!queued.isEmpty()) queued.remove(0).run();
    }

    @Test
    public void fetchesInTheBackgroundOnceAndRemembers() {
        assertNull(cache.get(channel, false));
        assertNull(cache.get(channel, false)); // still pending: not asked twice
        runQueued();
        assertEquals("a", cache.get(channel, false).get(0).title);
        assertEquals(1, fetches);
        now += GuideCache.IPTV_MS;
        cache.get(channel, false);
        runQueued();
        assertEquals(2, fetches);
    }

    @Test
    public void failureGivesNothingAndKeepsWhatWasKnown() {
        fail = true;
        cache.get(channel, false);
        runQueued();
        assertEquals(0, cache.get(channel, false).size());
        fail = false;
        now += GuideCache.IPTV_EMPTY_MS;
        cache.get(channel, false);
        runQueued();
        fail = true;
        now += GuideCache.IPTV_MS;
        cache.get(channel, false);
        runQueued();
        assertEquals(1, cache.get(channel, false).size());
    }

    @Test
    public void savedAntennaGuideIsShownAtOnceAndSurvivesEmptyAnswers() throws Exception {
        Channel dvb = new Channel(1, "d", Channel.Type.DVB, "d", null);
        File file = File.createTempFile("guide", ".json");
        new GuideStore(file, Runnable::run).save(dvb,
                Collections.singletonList(new Programme(0, 10_000_000, "kept \u017c")));
        GuideCache restarted = new GuideCache(null, (c, full) -> new ArrayList<>(), null,
                queued::add, Runnable::run, () -> now);
        restarted.setStore(new GuideStore(file, Runnable::run));
        assertEquals("kept \u017c", restarted.get(dvb, false).get(0).title);
        runQueued();
        assertEquals(1, restarted.get(dvb, false).size());
        file.delete();
    }

    @Test
    public void refreshAndExpiryReadAgain() {
        Channel dvb = new Channel(1, "d", Channel.Type.DVB, "d", null);
        int[] reads = {0};
        GuideCache antenna = new GuideCache(null, (c, full) -> {
            reads[0]++;
            return new ArrayList<>();
        }, null, Runnable::run, Runnable::run, () -> now);
        antenna.get(dvb, true);
        antenna.get(dvb, true);
        antenna.refresh(dvb);
        antenna.expireDvb();
        antenna.get(dvb, false);
        assertEquals(3, reads[0]);
    }

    @Test
    public void aChannelWithNoSourceIsNeverAsked() {
        assertNull(cache.get(new Channel(1, "d", Channel.Type.DVB, "d", null), true));
        assertEquals(0, queued.size());
    }
}
