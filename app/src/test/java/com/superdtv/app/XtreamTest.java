package com.superdtv.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;
import java.util.TimeZone;
import org.junit.Test;

public class XtreamTest {
    @Test
    public void apiAddressComesFromTheStreamAddress() {
        assertEquals("http://host:8080/player_api.php?username=a%40b&password=p%2Bq"
                        + "&action=get_short_epg&stream_id=42",
                Xtream.apiUrl("http://host:8080/live/a@b/p+q/42.ts", false, null));
        assertEquals("https://host/player_api.php?username=u&password=p"
                        + "&action=get_simple_data_table&stream_id=7",
                Xtream.apiUrl("https://host/live/u/p/7.m3u8", true, null));
    }

    @Test
    public void anotherStreamsGuideCanBeAskedFor() throws Exception {
        assertEquals("http://host/player_api.php?username=u&password=p&action=get_short_epg&stream_id=99",
                Xtream.apiUrl("http://host/live/u/p/7.ts", false, "99"));
        List<Channel> channels = ChannelList.parse("{\"channels\":["
                + "{\"number\":1,\"type\":\"iptv\",\"url\":\"u\",\"epgStreamId\":99},"
                + "{\"number\":2,\"type\":\"iptv\",\"url\":\"u\",\"epgStreamId\":\"x\"}]}").all();
        assertEquals("99", channels.get(0).epgStreamId);
        assertNull(channels.get(1).epgStreamId);
    }

    @Test
    public void otherAddressesHaveNoGuide() {
        assertNull(Xtream.apiUrl("http://host/abcdef", false, null));
        assertNull(Xtream.apiUrl("http://host/live/u/p/name.ts", false, null));
        assertNull(Xtream.apiUrl("rtsp://host/live/u/p/1.ts", false, null));
        assertNull(Xtream.apiUrl(null, false, null));
    }

    @Test
    public void titlesAreBase64Utf8() {
        assertEquals("Zażółć gęślą", Xtream.decode("WmHFvMOzxYLEhyBnxJnFm2zEhQ=="));
        assertEquals("", Xtream.decode("not base64!"));
    }

    @Test
    public void listingsUseTheServersClockTextNotItsTimestamps() throws Exception {
        // The timestamp is an hour out, as seen from the provider.
        String json = "{\"epg_listings\":["
                + "{\"title\":\"Qg==\",\"start\":\"2026-12-28 21:00:00\",\"end\":\"2026-12-28 22:00:00\"},"
                + "{\"title\":\"QQ==\",\"start\":\"2026-12-28 20:10:00\",\"end\":\"2026-12-28 21:00:00\","
                + "\"start_timestamp\":\"1798488600\",\"stop_timestamp\":\"1798491600\"},"
                + "{\"title\":\"\",\"start\":\"2026-12-28 23:00:00\",\"end\":\"2026-12-28 23:30:00\"}]}";
        List<Programme> list = Xtream.parse(json, TimeZone.getTimeZone("Europe/Amsterdam"));
        assertEquals(2, list.size());
        assertEquals("A", list.get(0).title);
        assertEquals("20:10", Schedule.clock(list.get(0).start, TimeZone.getTimeZone("Europe/Warsaw")));
        assertEquals(1798485000000L, list.get(0).start);
    }

    @Test
    public void timestampsStandInForMissingText() throws Exception {
        List<Programme> list = Xtream.parse("{\"epg_listings\":[{\"title\":\"QQ==\","
                + "\"start_timestamp\":100,\"stop_timestamp\":200}]}", TimeZone.getTimeZone("UTC"));
        assertEquals(100_000, list.get(0).start);
    }

    @Test
    public void serverZoneMustBeKnown() throws Exception {
        assertEquals("Europe/Amsterdam", Xtream.serverZone(
                "{\"server_info\":{\"timezone\":\"Europe/Amsterdam\"}}").getID());
        assertNull(Xtream.serverZone("{\"server_info\":{\"timezone\":\"Nowhere\"}}"));
        assertNull(Xtream.serverZone("{}"));
    }
}
