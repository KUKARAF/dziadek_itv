package com.superdtv.app;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class AudioTracksTest {
    private static final List<String> TRACKS = Arrays.asList("pol", "eng", "pl");

    @Test
    public void names() {
        assertEquals("polski", AudioTracks.name("pol"));
        assertEquals("polski", AudioTracks.name("PL"));
        assertEquals("angielski", AudioTracks.name("en"));
        assertEquals("nieznany", AudioTracks.name(null));
        assertEquals("nieznany", AudioTracks.name("\0\0\0"));
        assertEquals("swe", AudioTracks.name("swe"));
    }

    @Test
    public void duplicatesAreToldApart() {
        assertEquals("pol#0", AudioTracks.key(TRACKS, 0));
        assertEquals("pol#1", AudioTracks.key(TRACKS, 2));
        assertEquals(2, AudioTracks.find(TRACKS, "pol#1"));
        assertEquals(1, AudioTracks.find(TRACKS, "eng#0"));
    }

    @Test
    public void changedTracks() {
        assertEquals(0, AudioTracks.find(Arrays.asList("pol", "eng"), "pol#1"));
        assertEquals(-1, AudioTracks.find(Arrays.asList("pol"), "ger#0"));
        assertEquals(-1, AudioTracks.find(TRACKS, null));
    }
}
