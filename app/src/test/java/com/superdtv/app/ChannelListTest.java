package com.superdtv.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import org.json.JSONException;
import org.junit.Test;

public class ChannelListTest {
    private static final String JSON = "{\"channels\":["
            + "{\"number\":12,\"name\":\"B\",\"type\":\"iptv\",\"url\":\"http://x/y.m3u8\"},"
            + "{\"number\":1,\"name\":\"A\",\"type\":\"dvb\",\"match\":\"TVP1\"},"
            + "{\"number\":5,\"type\":\"dvb\",\"match\":\"Polsat\"}]}";

    @Test
    public void parsesAndOrdersByNumber() throws JSONException {
        ChannelList list = ChannelList.parse(JSON);
        assertEquals(3, list.size());
        assertEquals("A", list.first().name);
        assertEquals("Polsat", list.get(5).name);
        assertEquals(Channel.Type.IPTV, list.get(12).type);
        assertEquals("http://x/y.m3u8", list.get(12).url);
        assertEquals(2, list.maxDigits());
        assertNull(list.get(2));
    }

    @Test
    public void stepsOverGapsAndWraps() throws JSONException {
        ChannelList list = ChannelList.parse(JSON);
        assertEquals(5, list.step(1, 1).number);
        assertEquals(1, list.step(12, 1).number);
        assertEquals(12, list.step(1, -1).number);
        assertEquals(5, list.step(7, -1).number);
    }

    @Test
    public void skipsBadEntries() throws JSONException {
        ChannelList list = ChannelList.parse("{\"channels\":[1,"
                + "{\"number\":0,\"type\":\"dvb\",\"match\":\"a\"},"
                + "{\"number\":2,\"type\":\"cable\",\"url\":\"u\"},"
                + "{\"number\":3,\"type\":\"iptv\"},"
                + "{\"number\":4,\"type\":\"dvb\",\"match\":\"ok\"},"
                + "{\"number\":4,\"type\":\"dvb\",\"match\":\"again\"}]}");
        assertEquals(1, list.size());
        assertEquals("ok", list.get(4).match);
        assertEquals(5, list.problems.size());
    }

    @Test
    public void emptyList() throws JSONException {
        ChannelList list = ChannelList.parse("{\"channels\":[]}");
        assertTrue(list.isEmpty());
        assertNull(list.first());
        assertNull(list.step(1, 1));
        assertEquals(1, list.maxDigits());
    }

    @Test(expected = JSONException.class)
    public void rejectsBrokenJson() throws JSONException {
        ChannelList.parse("{\"channels\":");
    }

    private static DvbMatcher.Service tv(String name) {
        return new DvbMatcher.Service(0, 0, name, false, false);
    }

    private static DvbMatcher.Service radio(String name) {
        return new DvbMatcher.Service(1, 0, name, false, false);
    }

    @Test
    public void addScannedAppendsUnmatchedTvInScanOrder() throws JSONException {
        // 2 is an unmatched dvb entry and 4 an iptv entry: both keep their numbers reserved.
        ChannelList list = ChannelList.parse("{\"channels\":["
                + "{\"number\":1,\"type\":\"dvb\",\"match\":\"TVP1\"},"
                + "{\"number\":2,\"type\":\"dvb\",\"match\":\"Missing\"},"
                + "{\"number\":4,\"type\":\"iptv\",\"url\":\"http://x\"},"
                + "{\"number\":6,\"type\":\"dvb\",\"match\":\"polsat  \"}]}");
        list.addScanned(Arrays.asList(
                tv("TVP1"), radio("Radio 1"), tv("TVN"), tv("Polsat"), tv("Extra")));
        assertEquals(6, list.size());
        assertEquals("TVP1", list.get(1).name);
        assertEquals("Missing", list.get(2).match);
        assertEquals(Channel.Type.IPTV, list.get(4).type);
        assertEquals("TVN", list.get(3).name);
        assertEquals(Channel.Type.DVB, list.get(3).type);
        assertEquals("TVN", list.get(3).match);
        assertEquals("Extra", list.get(5).name);
        assertNull(list.get(7));
        assertEquals(0, list.problems.size());
    }

    @Test
    public void addScannedDoesNotDuplicateMatchedServices() throws JSONException {
        ChannelList list = ChannelList.parse(JSON);
        list.addScanned(Arrays.asList(tv("tvp1"), tv("Polsat")));
        assertEquals(3, list.size());
        assertNull(list.get(2));
    }

    @Test
    public void addScannedWithoutFileEntriesNumbersFromOne() throws JSONException {
        ChannelList list = ChannelList.parse("{\"channels\":[]}");
        list.addScanned(Arrays.asList(tv("A"), tv("B")));
        assertEquals("A", list.get(1).name);
        assertEquals("B", list.get(2).name);
        assertEquals(2, list.size());
    }

    @Test
    public void addScannedSkipsNumbersOfSkippedEntries() throws JSONException {
        ChannelList list = ChannelList.parse("{\"channels\":["
                + "{\"number\":1,\"type\":\"iptv\"},"
                + "{\"number\":2,\"type\":\"cable\",\"url\":\"u\"}]}");
        assertTrue(list.isEmpty());
        list.addScanned(Arrays.asList(tv("A"), tv("B"), tv("C")));
        assertEquals("A", list.get(3).name);
        assertEquals("B", list.get(4).name);
        assertEquals("C", list.get(5).name);
        assertNull(list.get(1));
    }

    @Test
    public void addScannedWithNoServicesAddsNothing() throws JSONException {
        ChannelList list = ChannelList.parse(JSON);
        list.addScanned(Collections.<DvbMatcher.Service>emptyList());
        assertEquals(3, list.size());
    }

    @Test
    public void hiddenDvbEntriesAreNotListedOrReAdded() throws JSONException {
        ChannelList list = ChannelList.parse("{\"channels\":["
                + "{\"number\":1,\"type\":\"dvb\",\"match\":\"TVP1\"},"
                + "{\"number\":2,\"type\":\"dvb\",\"match\":\"tv6\",\"hidden\":true},"
                + "{\"number\":3,\"type\":\"dvb\",\"match\":\"TVN\",\"hidden\":false}]}");
        list.addScanned(Arrays.asList(tv("TVP1"), tv("TV6"), tv("TVN"), tv("TV6"), tv("Extra")));
        assertTrue(list.hasHidden());
        assertEquals(3, list.size());
        assertNull(list.get(2));
        assertEquals("Extra", list.get(4).name);
        assertEquals(3, list.step(1, 1).number);
        assertEquals(1, list.step(3, -1).number);
        // A remembered channel that is now hidden or gone falls back to the first.
        assertEquals(1, list.getOrFirst(2).number);
        assertEquals(1, list.getOrFirst(51).number);
        assertEquals(3, list.getOrFirst(3).number);
        assertEquals(0, list.problems.size());
    }

    @Test
    public void keepsOneTypeWithItsNumbers() throws JSONException {
        ChannelList list = ChannelList.parse(JSON).only(Channel.Type.IPTV);
        assertEquals(1, list.size());
        assertEquals(12, list.first().number);
        assertEquals(12, list.step(12, 1).number);
        assertEquals(2, list.maxDigits());
        assertNull(list.get(1));
    }

    /** The committed example and, when present, the private list must load cleanly. */
    @Test
    public void shippedFilesAreValid() throws Exception {
        for (String name : new String[] {"channels.example.json", "channels.json"}) {
            File file = new File("src/main/assets/" + name);
            if (!file.exists()) continue;
            ChannelList list = ChannelList.parse(
                    new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            assertEquals(name, 0, list.problems.size());
            assertTrue(name, !list.isEmpty());
        }
    }
}
