package io.github.techytj.tjlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;

import java.util.List;

/**
 * Follows whichever app is playing (or paused) through Android's media sessions, while Home is
 * visible. {@link #start()} / {@link #stop()} attach and detach all listeners, so nothing runs
 * while TJLauncher is in the background.
 */
final class NowPlaying {
    interface Listener { void onNowPlaying(MediaController c); }

    private final Context ctx;
    private final Listener listener;
    private MediaSessionManager msm;
    private MediaController current;
    private final MediaSessionManager.OnActiveSessionsChangedListener sessions = this::pick;
    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { listener.onNowPlaying(current); }
        @Override public void onMetadataChanged(MediaMetadata m) { listener.onNowPlaying(current); }
        @Override public void onSessionDestroyed() { pick(null); }
    };

    NowPlaying(Context c, Listener l) {
        ctx = c.getApplicationContext();
        listener = l;
    }

    void start() {
        if (!NowPlayingService.enabled(ctx)) { listener.onNowPlaying(null); return; }
        try {
            msm = ctx.getSystemService(MediaSessionManager.class);
            msm.addOnActiveSessionsChangedListener(sessions, NowPlayingService.component(ctx), Bg.MAIN);
            pick(msm.getActiveSessions(NowPlayingService.component(ctx)));
        } catch (SecurityException e) {
            msm = null;
            listener.onNowPlaying(null);
        }
    }

    void stop() {
        if (msm != null) msm.removeOnActiveSessionsChangedListener(sessions);
        msm = null;
        setCurrent(null);
    }

    /** Prefers a playing session, then a paused one; ignores stopped or empty ones. */
    private void pick(List<MediaController> list) {
        if (list == null && msm != null) {
            try { list = msm.getActiveSessions(NowPlayingService.component(ctx)); } catch (SecurityException ignored) {}
        }
        MediaController best = null;
        if (list != null) {
            for (MediaController m : list) {
                int st = state(m);
                if (m.getMetadata() == null) continue;
                if (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) { best = m; break; }
                if (best == null && st == PlaybackState.STATE_PAUSED) best = m;
            }
        }
        setCurrent(best);
        listener.onNowPlaying(best);
    }

    private void setCurrent(MediaController m) {
        if (current != null) current.unregisterCallback(callback);
        current = m;
        if (current != null) current.registerCallback(callback, Bg.MAIN);
    }

    static int state(MediaController m) {
        PlaybackState s = m == null ? null : m.getPlaybackState();
        return s == null ? PlaybackState.STATE_NONE : s.getState();
    }

    static boolean playing(MediaController m) {
        int s = state(m);
        return s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING;
    }

    static String title(MediaController m) {
        MediaMetadata md = m.getMetadata();
        String t = md == null ? null : md.getString(MediaMetadata.METADATA_KEY_TITLE);
        if (t == null && md != null) t = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        return t == null ? "" : t;
    }

    static String artist(MediaController m) {
        MediaMetadata md = m.getMetadata();
        if (md == null) return "";
        String a = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (a == null) a = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        if (a == null) a = md.getString(MediaMetadata.METADATA_KEY_ALBUM);
        return a == null ? "" : a;
    }

    static Bitmap art(MediaController m) {
        MediaMetadata md = m.getMetadata();
        if (md == null) return null;
        Bitmap b = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        return b;
    }

    /** Whether the app says it can go back a track right now. */
    static boolean canPrevious(MediaController m) {
        PlaybackState s = m == null ? null : m.getPlaybackState();
        return s != null && (s.getActions() & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0;
    }

    static void toggle(MediaController m) {
        if (m == null) return;
        if (playing(m)) m.getTransportControls().pause(); else m.getTransportControls().play();
    }
}
