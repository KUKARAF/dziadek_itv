package com.superdtv.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;
import org.junit.Test;

public class ScheduleTest {
    private static final long MIN = 60_000;

    private static Programme p(long startMin, long endMin, String title) {
        return new Programme(startMin * MIN, endMin * MIN, title);
    }

    private static String titles(List<Programme> list) {
        StringBuilder out = new StringBuilder();
        for (Programme p : list) out.append(p.title);
        return out.toString();
    }

    @Test
    public void currentAndNext() {
        List<Programme> list = Arrays.asList(p(0, 30, "a"), p(30, 90, "b"), p(100, 120, "c"));
        assertEquals("a", Schedule.current(list, 0).title);
        assertEquals("b", Schedule.current(list, 30 * MIN).title);
        assertEquals("c", Schedule.next(list, 30 * MIN).title);
        assertNull(Schedule.current(list, 95 * MIN)); // a gap
        assertEquals("c", Schedule.next(list, 95 * MIN).title);
        assertNull(Schedule.next(list, 110 * MIN));
        assertEquals("bc", titles(Schedule.upcoming(list, 30 * MIN)));
    }

    @Test
    public void progressAndTimeLeft() {
        Programme p = p(0, 60, "a");
        assertEquals(0, Schedule.percent(p, -MIN));
        assertEquals(25, Schedule.percent(p, 15 * MIN));
        assertEquals(100, Schedule.percent(p, 70 * MIN));
        assertEquals(60, Schedule.minutesLeft(p, 0));
        assertEquals(1, Schedule.minutesLeft(p, 60 * MIN - 1));
        assertEquals(0, Schedule.minutesLeft(p, 61 * MIN));
    }

    @Test
    public void normaliseSortsAndDropsRepeatsAndRubbish() {
        assertEquals("ab", titles(Schedule.normalise(Arrays.asList(
                p(30, 60, "b"), p(0, 30, "a"), p(30, 60, "x"), p(60, 60, "y"), p(70, 80, "")))));
    }

    @Test
    public void newsReplacesWhatItCoversAndKeepsTheRest() {
        List<Programme> known = Arrays.asList(p(0, 30, "a"), p(30, 60, "b"), p(60, 90, "c"));
        List<Programme> news = Collections.singletonList(p(30, 70, "B"));
        assertEquals("B", titles(Schedule.merge(known, news, 40 * MIN)));
        assertEquals("Bc", titles(Schedule.merge(known,
                Collections.singletonList(p(30, 60, "B")), 40 * MIN)));
        assertEquals("bc", titles(Schedule.merge(known, Collections.emptyList(), 40 * MIN)));
    }

    @Test
    public void clockFollowsTheZoneThroughSummerTime() {
        TimeZone warsaw = TimeZone.getTimeZone("Europe/Warsaw");
        assertEquals("19:00", Schedule.clock(1798480800000L, warsaw));        // 28 December
        long summer = Schedule.epoch(2026, 7, 1, 17, 0, 0);
        assertEquals("19:00", Schedule.clock(summer, warsaw));
    }

    @Test
    public void localFieldsBecomeEpoch() {
        assertEquals(1798480800000L, Schedule.epoch(2026, 12, 28, 19, 0, 60));
        assertEquals(Schedule.epoch(2026, 12, 31, 23, 30, 0), Schedule.epoch(2027, 1, 1, 0, 30, 60));
    }
}
