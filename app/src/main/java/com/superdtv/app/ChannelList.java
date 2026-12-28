package com.superdtv.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The single numbered list of DVB and IPTV channels. */
public final class ChannelList {
    private final TreeMap<Integer, Channel> byNumber = new TreeMap<>();
    /** Every number written in the file, including entries that were skipped. */
    private final Set<Integer> reserved = new HashSet<>();
    /** Match names of hidden DVB entries. */
    private final List<String> hidden = new ArrayList<>();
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
            if (number >= 1) list.reserved.add(number);
            String type = o.optString("type");
            boolean dvb = type.equals("dvb");
            String target = o.optString(dvb ? "match" : "url").trim();
            if (number < 1 || number > 9999) {
                list.problems.add("entry " + i + ": number must be 1-9999");
            } else if (!dvb && !type.equals("iptv")) {
                list.problems.add("entry " + i + ": unknown type");
            } else if (target.isEmpty()) {
                list.problems.add("entry " + i + ": missing " + (dvb ? "match" : "url"));
            } else if (dvb && o.optBoolean("hidden")) {
                list.hidden.add(target);
            } else {
                String name = o.optString("name").trim();
                if (name.isEmpty()) name = dvb ? target : "IPTV " + number;
                String guideId = dvb ? "" : o.optString("epgStreamId").trim();
                if (!guideId.isEmpty() && !guideId.matches("\\d+")) {
                    list.problems.add("entry " + i + ": epgStreamId must be a number, ignored");
                    guideId = "";
                }
                list.add(new Channel(number, name, dvb ? Channel.Type.DVB : Channel.Type.IPTV,
                        dvb ? target : null, dvb ? null : target, guideId.isEmpty() ? null : guideId));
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

    /** A list of just the channels of one type, keeping their numbers. */
    public ChannelList only(Channel.Type type) {
        ChannelList result = new ChannelList();
        for (Channel c : byNumber.values()) {
            if (c.type == type) result.add(c);
        }
        result.problems.addAll(problems);
        return result;
    }

    public boolean isEmpty() {
        return byNumber.isEmpty();
    }

    public int size() {
        return byNumber.size();
    }

    /**
     * Lists every scanned TV service that no entry matched, in scan order. Each gets the lowest
     * number that is free: not written in the file (even by a skipped or unmatched entry).
     * Entries keep their numbers. Radio services and those of hidden entries are left out.
     */
    public void addScanned(List<DvbMatcher.Service> services) {
        Set<DvbMatcher.Service> matched = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Channel c : byNumber.values()) {
            if (c.type != Channel.Type.DVB) continue;
            DvbMatcher.Service s = DvbMatcher.find(services, c.match);
            if (s != null) matched.add(s);
        }
        // Hiding a name hides every service of that name, not only the preferred one.
        for (String name : hidden) {
            for (DvbMatcher.Service s : services) {
                if (DvbMatcher.normalise(s.name).equals(DvbMatcher.normalise(name))) matched.add(s);
            }
        }
        int next = 1;
        for (DvbMatcher.Service s : services) {
            if (s.type != 0 || matched.contains(s)) continue; // 0 is TV, others are radio
            while (reserved.contains(next)) next++;
            if (next > 9999) {
                problems.add("no free number left for " + s.name);
                return;
            }
            add(new Channel(next, s.name, Channel.Type.DVB, s.name, null));
            next++;
        }
    }

    public Channel get(int number) {
        return byNumber.get(number);
    }

    /** Every channel in number order. */
    public List<Channel> all() {
        return new ArrayList<>(byNumber.values());
    }

    public boolean hasHidden() {
        return !hidden.isEmpty();
    }

    /** The channel with this number, else (removed or hidden since) the first one. */
    public Channel getOrFirst(int number) {
        Channel channel = get(number);
        return channel != null ? channel : first();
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
