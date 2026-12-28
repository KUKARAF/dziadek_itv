package com.superdtv.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.util.Log;
import com.superdtv.MW;
import com.superdtv.mw_data;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * The only code that talks to the vendor middleware. It never scans, saves, imports or
 * loads defaults: the scan database made by the vendor app is used as it is.
 */
public final class Dvb {
    public static final String TAG = "SuperDtv";
    private static final int STREAM = AudioManager.STREAM_MUSIC;

    private static boolean tried;
    private static boolean available;
    private static boolean playing;
    /** The zone the middleware writes times in, minutes east of UTC. */
    private static int zoneMinutes;

    private Dvb() {
    }

    public static synchronized boolean isAvailable() {
        return available;
    }

    /** Loads and configures the native library once per process. */
    public static synchronized boolean init(Context context) {
        if (tried) return available;
        tried = true;
        if (!CrashGuard.tryAcquire(context)) {
            Log.e(TAG, "native library skipped after repeated crashes; reboot to retry");
            return false;
        }
        try {
            // MW's static initialiser loads the library.
            Class.forName("com.superdtv.MW", true, Dvb.class.getClassLoader());
            available = MW.get_system_type_supportted_count(0) > 0;
        } catch (Throwable t) {
            Log.e(TAG, "native library failed to load", t);
            CrashGuard.markStable(context); // caught, so no risk of a crash loop
            return false;
        }
        if (!available) {
            Log.e(TAG, "no tuner reported by the middleware");
            CrashGuard.markStable(context);
            return false;
        }
        try {
            configure(context);
            logServices();
        } catch (Throwable t) {
            Log.e(TAG, "middleware configuration failed", t);
        }
        return true;
    }

    /** Pushes the vendor app's saved settings, as it did on each start. Read only. */
    @SuppressWarnings("deprecation")
    private static void configure(Context context) {
        SharedPreferences p = vendorPrefs(context);
        MW.global_set_system_ISO_639_Language_Code(
                context.getResources().getConfiguration().locale.getISO3Language());
        zoneMinutes = currentZoneMinutes();
        MW.global_set_time_zone(zoneMinutes);
        MW.global_set_default_audio_ISO_639_Language_Code(
                p.getString("FIRST_AUDIO_LANGUAGE", "pol"),
                p.getString("SECOND_AUDIO_LANGUAGE", "pol"), false);
        MW.global_set_switch_channel_mode(p.getInt("SWITCH_MODE", 1));
        MW.global_set_dynamic_service_update_mode(0, 15000);

        mw_data.project_config_static_info config = new mw_data.project_config_static_info();
        MW.global_get_project_config_static_info(config);
        // The firmware property overrides the library's default, as in the vendor app.
        String property = SystemProps.get("persist.dtv.d.ant.power.onoff.1");
        int antennaDefault = property.equals("0") ? 0
                : property.equals("1") ? 1 : config.ant_power_1_default_onoff;
        for (int system = 0; system < 5; system++) {
            if (MW.is_system_supportted(0, system)) {
                MW.tuner_ter_set_antenna_power(0, system,
                        p.getInt("ANT_POWER_0_" + system, antennaDefault));
            }
        }
        MW.global_set_lcn_option(p.getBoolean("LCN", true));
        MW.specail_set_keep_service_user_data_while_search(true);

        MW.global_set_int_config(2, p.getInt("DISPLAY_BRIGHTNESS", 50));
        MW.global_set_int_config(0, p.getInt("DISPLAY_CONTRAST", 50));
        MW.global_set_int_config(1, p.getInt("DISPLAY_SATURATION", 50));
        MW.global_set_int_config(3, p.getInt("DISPLAY_HUE", 50));
        MW.global_set_int_config(4, p.getInt("DISPLAY_SHARPNESS", 50));

        // The vendor app may have been left showing only a favourites group or a region.
        if (MW.db_check_service_in_fav_mode()) MW.db_service_set_in_region_mode();
        if (MW.db_get_service_region_current_pos() != 0) MW.db_set_service_region_current_pos(0);
    }

    /**
     * The vendor app keeps its settings beside the scan database, not in shared_prefs. The
     * File overload of getSharedPreferences is hidden from the SDK. Only ever read from it.
     */
    public static SharedPreferences vendorPrefs(Context context) {
        File file = new File(context.getApplicationInfo().dataDir,
                "dtv_user_data/dtv_preferences.xml");
        if (file.exists()) {
            try {
                return (SharedPreferences) Context.class
                        .getMethod("getSharedPreferences", File.class, int.class)
                        .invoke(context, file, Context.MODE_PRIVATE);
            } catch (Exception e) {
                Log.w(TAG, "cannot read " + file, e);
            }
        }
        return context.getSharedPreferences("dtv_preferences", Context.MODE_PRIVATE);
    }

    /** All scanned TV and radio services. Read each time: indexes change after updates. */
    public static List<DvbMatcher.Service> services() {
        List<DvbMatcher.Service> result = new ArrayList<>();
        if (!isAvailable()) return result;
        for (int type = 0; type <= 1; type++) {
            int count = MW.db_get_service_count(type);
            for (int index = 0; index < count; index++) {
                mw_data.service info = new mw_data.service();
                if (MW.db_get_service_info(type, index, info) == 0 && info.service_name != null) {
                    result.add(new DvbMatcher.Service(type, index, info.service_name,
                            info.is_hd != 0, info.is_scrambled));
                }
            }
        }
        return result;
    }

    private static void logServices() {
        List<DvbMatcher.Service> services = services();
        Log.i(TAG, services.size() + " services in the scan database");
        for (DvbMatcher.Service s : services) {
            Log.i(TAG, String.format(Locale.ROOT, "service type=%d index=%d%s%s name=\"%s\"",
                    s.type, s.index, s.hd ? " HD" : "", s.scrambled ? " scrambled" : "", s.name));
        }
    }

    public static void updateVolume(Context context) {
        if (!isAvailable()) return;
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        int max = Math.max(1, audio.getStreamMaxVolume(STREAM));
        MW.global_set_int_config(8, audio.getStreamVolume(STREAM) * 100 / max);
    }

    /** Where on screen the hardware video layer is drawn. */
    public static void setWindow(Context context, int x, int y, int width, int height) {
        if (!isAvailable()) return;
        MW.global_set_int_config(5, vendorPrefs(context).getInt("VIDEO_SCREEN_FORMAT", 1));
        MW.ts_player_set_position(x, y, width, height);
    }

    /** Returns the middleware result: 0 OK, 45 channel locked. */
    public static int play(Context context, DvbMatcher.Service service) {
        if (!isAvailable()) return -1;
        updateVolume(context);
        int result = MW.ts_player_play(service.type, service.index, 0, false);
        if (result == 45 && !vendorPrefs(context).getBoolean("CHANNELLOCK_ONOFF", false)) {
            result = MW.ts_player_play(service.type, service.index, 0, true);
        }
        playing = result == 0;
        return result;
    }

    /** A service's audio tracks and which one is selected, -1 if there are none. */
    public static final class Audio {
        public final List<String> languages = new ArrayList<>();
        public int index = -1;
    }

    public static Audio audio(DvbMatcher.Service service) {
        Audio audio = new Audio();
        if (!isAvailable()) return audio;
        mw_data.service info = new mw_data.service();
        if (MW.db_get_service_info(service.type, service.index, info) != 0 || info.audio_info == null) {
            return audio;
        }
        for (mw_data.aud_info track : info.audio_info) {
            String language = track.ISO_639_language_code;
            audio.languages.add(language == null ? "" : language.replace("\0", "").trim());
        }
        if (!audio.languages.isEmpty()) {
            audio.index = info.audio_index >= 0 && info.audio_index < audio.languages.size()
                    ? info.audio_index : 0;
        }
        return audio;
    }

    /**
     * Switches the playing service's sound, as the vendor app's audio dialog did. Nothing is
     * saved to the scan database. Returns the middleware result, 0 OK.
     */
    public static int switchAudio(int index) {
        return isAvailable() && playing ? MW.ts_player_play_switch_audio_pid(index) : -1;
    }

    private static int currentZoneMinutes() {
        return TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000;
    }

    /**
     * The guide the box has received for the service of this name: what is on and what follows,
     * and with full also today's and tomorrow's schedule. Reads only. Call from one thread.
     */
    public static List<Programme> programmes(String match, boolean full) {
        List<Programme> result = new ArrayList<>();
        DvbMatcher.Service service = DvbMatcher.find(services(), match);
        mw_data.service info = new mw_data.service();
        if (service == null || MW.db_get_service_info(service.type, service.index, info) != 0) {
            return result;
        }
        if (currentZoneMinutes() != zoneMinutes) { // summer time began or ended
            zoneMinutes = currentZoneMinutes();
            MW.global_set_time_zone(zoneMinutes);
        }
        mw_data.epg_pf_event now = new mw_data.epg_pf_event();
        mw_data.epg_pf_event next = new mw_data.epg_pf_event();
        if (MW.epg_get_pf_event(info, now, next) == 0) {
            add(result, now);
            add(result, next);
        }
        mw_data.date today = new mw_data.date();
        if (full && MW.get_date(0, null, today) == 0) {
            for (int day = 0; day <= 1; day++) addDay(result, info, today, day);
        }
        return result;
    }

    private static void addDay(List<Programme> result, mw_data.service info, mw_data.date today, int day) {
        int[] ids;
        try {
            int count = MW.epg_lock_get_schedule_event_count(day, info, today);
            ids = new int[Math.max(0, count)];
            for (int i = 0; i < ids.length; i++) {
                ids[i] = MW.epg_lock_get_schedule_event_id_by_index(day, i, info, today);
            }
        } finally {
            MW.epg_unlock_schedule_event();
        }
        mw_data.epg_schedule_event e = new mw_data.epg_schedule_event();
        for (int id : ids) {
            if (MW.epg_get_schedule_event_by_event_id(day, id, info, today, e) != 0) continue;
            add(result, e.event_name,
                    Schedule.epoch(e.start_year, e.start_month, e.start_day, e.start_hour,
                            e.start_minute, zoneMinutes),
                    Schedule.epoch(e.end_year, e.end_month, e.end_day, e.end_hour, e.end_minute,
                            zoneMinutes));
        }
    }

    private static void add(List<Programme> result, mw_data.epg_pf_event e) {
        add(result, e.event_name,
                Schedule.epoch(e.start_year, e.start_month, e.start_day, e.start_hour,
                        e.start_minute, zoneMinutes),
                Schedule.epoch(e.end_year, e.end_month, e.end_day, e.end_hour, e.end_minute,
                        zoneMinutes));
    }

    private static void add(List<Programme> result, String name, long start, long end) {
        if (name == null) return;
        String title = name.replace("\0", "").trim();
        if (!title.isEmpty() && end > start) result.add(new Programme(start, end, title));
    }

    /** A terrestrial multiplex and the listed channels it carries. */
    public static final class Mux {
        public final int system;
        public final int tp;
        public final List<Channel> channels = new ArrayList<>();

        private Mux(int system, int tp) {
            this.system = system;
            this.tp = tp;
        }
    }

    /** The multiplexes of these DVB channels. Reads only. */
    public static List<Mux> muxes(List<Channel> channels) {
        Map<String, Mux> result = new LinkedHashMap<>();
        List<DvbMatcher.Service> services = services();
        for (Channel c : channels) {
            DvbMatcher.Service service = DvbMatcher.find(services, c.match);
            mw_data.service info = new mw_data.service();
            // 0 is DVB-T; nothing else has been tried.
            if (service == null || MW.db_get_service_info(service.type, service.index, info) != 0
                    || info.system_type != 0) {
                continue;
            }
            String key = info.system_type + "/" + info.tp_index;
            Mux mux = result.get(key);
            if (mux == null) result.put(key, mux = new Mux(info.system_type, info.tp_index));
            mux.channels.add(c);
        }
        return new ArrayList<>(result.values());
    }

    /**
     * Tunes to a multiplex without playing anything, so that its guide arrives. Only while
     * nothing plays. Nothing is saved to the scan database.
     */
    public static boolean lock(Mux mux) {
        return isAvailable() && !playing && MW.tuner_ter_lock_tp(0, mux.system, mux.tp, false) == 0;
    }

    public static void unlock(Mux mux) {
        if (isAvailable()) MW.tuner_unlock_tp(0, mux.system, false);
    }

    /** Asks for a play status event, in case the status did not change on tuning. */
    public static void requireStatus() {
        if (isAvailable()) MW.ts_player_require_play_status();
    }

    /** Releases the tuner and decoder. Returns true if something was playing. */
    public static boolean stop() {
        if (!isAvailable()) return false;
        MW.ts_player_stop_play();
        boolean was = playing;
        playing = false;
        return was;
    }
}
