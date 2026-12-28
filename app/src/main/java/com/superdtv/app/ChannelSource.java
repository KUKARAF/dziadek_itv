package com.superdtv.app;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Chooses where the channel list comes from: a channels.json on the device if it is usable,
 * else the one built into the app. Problems never quote a file, which holds stream addresses.
 */
public final class ChannelSource {
    public static final String FILE_NAME = "channels.json";
    private static final int MAX_BYTES = 1 << 20;

    public interface Opener {
        InputStream open() throws IOException;
    }

    private ChannelSource() {
    }

    /**
     * only limits the list to one type, or is null for all. A device file that cannot be read,
     * parsed or yields no channel is ignored. Returns an empty list if neither works.
     */
    public static ChannelList load(File deviceFile, Opener builtIn, Channel.Type only) {
        String ignored = null;
        if (deviceFile.exists()) {
            try {
                ChannelList list = read(() -> new FileInputStream(deviceFile), only);
                if (!list.isEmpty()) return list;
                ignored = "device file ignored: no usable channel";
            } catch (Exception | StackOverflowError e) {
                ignored = "device file ignored: " + e.getClass().getSimpleName();
            }
        }
        ChannelList list;
        try {
            list = read(builtIn, only);
        } catch (Exception | StackOverflowError e) {
            list = new ChannelList();
            list.problems.add("built-in list unreadable: " + e.getClass().getSimpleName());
        }
        if (ignored != null) list.problems.add(ignored);
        return list;
    }

    private static ChannelList read(Opener opener, Channel.Type only) throws Exception {
        try (InputStream in = opener.open()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
                if (out.size() > MAX_BYTES) throw new IOException("too large");
            }
            ChannelList list = ChannelList.parse(out.toString("UTF-8"));
            return only == null ? list : list.only(only);
        }
    }
}
