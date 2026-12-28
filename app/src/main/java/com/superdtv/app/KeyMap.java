package com.superdtv.app;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Maps Android key codes to what the app does. The box may ship
 * /system/etc/remote_key_config.xml describing its remote; it adds to the standard codes.
 */
public final class KeyMap {
    public static final int NONE = -1;
    // 0..9 are the digits themselves.
    public static final int CHANNEL_UP = 10;
    public static final int CHANNEL_DOWN = 11;
    public static final int OK = 12;
    public static final int BACK = 13;
    public static final int RECALL = 14;
    public static final int VOLUME_UP = 15;
    public static final int VOLUME_DOWN = 16;
    public static final int INFO = 17;
    public static final int GUIDE = 18;

    private static final Pattern ENTRY = Pattern.compile("<(KEYCODE_\\w+)>\\s*(\\d+)\\s*</\\1>");

    private final Map<Integer, Integer> actions = new HashMap<>();

    public KeyMap() {
        for (int d = 0; d <= 9; d++) {
            actions.put(7 + d, d);    // KEYCODE_0..9
            actions.put(144 + d, d);  // KEYCODE_NUMPAD_0..9
        }
        put(CHANNEL_UP, 166, 19, 92);    // CHANNEL_UP, DPAD_UP, PAGE_UP
        put(CHANNEL_DOWN, 167, 20, 93);  // CHANNEL_DOWN, DPAD_DOWN, PAGE_DOWN
        put(OK, 23, 66, 160);            // DPAD_CENTER, ENTER, NUMPAD_ENTER
        put(INFO, 165);
        put(GUIDE, 172);                 // GUIDE: the remote's EPG button
        put(BACK, 4);
        put(RECALL, 2032, 229);          // vendor recall key, LAST_CHANNEL
        put(VOLUME_UP, 22);              // right/left change volume, as the vendor app did
        put(VOLUME_DOWN, 21);
    }

    private void put(int action, int... keyCodes) {
        for (int code : keyCodes) actions.put(code, action);
    }

    public void addVendorConfig(String xml) {
        Matcher m = ENTRY.matcher(xml);
        while (m.find()) {
            int action = actionFor(m.group(1));
            int code;
            try {
                code = Integer.parseInt(m.group(2));
            } catch (NumberFormatException e) {
                continue;
            }
            if (action != NONE && code != 0) actions.put(code, action);
        }
    }

    private static int actionFor(String name) {
        if (name.matches("KEYCODE_[0-9]")) return name.charAt(8) - '0';
        switch (name) {
            case "KEYCODE_CHANNEL_UP":
            case "KEYCODE_UP":
            case "KEYCODE_PAGE_UP":
                return CHANNEL_UP;
            case "KEYCODE_CHANNEL_DOWN":
            case "KEYCODE_DOWN":
            case "KEYCODE_PAGE_DOWN":
                return CHANNEL_DOWN;
            case "KEYCODE_OK":
                return OK;
            case "KEYCODE_INFO":
                return INFO;
            case "KEYCODE_EPG":
                return GUIDE;
            case "KEYCODE_EXIT":
                return BACK;
            case "KEYCODE_RECALL":
                return RECALL;
            case "KEYCODE_LEFT":
                return VOLUME_DOWN;
            case "KEYCODE_RIGHT":
                return VOLUME_UP;
            default:
                return NONE;
        }
    }

    public int action(int keyCode) {
        Integer action = actions.get(keyCode);
        return action == null ? NONE : action;
    }
}
