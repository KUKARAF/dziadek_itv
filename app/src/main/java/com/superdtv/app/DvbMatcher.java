package com.superdtv.app;

import java.util.List;
import java.util.Locale;

/** Finds the scanned broadcast service that a "match" name refers to. */
public final class DvbMatcher {
    public static final class Service {
        public final int type;
        public final int index;
        public final String name;
        public final boolean hd;
        public final boolean scrambled;

        public Service(int type, int index, String name, boolean hd, boolean scrambled) {
            this.type = type;
            this.index = index;
            this.name = name;
            this.hd = hd;
            this.scrambled = scrambled;
        }
    }

    static String normalise(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /**
     * Case and spacing are ignored. Among duplicates: free-to-air before scrambled, then TV
     * before radio, then HD before SD, then list order. Returns null if nothing matches.
     */
    public static Service find(List<Service> services, String match) {
        String wanted = normalise(match);
        Service best = null;
        for (Service s : services) {
            if (normalise(s.name).equals(wanted) && (best == null || rank(s) < rank(best))) best = s;
        }
        return best;
    }

    private static int rank(Service s) {
        return (s.scrambled ? 4 : 0) + (s.type != 0 ? 2 : 0) + (s.hd ? 0 : 1);
    }
}
