package com.superdtv.app;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The antenna guide kept in a file of the app's own, by service name. The box receives it only
 * while tuned and forgets it with the process. Used from one thread; writes go to another.
 */
public final class GuideStore implements GuideCache.Store {
    private final File file;
    private final Executor writer;
    private final Map<String, List<Programme>> byName = new HashMap<>();

    public GuideStore(File file, Executor writer) {
        this.file = file;
        this.writer = writer;
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            read(out.toString("UTF-8"));
        } catch (IOException | JSONException e) {
            byName.clear(); // none yet, or damaged: it fills again
        }
    }

    private void read(String text) throws JSONException {
        JSONObject all = new JSONObject(text);
        for (Iterator<String> names = all.keys(); names.hasNext(); ) {
            String name = names.next();
            JSONArray entries = all.getJSONArray(name);
            List<Programme> list = new ArrayList<>();
            for (int i = 0; i < entries.length(); i++) {
                JSONArray e = entries.getJSONArray(i);
                list.add(new Programme(e.getLong(0), e.getLong(1), e.getString(2)));
            }
            byName.put(name, list);
        }
    }

    @Override
    public List<Programme> load(Channel channel) {
        List<Programme> list = byName.get(channel.match);
        return list == null ? new ArrayList<>() : list;
    }

    @Override
    public void save(Channel channel, List<Programme> programmes) {
        if (programmes.isEmpty() || same(programmes, load(channel))) return;
        byName.put(channel.match, new ArrayList<>(programmes));
        Map<String, List<Programme>> copy = new HashMap<>(byName);
        writer.execute(() -> write(copy));
    }

    private static boolean same(List<Programme> a, List<Programme> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            Programme x = a.get(i);
            Programme y = b.get(i);
            if (x.start != y.start || x.end != y.end || !x.title.equals(y.title)) return false;
        }
        return true;
    }

    private void write(Map<String, List<Programme>> copy) {
        try {
            JSONObject all = new JSONObject();
            for (Map.Entry<String, List<Programme>> entry : copy.entrySet()) {
                JSONArray entries = new JSONArray();
                for (Programme p : entry.getValue()) {
                    entries.put(new JSONArray().put(p.start).put(p.end).put(p.title));
                }
                all.put(entry.getKey(), entries);
            }
            File temporary = new File(file.getPath() + ".tmp");
            try (OutputStream out = new FileOutputStream(temporary)) {
                out.write(all.toString().getBytes("UTF-8"));
            }
            if (!temporary.renameTo(file)) throw new IOException("rename failed");
        } catch (IOException | JSONException e) {
            System.err.println("SuperDtv: guide not saved: " + e.getClass().getSimpleName());
        }
    }
}
