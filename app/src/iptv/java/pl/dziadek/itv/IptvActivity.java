package pl.dziadek.itv;

import android.app.Activity;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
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
import com.superdtv.R;
import com.superdtv.app.AudioTracks;
import com.superdtv.app.Channel;
import com.superdtv.app.ChannelList;
import com.superdtv.app.ChannelMenu;
import com.superdtv.app.ChannelMenuView;
import com.superdtv.app.ChannelSource;
import com.superdtv.app.GuideCache;
import com.superdtv.app.GuideView;
import com.superdtv.app.InfoBarView;
import com.superdtv.app.Xtream;
import com.superdtv.app.IptvStatus;
import com.superdtv.app.KeyMap;
import com.superdtv.app.NumberEntry;
import com.superdtv.app.Players;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The IPTV channels of channels.json: picture, a channel label and number entry. Plays only
 * while visible. Stream addresses are never logged.
 */
public class IptvActivity extends Activity {
    private static final String TAG = "DziadekTV";
    private static final long NUMBER_TIMEOUT_MS = 2500;
    private static final long LABEL_MS = 5000;
    private static final long ZAP_DELAY_MS = 400;
    private static final long RETRY_MS = 5000;
    private static final long STALL_MS = 25000;
    private static final String LAST_CHANNEL = "last_channel";
    private static final String AUDIO = "audio_";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final NumberEntry entry = new NumberEntry();
    private final KeyMap keys = new KeyMap();
    private ChannelList channels = new ChannelList();
    private Channel current;
    private int previousNumber = -1;
    private boolean started;
    private ExoPlayer player;

    private PlayerView iptvView;
    private TextView label;
    private TextView message;
    private ChannelMenuView menu;
    private InfoBarView infoBar;
    private GuideView guideView;
    private GuideCache guide;
    /** Apart from handler, which is cleared on stop: a lost answer would never be asked again. */
    private final Handler guideResults = new Handler(Looper.getMainLooper());
    private final ExecutorService iptvGuideThreads = Executors.newFixedThreadPool(2);
    private IptvStatus status;

    private final Runnable startPlayer = this::startPlayer;
    private final Runnable commitNumber = this::commitNumber;
    private final Runnable hideLabel = () -> label.setVisibility(View.GONE);
    private final Runnable stalled = () -> {
        Log.w(TAG, "stalled, reconnecting");
        startPlayer();
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.main);
        iptvView = findViewById(R.id.iptv_view);
        label = findViewById(R.id.label);
        message = findViewById(R.id.message);
        menu = findViewById(R.id.menu);
        menu.setCovered(message);
        infoBar = findViewById(R.id.info_bar);
        guideView = findViewById(R.id.guide);
        guideView.setCovered(message);
        guide = new GuideCache(new Xtream(), null, iptvGuideThreads, null, guideResults::post,
                System::currentTimeMillis);
        guide.setListener(() -> {
            infoBar.update();
            guideView.update();
        });
        status = new IptvStatus(message);
        loadKeyConfig();
        loadChannels();
    }

    /** The remote's own key codes, if the firmware describes them. Read only. */
    private void loadKeyConfig() {
        File file = new File("/system/etc/remote_key_config.xml");
        if (!file.canRead()) return;
        try (InputStream in = new FileInputStream(file)) {
            keys.addVendorConfig(readAll(in));
        } catch (IOException e) {
            Log.w(TAG, "cannot read remote key config", e);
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
                () -> getAssets().open(ChannelSource.FILE_NAME), Channel.Type.IPTV);
        for (String problem : channels.problems) Log.w(TAG, "channels.json: " + problem);
        entry.setMaxDigits(channels.maxDigits());
        current = channels.getOrFirst(getPreferences(MODE_PRIVATE).getInt(LAST_CHANNEL, -1));
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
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
        releasePlayer();
        status.clear();
        entry.clear();
        handler.removeCallbacksAndMessages(null);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        guideResults.removeCallbacksAndMessages(null);
        iptvGuideThreads.shutdownNow();
        super.onDestroy();
    }

    // Playback

    private void tune(Channel channel, long delayMs) {
        if (current != null && channel.number != current.number) previousNumber = current.number;
        current = channel;
        getPreferences(MODE_PRIVATE).edit().putInt(LAST_CHANNEL, channel.number).apply();
        handler.removeCallbacks(startPlayer);
        releasePlayer();
        showMessage(null);
        status.connecting();
        showInfo(channel);
        handler.postDelayed(startPlayer, delayMs);
    }

    private void startPlayer() {
        if (!started || current == null) return;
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
                        retry(null);
                    }
                }

                @Override
                public void onPlayerError(PlaybackException error) {
                    // No stack trace: HTTP errors may carry the stream address.
                    Log.w(TAG, "playback error " + error.getErrorCodeName());
                    retry(error);
                }
            });
            iptvView.setPlayer(player);
            player.setMediaItem(MediaItem.fromUri(Uri.parse(current.url)));
            player.setPlayWhenReady(true);
            player.prepare();
        } catch (RuntimeException e) {
            Log.e(TAG, "cannot start playback: " + e.getClass().getSimpleName());
            retry(e);
        }
    }

    /** error is null when the stream just ended. */
    private void retry(Throwable error) {
        status.failed(error, RETRY_MS);
        handler.removeCallbacks(stalled);
        handler.removeCallbacks(startPlayer);
        handler.postDelayed(startPlayer, RETRY_MS);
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
            Log.w(TAG, "player release failed: " + e.getClass().getSimpleName());
        }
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
        if (player == null) {
            menu.showAudio(Collections.emptyList(), -1);
        } else {
            menu.showAudio(Players.audioLanguages(player), Players.audioIndex(player));
        }
    }

    private void switchAudio(int step) {
        if (player == null) return;
        List<String> languages = Players.audioLanguages(player);
        if (languages.size() < 2) return;
        int index = Math.floorMod(Players.audioIndex(player) + step, languages.size());
        saveAudio(languages, index);
        Players.selectAudio(player, index);
        Log.i("SuperDtv", "audio switched to " + (index + 1) + "/" + languages.size());
        updateAudioLine();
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
            if (!repeat) Log.i("SuperDtv", "unhandled key " + keyCode);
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
            if (infoBar.isShown()) {
                infoBar.hide();
            } else {
                finish();
            }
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
