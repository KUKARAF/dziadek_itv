package com.superdtv.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The guide of an Xtream Codes provider, found from a live stream's address. Addresses hold the
 * account, so they are never logged; neither is any exception message.
 */
public final class Xtream implements GuideCache.Source {
    private static final Pattern LIVE = Pattern.compile(
            "^(https?://[^/?#]+)/live/([^/?#]+)/([^/?#]+)/(\\d+)\\.\\w+$");
    private static final int TIMEOUT_MS = 8000;
    private static final int MAX_BYTES = 4 << 20;

    /** Each server's time zone, by the account request's address. */
    private final Map<String, TimeZone> zones = new ConcurrentHashMap<>();

    /**
     * The guide request for a stream, or null if the address is not of this kind. full asks
     * for everything the provider has, else just the programme on air and a few after it.
     * streamId, if not null, asks about that stream of the same account instead.
     */
    public static String apiUrl(String streamUrl, boolean full, String streamId) {
        if (streamUrl == null) return null;
        Matcher m = LIVE.matcher(streamUrl);
        if (!m.matches()) return null;
        return m.group(1) + "/player_api.php?username=" + recode(m.group(2))
                + "&password=" + recode(m.group(3))
                + "&action=" + (full ? "get_simple_data_table" : "get_short_epg")
                + "&stream_id=" + (streamId != null ? streamId : m.group(4));
    }

    /** The zone the account answer says the server writes times in, or null. */
    static TimeZone serverZone(String json) throws JSONException {
        JSONObject info = new JSONObject(json).optJSONObject("server_info");
        String id = info == null ? "" : info.optString("timezone");
        TimeZone zone = TimeZone.getTimeZone(id);
        // An unknown name silently gives GMT.
        return zone.getID().equals(id) ? zone : null;
    }

    /** From a path segment to a query value. */
    private static String recode(String segment) {
        try {
            return URLEncoder.encode(URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8"), "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return segment;
        }
    }

    /**
     * Titles are base64. Times are read from the server's clock text in its zone: the epoch
     * timestamps beside it have been seen an hour out, so they only stand in for missing text.
     */
    public static List<Programme> parse(String json, TimeZone zone) throws JSONException {
        List<Programme> result = new ArrayList<>();
        JSONArray listings = new JSONObject(json).optJSONArray("epg_listings");
        if (listings == null) return result;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
        format.setTimeZone(zone);
        for (int i = 0; i < listings.length(); i++) {
            JSONObject o = listings.optJSONObject(i);
            if (o == null) continue;
            long start = time(format, o.optString("start"), o.optLong("start_timestamp", 0));
            // The full table calls the end "end", as the short one does.
            long end = time(format, o.optString("end"), o.optLong("stop_timestamp", 0));
            String title = decode(o.optString("title"));
            if (start > 0 && end > start && !title.isEmpty()) {
                result.add(new Programme(start, end, title));
            }
        }
        return Schedule.normalise(result);
    }

    private static long time(SimpleDateFormat format, String text, long timestamp) {
        Date date = format.parse(text, new ParsePosition(0));
        return date != null ? date.getTime() : timestamp * 1000;
    }

    /** Base64 of UTF-8 text, on one line; empty if it is not that. */
    static String decode(String base64) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int bits = 0;
        int count = 0;
        for (int i = 0; i < base64.length(); i++) {
            char c = base64.charAt(i);
            if (c == '=' || Character.isWhitespace(c)) continue;
            int value = c >= 'A' && c <= 'Z' ? c - 'A'
                    : c >= 'a' && c <= 'z' ? c - 'a' + 26
                    : c >= '0' && c <= '9' ? c - '0' + 52
                    : c == '+' ? 62 : c == '/' ? 63 : -1;
            if (value < 0) return "";
            bits = (bits << 6 | value) & 0xFFFFFF;
            count += 6;
            if (count >= 8) {
                count -= 8;
                out.write(bits >> count);
            }
        }
        try {
            return out.toString("UTF-8").replaceAll("\\s+", " ").trim();
        } catch (UnsupportedEncodingException e) {
            return "";
        }
    }

    @Override
    public List<Programme> fetch(Channel channel, boolean full) throws Exception {
        String url = apiUrl(channel.url, full, channel.epgStreamId);
        if (url == null) return new ArrayList<>();
        String account = url.substring(0, url.indexOf("&action="));
        TimeZone zone = zones.get(account);
        if (zone == null) {
            zone = serverZone(download(account));
            if (zone == null) throw new IOException("no server zone");
            zones.put(account, zone);
        }
        return parse(download(url), zone);
    }

    private static String download(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("User-Agent", "SuperDtv");
            if (connection.getResponseCode() != 200) throw new IOException("status");
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                    if (out.size() > MAX_BYTES) throw new IOException("too large");
                }
                return out.toString("UTF-8");
            }
        } finally {
            connection.disconnect();
        }
    }
}
