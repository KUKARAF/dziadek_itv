package com.superdtv.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The single numbered list of DVB and IPTV channels. */
public final class ChannelList {
    private final TreeMap<Integer, Channel> byNumber = new TreeMap<>();
    /** Entries that were skipped, for the log. */
    public final List<String> problems = new ArrayList<>();

    /** Parses channels.json. A bad entry is skipped rather than losing the whole list. */
    public static ChannelList parse(String json) throws JSONException {
        ChannelList list = new ChannelList();
        JSONArray entries = new JSONObject(json).getJSONArray("channels");
        for (int i = 0; i < entries.length(); i++) {
            JSONObject o = entries.optJSONObject(i);
            if (o == null) {
                list.problems.add("entry " + i + ": not an object");
                continue;
            }
            int number = o.optInt("number", -1);
            String type = o.optString("type");
            boolean dvb = type.equals("dvb");
            String target = o.optString(dvb ? "match" : "url").trim();
            if (number < 1 || number > 9999) {
                list.problems.add("entry " + i + ": number must be 1-9999");
            } else if (!dvb && !type.equals("iptv")) {
                list.problems.add("entry " + i + ": unknown type");
            } else if (target.isEmpty()) {
                list.problems.add("entry " + i + ": missing " + (dvb ? "match" : "url"));
            } else {
                String name = o.optString("name").trim();
                if (name.isEmpty()) name = dvb ? target : "IPTV " + number;
                list.add(new Channel(number, name, dvb ? Channel.Type.DVB : Channel.Type.IPTV,
                        dvb ? target : null, dvb ? null : target));
            }
        }
        return list;
    }

    public void add(Channel channel) {
        if (byNumber.containsKey(channel.number)) {
            problems.add("duplicate number " + channel.number);
            return;
        }
        byNumber.put(channel.number, channel);
    }

    public boolean isEmpty() {
        return byNumber.isEmpty();
    }

    public int size() {
        return byNumber.size();
    }

    public Channel get(int number) {
        return byNumber.get(number);
    }

    public Channel first() {
        return byNumber.isEmpty() ? null : byNumber.firstEntry().getValue();
    }

    /** The next higher (step > 0) or lower channel, wrapping around; gaps are skipped. */
    public Channel step(int from, int step) {
        if (byNumber.isEmpty()) return null;
        Map.Entry<Integer, Channel> e = step > 0 ? byNumber.higherEntry(from) : byNumber.lowerEntry(from);
        if (e == null) e = step > 0 ? byNumber.firstEntry() : byNumber.lastEntry();
        return e.getValue();
    }

    /** Digits in the highest channel number. */
    public int maxDigits() {
        return byNumber.isEmpty() ? 1 : String.valueOf(byNumber.lastKey()).length();
    }
}
