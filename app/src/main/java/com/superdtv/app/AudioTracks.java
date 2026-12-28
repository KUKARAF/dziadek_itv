package com.superdtv.app;

import java.util.List;
import java.util.Locale;

/**
 * Naming and remembering audio tracks, given their language codes in track order. A choice is
 * kept as the language and which track of that language it is, so it survives a changed order.
 */
public final class AudioTracks {
    private static final String[][] LANGUAGES = {
        {"polski", "pol", "pl"},
        {"angielski", "eng", "en"},
        {"niemiecki", "ger", "deu", "de"},
        {"francuski", "fre", "fra", "fr"},
        {"rosyjski", "rus", "ru"},
        {"ukraiński", "ukr", "uk"},
        {"czeski", "cze", "ces", "cs"},
        {"włoski", "ita", "it"},
        {"hiszpański", "spa", "es"},
        {"oryginalny", "qaa"},
    };

    private AudioTracks() {
    }

    private static String code(String language) {
        String code = language == null ? "" : language.replace("\0", "").trim().toLowerCase(Locale.ROOT);
        for (String[] known : LANGUAGES) {
            for (int i = 1; i < known.length; i++) {
                if (known[i].equals(code)) return known[1];
            }
        }
        return code;
    }

    public static String name(String language) {
        String code = code(language);
        for (String[] known : LANGUAGES) {
            if (known[1].equals(code)) return known[0];
        }
        return code.isEmpty() || code.equals("und") ? "nieznany" : code;
    }

    /** What to remember for the track at index. */
    public static String key(List<String> languages, int index) {
        String code = code(languages.get(index));
        int ordinal = 0;
        for (int i = 0; i < index; i++) {
            if (code(languages.get(i)).equals(code)) ordinal++;
        }
        return code + "#" + ordinal;
    }

    /** The track a remembered key means, or -1. Falls back to the first of the same language. */
    public static int find(List<String> languages, String key) {
        if (key == null || key.indexOf('#') < 0) return -1;
        String code = key.substring(0, key.indexOf('#'));
        int first = -1;
        for (int i = 0; i < languages.size(); i++) {
            if (!code(languages.get(i)).equals(code)) continue;
            if (key(languages, i).equals(key)) return i;
            if (first < 0) first = i;
        }
        return first;
    }
}
