package com.superdtv.app;

import android.content.Context;
import android.util.Log;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import java.util.ArrayList;
import java.util.List;

/** The IPTV player of both flavours. Stream addresses are never logged. */
public final class Players {
    private static final String TAG = "SuperDtv";

    private Players() {
    }

    public static ExoPlayer create(Context context) {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent("SuperDtv")
                .setAllowCrossProtocolRedirects(true);
        // FFmpeg decodes what the platform cannot, such as MPEG-1 Layer II on some boxes.
        ExoPlayer player = new ExoPlayer.Builder(context,
                new DefaultRenderersFactory(context)
                        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                        .setEnableDecoderFallback(true))
                .setMediaSourceFactory(new DefaultMediaSourceFactory(
                        new DefaultDataSource.Factory(context, http)))
                .build();
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setPreferredAudioLanguage("pol")
                .build());
        player.addAnalyticsListener(new AnalyticsListener() {
            @Override
            public void onTracksChanged(EventTime time, Tracks tracks) {
                for (Tracks.Group group : tracks.getGroups()) {
                    if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
                    for (int i = 0; i < group.length; i++) {
                        Format format = group.getTrackFormat(i);
                        Log.i(TAG, "audio track " + format.sampleMimeType + " lang=" + format.language
                                + " supported=" + group.isTrackSupported(i)
                                + " selected=" + group.isTrackSelected(i));
                    }
                }
            }

            @Override
            public void onAudioDecoderInitialized(EventTime time, String decoder,
                    long initializedAtMs, long durationMs) {
                Log.i(TAG, "audio decoder " + decoder);
            }

            @Override
            public void onPlaybackStateChanged(EventTime time, int state) {
                if (state == Player.STATE_READY) Log.i(TAG, "playback ready");
            }
        });
        return player;
    }

    /** The languages of the audio tracks that can be played, in stream order. */
    public static List<String> audioLanguages(Player player) {
        List<String> languages = new ArrayList<>();
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < group.length; i++) {
                if (group.isTrackSupported(i)) languages.add(group.getTrackFormat(i).language);
            }
        }
        return languages;
    }

    /** Index into audioLanguages() of the chosen or else the playing track, or -1. */
    public static int audioIndex(Player player) {
        int index = 0;
        int playing = -1;
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            TrackSelectionOverride override =
                    player.getTrackSelectionParameters().overrides.get(group.getMediaTrackGroup());
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                if (override != null && override.trackIndices.contains(i)) return index;
                if (group.isTrackSelected(i)) playing = index;
                index++;
            }
        }
        return playing;
    }

    public static void selectAudio(Player player, int wanted) {
        int index = 0;
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                if (index++ != wanted) continue;
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                        .setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(), i))
                        .build());
                return;
            }
        }
    }

    /** Applies a remembered AudioTracks key once the tracks are known. */
    public static void restoreAudio(Player player, String key) {
        int wanted = AudioTracks.find(audioLanguages(player), key);
        if (wanted >= 0 && wanted != audioIndex(player)) selectAudio(player, wanted);
    }
}
