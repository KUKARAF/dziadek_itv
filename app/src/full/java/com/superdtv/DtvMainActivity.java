package com.superdtv;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import com.superdtv.app.AudioTracks;
import com.superdtv.app.Channel;
import com.superdtv.app.ChannelList;
import com.superdtv.app.ChannelMenu;
import com.superdtv.app.ChannelMenuView;
import com.superdtv.app.ChannelSource;
import com.superdtv.app.CrashGuard;
import com.superdtv.app.Dvb;
import com.superdtv.app.DvbMatcher;
import com.superdtv.app.GuideCache;
import com.superdtv.app.GuideStore;
import com.superdtv.app.GuideSweep;
import com.superdtv.app.GuideView;
import com.superdtv.app.InfoBarView;
import com.superdtv.app.Xtream;
import com.superdtv.app.IptvStatus;
import com.superdtv.app.KeyMap;
import com.superdtv.app.MwEvents;
import com.superdtv.app.NumberEntry;
import com.superdtv.app.Players;
import com.superdtv.app.SystemProps;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The whole UI: live picture, a channel label and number entry. */
public class DtvMainActivity extends Activity implements MwEvents.Listener {
    private static final long NUMBER_TIMEOUT_MS = 2500;
    private static final long LABEL_MS = 5000;
    private static final long ZAP_DELAY_MS = 400;
    /** The native stop is asynchronous: give it time to free the decoder. */
    private static final long DVB_TO_IPTV_MS = 700;
    private static final long IPTV_TO_DVB_MS = 400;
    private static final long REQUIRE_STATUS_MS = 4000;
    private static final long RETRY_MS = 5000;
    private static final long STALL_MS = 25000;
    private static final long STABLE_MS = 30000;
    private static final long HARVEST_MS = 15000;
    private static final String LAST_CHANNEL = "last_channel";
    private static final String AUDIO = "audio_";

    private static DtvMainActivity instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final NumberEntry entry = new NumberEntry();
    private final KeyMap keys = new KeyMap();
    private ChannelList channels = new ChannelList();
    private Channel current;
    private int previousNumber = -1;
    private boolean started;
    private ExoPlayer player;
    /** The playing DVB service's audio languages; the index is -1 when nothing is tuned. */
    private List<String> dvbAudio = Collections.emptyList();
    private int dvbAudioIndex = -1;
    private boolean restoreDvbAudio;

    private SurfaceView dvbSurface;
    private PlayerView iptvView;
    private TextView label;
    private TextView message;
    private ChannelMenuView menu;
    private InfoBarView infoBar;
    private GuideView guideView;
    private GuideCache guide;
    /** Apart from handler, which is cleared on stop: a lost answer would never be asked again. */
    private final Handler guideResults = new Handler(Looper.getMainLooper());
    private GuideSweep sweep;
    private final ExecutorService iptvGuideThreads = Executors.newFixedThreadPool(2);
    private final ExecutorService dvbGuideThread = Executors.newSingleThreadExecutor();
    private IptvStatus status;

    /** While an antenna channel plays, keeps what arrives for every channel on its multiplex. */
    private final Runnable harvest = new Runnable() {
        @Override
        public void run() {
            for (Channel c : channels.all()) {
                if (c.type == Channel.Type.DVB) guide.get(c, true);
            }
            handler.postDelayed(this, HARVEST_MS);
        }
    };
    private final Runnable startCurrent = this::startCurrent;
    private final Runnable requireStatus = Dvb::requireStatus;
    private final Runnable startDvb = this::startDvb;
    private final Runnable startIptv = this::startIptv;
    private final Runnable commitNumber = this::commitNumber;
    private final Runnable hideLabel = () -> label.setVisibility(View.GONE);
    private final Runnable markStable = () -> CrashGuard.markStable(this);
    private final Runnable stalled = () -> {
        Log.w(Dvb.TAG, "IPTV stalled, reconnecting");
        startIptv();
    };

    private final BroadcastReceiver volumeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            Dvb.updateVolume(context);
        }
    };

    /** The running activity while it is visible, else null. */
    static DtvMainActivity visible() {
        return instance != null && instance.started ? instance : null;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        instance = this;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.main);
        dvbSurface = findViewById(R.id.dvb_surface);
        iptvView = findViewById(R.id.iptv_view);
        label = findViewById(R.id.label);
        message = findViewById(R.id.message);
        menu = findViewById(R.id.menu);
        menu.setCovered(message);
        infoBar = findViewById(R.id.info_bar);
        guideView = findViewById(R.id.guide);
        guideView.setCovered(message);
        guide = new GuideCache(new Xtream(), (channel, whole) -> Dvb.programmes(channel.match, whole),
                iptvGuideThreads, dvbGuideThread, guideResults::post, System::currentTimeMillis);
        guide.setStore(new GuideStore(new File(getFilesDir(), "dvb_guide.json"), dvbGuideThread));
        sweep = new GuideSweep(handler, guide);
        guide.setListener(() -> {
            infoBar.update();
            guideView.update();
        });
        status = new IptvStatus(message);

        // The vendor video layer sits behind this window; a transparent surface reveals it.
        dvbSurface.getHolder().setFormat(PixelFormat.RGBA_8888);
        dvbSurface.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
                dvbSurface.post(DtvMainActivity.this::placeVideo);
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
            }
        });

        loadKeyConfig();
        SystemProps.set("sys.dtv.auto.start.disable", "1");
        startService(new Intent(this, DtvService.class));
        Dvb.init(this);
        loadChannels();
    }

    private void loadKeyConfig() {
        File file = new File("/system/etc/remote_key_config.xml");
        if (!file.canRead()) return;
        try (InputStream in = new FileInputStream(file)) {
            keys.addVendorConfig(readAll(in));
        } catch (IOException e) {
            Log.w(Dvb.TAG, "cannot read " + file, e);
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        return out.toString("UTF-8");
    }

    private void loadChannels() {
        channels = ChannelSource.load(new File(getFilesDir(), ChannelSource.FILE_NAME),
                () -> getAssets().open(ChannelSource.FILE_NAME), null);
        if (channels.isEmpty() && !channels.hasHidden()) {
            // Better every scanned station than a black screen.
            int number = 1;
            for (DvbMatcher.Service s : Dvb.services()) {
                channels.add(new Channel(number++, s.name, Channel.Type.DVB, s.name, null));
            }
        } else {
            // Scanned TV services that the file does not name still get a number.
            channels.addScanned(Dvb.services());
        }
        for (String problem : channels.problems) Log.w(Dvb.TAG, "channels.json: " + problem);
        entry.setMaxDigits(channels.maxDigits());
        current = channels.getOrFirst(getPreferences(MODE_PRIVATE).getInt(LAST_CHANNEL, -1));
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        IntentFilter filter = new IntentFilter("android.media.VOLUME_CHANGED_ACTION");
        filter.addAction("android.media.STREAM_MUTE_CHANGED_ACTION");
        registerReceiver(volumeReceiver, filter);
        MwEvents.listen(this);
        if (Dvb.isAvailable()) handler.postDelayed(markStable, STABLE_MS);
        if (current == null) {
            showMessage(getString(R.string.no_channels));
        } else {
            tune(current, 0);
        }
    }

    @Override
    protected void onStop() {
        started = false;
        menu.close();
        guideView.close();
        infoBar.hide();
        unregisterReceiver(volumeReceiver);
        MwEvents.listen(null);
        stopPlayback();
        entry.clear();
        // A normal stop is not a crash.
        if (Dvb.isAvailable()) CrashGuard.markStable(this);
        handler.removeCallbacksAndMessages(null);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (instance == this) instance = null;
        guideResults.removeCallbacksAndMessages(null);
        iptvGuideThreads.shutdownNow();
        dvbGuideThread.shutdownNow();
        super.onDestroy();
    }

    // Playback

    private void tune(Channel channel, long delayMs) {
        if (current != null && channel.number != current.number) previousNumber = current.number;
        current = channel;
        getPreferences(MODE_PRIVATE).edit().putInt(LAST_CHANNEL, channel.number).apply();
        cancelPlayerTasks();
        forgetDvbAudio();
        showMessage(null);
        if (channel.type == Channel.Type.IPTV) status.connecting();
        Log.i(Dvb.TAG, "channel " + channel.number + " " + channel.name);
        showInfo(channel);
        handler.postDelayed(startCurrent, delayMs);
    }

    private void cancelPlayerTasks() {
        handler.removeCallbacks(startCurrent);
        handler.removeCallbacks(harvest);
        sweep.stop();
        handler.removeCallbacks(startDvb);
        handler.removeCallbacks(requireStatus);
        handler.removeCallbacks(startIptv);
        handler.removeCallbacks(stalled);
    }

    /** Also used after standby and by com.dtv.player. */
    void resumePlayback() {
        if (current != null) tune(current, 0);
    }

    void stopPlayback() {
        cancelPlayerTasks();
        releasePlayer();
        showMessage(null);
        forgetDvbAudio();
        Dvb.stop();
    }

    private void startCurrent() {
        if (!started || current == null) return;
        if (current.type == Channel.Type.IPTV) {
            boolean releasedTuner = Dvb.stop();
            releasePlayer();
            dvbSurface.setVisibility(View.GONE);
            iptvView.setVisibility(View.VISIBLE);
            DtvService.publishStatus(this, 1);
            handler.postDelayed(startIptv, releasedTuner ? DVB_TO_IPTV_MS : 0);
            if (Dvb.isAvailable()) sweep.start(channels.all());
        } else {
            boolean releasedPlayer = player != null;
            releasePlayer();
            iptvView.setVisibility(View.GONE);
            dvbSurface.setVisibility(View.VISIBLE);
            handler.postDelayed(startDvb, releasedPlayer ? IPTV_TO_DVB_MS : 0);
            handler.postDelayed(harvest, HARVEST_MS);
        }
    }

    private void startDvb() {
        if (!started || current == null || current.type != Channel.Type.DVB) return;
        if (!Dvb.isAvailable()) {
            showMessage(getString(R.string.dvb_unavailable));
            return;
        }
        DvbMatcher.Service service = DvbMatcher.find(Dvb.services(), current.match);
        if (service == null) {
            Dvb.stop();
            Log.w(Dvb.TAG, "no scanned service named \"" + current.match + "\"");
            showMessage(getString(R.string.not_found));
            return;
        }
        placeVideo();
        int result = Dvb.play(this, service);
        if (result != 0) {
            Log.w(Dvb.TAG, "tune failed: " + result);
            showMessage(getString(result == 45 ? R.string.locked : R.string.no_signal));
        } else {
            Dvb.Audio audio = Dvb.audio(service);
            dvbAudio = audio.languages;
            dvbAudioIndex = audio.index;
            restoreDvbAudio = true;
            Log.i(Dvb.TAG, "DVB audio tracks " + dvbAudio + " selected=" + dvbAudioIndex);
            updateAudioLine();
            handler.postDelayed(requireStatus, REQUIRE_STATUS_MS);
        }
    }

    private void placeVideo() {
        if (!started || dvbSurface.getWidth() == 0) return;
        int[] location = new int[2];
        dvbSurface.getLocationOnScreen(location);
        Dvb.setWindow(this, location[0], location[1], dvbSurface.getWidth(), dvbSurface.getHeight());
    }

    private void startIptv() {
        if (!started || current == null || current.type != Channel.Type.IPTV) return;
        releasePlayer();
        status.connecting();
        try {
            player = Players.create(this);
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(), true);
            player.addListener(new Player.Listener() {
                @Override
                public void onTracksChanged(Tracks tracks) {
                    Players.restoreAudio(player, savedAudio());
                    updateAudioLine();
                }

                @Override
                public void onPlaybackStateChanged(int state) {
                    handler.removeCallbacks(stalled);
                    if (state == Player.STATE_READY) {
                        showMessage(null);
                    } else if (state == Player.STATE_BUFFERING) {
                        status.connecting();
                        handler.postDelayed(stalled, STALL_MS);
                    } else if (state == Player.STATE_ENDED) {
                        retryIptv(null);
                    }
                }

                @Override
                public void onPlayerError(PlaybackException error) {
                    // No stack trace: HTTP errors may carry the stream address.
                    Log.w(Dvb.TAG, "IPTV error " + error.getErrorCodeName());
                    retryIptv(error);
                }
            });
            iptvView.setPlayer(player);
            player.setMediaItem(MediaItem.fromUri(Uri.parse(current.url)));
            player.setPlayWhenReady(true);
            player.prepare();
        } catch (RuntimeException e) {
            Log.e(Dvb.TAG, "cannot start IPTV: " + e.getClass().getSimpleName());
            retryIptv(e);
        }
    }

    /** error is null when the stream just ended. */
    private void retryIptv(Throwable error) {
        status.failed(error, RETRY_MS);
        handler.removeCallbacks(stalled);
        handler.removeCallbacks(startIptv);
        handler.postDelayed(startIptv, RETRY_MS);
    }

    private void releasePlayer() {
        handler.removeCallbacks(stalled);
        if (player == null) return;
        ExoPlayer old = player;
        player = null;
        try {
            iptvView.setPlayer(null);
            old.release();
        } catch (RuntimeException e) {
            Log.w(Dvb.TAG, "player release failed", e);
        }
    }

    @Override
    public void onPlayStatus(int status) {
        if (current == null || current.type != Channel.Type.DVB) return;
        DtvService.publishStatus(this, DtvService.settingsStatus(status));
        if (status == 0) {
            showMessage(null);
            restoreDvbAudio();
        } else if (status == 2) {
            showMessage(getString(R.string.no_signal));
        } else if (status == 5) {
            showMessage(getString(R.string.scrambled));
        }
    }

    @Override
    public void onGuideUpdate() {
        guide.expireDvb();
        infoBar.update();
        guideView.update();
    }

    // Sound

    private String savedAudio() {
        return current == null ? null
                : getPreferences(MODE_PRIVATE).getString(AUDIO + current.number, null);
    }

    private void saveAudio(List<String> languages, int index) {
        getPreferences(MODE_PRIVATE).edit()
                .putString(AUDIO + current.number, AudioTracks.key(languages, index)).apply();
    }

    private void updateAudioLine() {
        if (!menu.isOpen()) return;
        if (player != null) {
            menu.showAudio(Players.audioLanguages(player), Players.audioIndex(player));
        } else if (dvbAudioIndex >= 0) {
            menu.showAudio(dvbAudio, dvbAudioIndex);
        } else {
            menu.showAudio(Collections.emptyList(), -1);
        }
    }

    private void switchAudio(int step) {
        List<String> languages = player != null ? Players.audioLanguages(player) : dvbAudio;
        int now = player != null ? Players.audioIndex(player) : dvbAudioIndex;
        if (now < 0 || languages.size() < 2) return;
        int index = Math.floorMod(now + step, languages.size());
        if (player != null) {
            Players.selectAudio(player, index);
        } else if (!selectDvbAudio(index)) {
            return;
        }
        saveAudio(languages, index);
        Log.i(Dvb.TAG, "audio switched to " + (index + 1) + "/" + languages.size());
        updateAudioLine();
    }

    private boolean selectDvbAudio(int index) {
        int result = Dvb.switchAudio(index);
        if (result != 0) {
            Log.w(Dvb.TAG, "audio switch failed: " + result);
            return false;
        }
        dvbAudioIndex = index;
        return true;
    }

    /** The first time a tuned service plays, puts the remembered sound back. */
    private void restoreDvbAudio() {
        if (!restoreDvbAudio) return;
        restoreDvbAudio = false;
        int wanted = AudioTracks.find(dvbAudio, savedAudio());
        if (wanted >= 0 && wanted != dvbAudioIndex) selectDvbAudio(wanted);
        updateAudioLine();
    }

    private void forgetDvbAudio() {
        dvbAudio = Collections.emptyList();
        dvbAudioIndex = -1;
        restoreDvbAudio = false;
    }

    // Screen text

    private void showLabel(String text) {
        infoBar.hide();
        label.setText(text);
        label.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideLabel);
        handler.postDelayed(hideLabel, LABEL_MS);
    }

    private void showInfo(Channel channel) {
        handler.removeCallbacks(hideLabel);
        label.setVisibility(View.GONE);
        infoBar.show(guide, channel);
    }

    private void showMessage(String text) {
        status.clear();
        message.setText(text);
        message.setVisibility(text == null ? View.GONE : View.VISIBLE);
    }

    // Remote control

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        int action = keys.action(keyCode);
        boolean repeat = event.getRepeatCount() > 0;
        if (action == KeyMap.NONE) {
            if (!repeat) Log.i(Dvb.TAG, "unhandled key " + keyCode);
            return super.onKeyDown(keyCode, event);
        }
        if (guideView.isOpen()) {
            ChannelMenu.Result result = guideView.key(keyCode, action, repeat);
            if (result == ChannelMenu.Result.STAY) return true;
            Channel chosen = result == ChannelMenu.Result.TUNE ? guideView.selected() : null;
            guideView.close();
            if (chosen != null) select(chosen);
            if (result != ChannelMenu.Result.PASS) return true;
        }
        if (menu.isOpen()) {
            ChannelMenu.Result result = menu.key(keyCode, action, repeat);
            if (result == ChannelMenu.Result.IGNORE) return super.onKeyDown(keyCode, event);
            if (result == ChannelMenu.Result.STAY) return true;
            if (result == ChannelMenu.Result.AUDIO_PREVIOUS || result == ChannelMenu.Result.AUDIO_NEXT) {
                switchAudio(result == ChannelMenu.Result.AUDIO_NEXT ? 1 : -1);
                return true;
            }
            Channel chosen = result == ChannelMenu.Result.TUNE ? menu.selected() : null;
            menu.close();
            if (chosen != null) select(chosen);
            if (result != ChannelMenu.Result.PASS) return true;
        }
        if (action >= 0 && action <= 9) {
            if (!repeat) typeDigit(action);
        } else if (action == KeyMap.CHANNEL_UP || action == KeyMap.CHANNEL_DOWN) {
            cancelNumber();
            if (current != null) {
                tune(channels.step(current.number, action == KeyMap.CHANNEL_UP ? 1 : -1), ZAP_DELAY_MS);
            }
        } else if (action == KeyMap.OK) {
            if (!entry.isEmpty()) {
                if (!repeat) commitNumber();
            } else if (current != null && !repeat) {
                label.setVisibility(View.GONE);
                infoBar.hide();
                menu.open(channels, current.number);
                updateAudioLine();
            }
        } else if (action == KeyMap.INFO) {
            if (!entry.isEmpty()) {
                commitNumber();
            } else if (current != null) {
                showInfo(current);
            }
        } else if (action == KeyMap.GUIDE) {
            if (current != null && !repeat) {
                cancelNumber();
                label.setVisibility(View.GONE);
                infoBar.hide();
                guideView.open(guide, channels, current.number);
            }
        } else if (action == KeyMap.RECALL) {
            Channel previous = channels.get(previousNumber);
            cancelNumber();
            if (previous != null && !repeat) tune(previous, 0);
        } else if (action == KeyMap.VOLUME_UP || action == KeyMap.VOLUME_DOWN) {
            ((AudioManager) getSystemService(AUDIO_SERVICE)).adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    action == KeyMap.VOLUME_UP ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI);
        } else if (action == KeyMap.BACK) {
            // Never leave television by accident; Home still works.
            cancelNumber();
            label.setVisibility(View.GONE);
            infoBar.hide();
        }
        return true;
    }

    private void typeDigit(int digit) {
        handler.removeCallbacks(commitNumber);
        boolean full = entry.add(digit);
        showLabel(entry.text());
        if (full) {
            commitNumber();
        } else {
            handler.postDelayed(commitNumber, NUMBER_TIMEOUT_MS);
        }
    }

    private void cancelNumber() {
        handler.removeCallbacks(commitNumber);
        entry.clear();
    }

    private void commitNumber() {
        handler.removeCallbacks(commitNumber);
        int number = entry.take();
        if (number < 0) return;
        Channel channel = channels.get(number);
        if (channel == null) {
            showLabel(getString(R.string.no_such_channel, number));
        } else {
            select(channel);
        }
    }

    /** A channel chosen by number or from the menu. */
    private void select(Channel channel) {
        if (current != null && channel.number == current.number) {
            showInfo(channel);
        } else {
            tune(channel, 0);
        }
    }
}
