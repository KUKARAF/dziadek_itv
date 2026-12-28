package com.superdtv.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DvbMatcherTest {
    private final List<DvbMatcher.Service> services = Arrays.asList(
            new DvbMatcher.Service(0, 0, "TVP1", false, false),
            new DvbMatcher.Service(0, 1, "TVP1 ", true, false),
            new DvbMatcher.Service(0, 2, "Sport", true, true),
            new DvbMatcher.Service(0, 3, "Sport", false, false),
            new DvbMatcher.Service(1, 0, "Radio  Jeden", false, false));

    @Test
    public void prefersHdAmongDuplicates() {
        assertEquals(1, DvbMatcher.find(services, "tvp1").index);
    }

    @Test
    public void prefersFreeToAir() {
        assertEquals(3, DvbMatcher.find(services, "Sport").index);
    }

    @Test
    public void findsRadioIgnoringSpacing() {
        assertEquals(1, DvbMatcher.find(services, "radio jeden").type);
    }

    @Test
    public void noPartialMatch() {
        assertNull(DvbMatcher.find(services, "TVP"));
    }
}
