package io.github.vkardin.klokko;

import android.content.ComponentName;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;

import java.util.List;

/** Now playing info from any music app, through the notification listener permission. */
final class MediaHub {
    private final Hub hub;
    private MediaSessionManager msm;
    private MediaController controller;
    private boolean started;

    String title, artist, album, packageName;
    long duration;
    Bitmap art, artBlur;
    int c1 = 0xFF6E5AA8, c2 = 0xFF2E7D8C, c3 = 0xFFB3577A;   // album colors
    boolean playing;
    private long position, positionAt;
    private float speed = 1f;

    final Lyrics lyrics;
    final Spectrum spectrum;

    MediaHub(Hub hub) {
        this.hub = hub;
        lyrics = new Lyrics(hub);
        spectrum = new Spectrum(hub);
    }

    boolean allowed() {
        return NoctaListener.isEnabled(hub.ctx);
    }

    boolean has() { return controller != null && title != null; }

    long position() {
        if (!playing) return position;
        return position + (long) ((SystemClock.elapsedRealtime() - positionAt) * speed);
    }

    private final MediaSessionManager.OnActiveSessionsChangedListener sessions = list -> {
        if (list != null && !list.isEmpty()) pick(list);
    };

    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { readMeta(m); hub.changed(); }
        @Override public void onPlaybackStateChanged(PlaybackState s) { readState(s); hub.changed(); }
        @Override public void onSessionDestroyed() { setController(null); hub.changed(); }
        @Override public void onQueueChanged(List<android.media.session.MediaSession.QueueItem> q) {
            readQueue(controller != null ? controller.getPlaybackState() : null);
            hub.changed();
        }
    };

    void start() {
        if (started || !allowed()) return;
        try {
            msm = (MediaSessionManager) hub.ctx.getSystemService(android.content.Context.MEDIA_SESSION_SERVICE);
            ComponentName cn = new ComponentName(hub.ctx, NoctaListener.class);
            msm.addOnActiveSessionsChangedListener(sessions, cn, hub.main);
            List<MediaController> list = msm.getActiveSessions(cn);
            started = true;
            if (list != null && !list.isEmpty()) pick(list);
            else fromTokens(new java.util.ArrayList<>(tokens));
        } catch (SecurityException | NullPointerException e) {
            msm = null;
            started = true;
            fromTokens(new java.util.ArrayList<>(tokens));
        }
    }

    void stop() {
        if (!started) return;
        started = false;
        try {
            if (msm != null) msm.removeOnActiveSessionsChangedListener(sessions);
        } catch (RuntimeException ignored) {}
        setController(null);
        spectrum.stop();
    }

    private final java.util.List<android.media.session.MediaSession.Token> tokens = new java.util.ArrayList<>();

    /** Players found through their media notifications; works even when the session list is empty. */
    void fromTokens(java.util.List<android.media.session.MediaSession.Token> list) {
        tokens.clear();
        tokens.addAll(list);
        if (!hub.active()) return;
        boolean playingNow = controller != null && playing;
        if (playingNow && list.contains(controller.getSessionToken())) return;
        java.util.List<MediaController> cs = new java.util.ArrayList<>();
        for (android.media.session.MediaSession.Token t : list) {
            try { cs.add(new MediaController(hub.ctx, t)); } catch (RuntimeException ignored) {}
        }
        if (!cs.isEmpty() || controller == null) pick(cs);
    }

    /** Called when the listener permission is granted while a screen is showing. */
    void retry() {
        if (!started && hub.active()) start();
    }

    private void pick(List<MediaController> list) {
        MediaController best = null;
        if (list != null) {
            for (MediaController m : list) {
                PlaybackState s = m.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { best = m; break; }
            }
            if (best == null && !list.isEmpty()) best = list.get(0);
        }
        if (best != null && controller != null && best.getSessionToken().equals(controller.getSessionToken())) return;
        setController(best);
        hub.changed();
    }

    private void setController(MediaController m) {
        if (controller != null) {
            try { controller.unregisterCallback(callback); } catch (RuntimeException ignored) {}
        }
        controller = m;
        if (m == null) {
            title = artist = album = packageName = null;
            queue.clear();
            upNext.clear();
            hasQueue = false;
            art = artBlur = null;
            playing = false;
            duration = 0;
            lyrics.clear();
            return;
        }
        packageName = m.getPackageName();
        m.registerCallback(callback, hub.main);
        readMeta(m.getMetadata());
        readState(m.getPlaybackState());
    }

    private void readMeta(MediaMetadata md) {
        if (md == null) return;
        String t = md.getString(MediaMetadata.METADATA_KEY_TITLE);
        String a = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (a == null) a = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        if (t == null) t = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String al = md.getString(MediaMetadata.METADATA_KEY_ALBUM);
        long d = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
        boolean trackChanged = t != null && (!t.equals(title) || (a != null && !a.equals(artist)));
        title = t;
        artist = a;
        album = al;
        duration = d;
        Bitmap b = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if (b != art) {
            art = b;
            prepareArt(b);
        }
        if (trackChanged && Prefs.bool(hub.ctx, Prefs.LYRICS, true)) {
            lyrics.load(title, artist, album, duration);
        }
    }

    /** Titles of the next tracks, when the player shares its queue. */
    final java.util.List<String> upNext = new java.util.ArrayList<>();

    /** One track of the player's queue. */
    static final class QItem {
        long id;
        String title, sub;
        Bitmap icon;
    }

    /** The rest of the queue after the playing track, as far as the player shares it. */
    final java.util.List<QItem> queue = new java.util.ArrayList<>();
    /** The player shares a queue at all, even if nothing comes after this track. */
    boolean hasQueue;

    private void readQueue(PlaybackState s) {
        upNext.clear();
        queue.clear();
        hasQueue = false;
        if (controller == null) return;
        try {
            java.util.List<android.media.session.MediaSession.QueueItem> q = controller.getQueue();
            if (q == null) return;
            hasQueue = true;
            long active = s != null ? s.getActiveQueueItemId() : -1;
            boolean after = active == -1;
            for (android.media.session.MediaSession.QueueItem it : q) {
                if (after) {
                    CharSequence t = it.getDescription().getTitle();
                    CharSequence a = it.getDescription().getSubtitle();
                    if (t != null) {
                        if (upNext.size() < 3) upNext.add(t + (a != null ? " · " + a : ""));
                        QItem qi = new QItem();
                        qi.id = it.getQueueId();
                        qi.title = t.toString();
                        qi.sub = a == null ? "" : a.toString();
                        qi.icon = it.getDescription().getIconBitmap();
                        queue.add(qi);
                    }
                    if (queue.size() >= 30) break;
                }
                if (it.getQueueId() == active) after = true;
            }
        } catch (RuntimeException ignored) {}
    }

    void skipTo(long queueId) {
        if (controller != null) try { controller.getTransportControls().skipToQueueItem(queueId); } catch (RuntimeException ignored) {}
    }

    private long pausedAt;

    /** Something is playing, or was paused less than five minutes ago. */
    boolean active() {
        if (!has()) return false;
        if (playing) return true;
        return pausedAt != 0 && SystemClock.elapsedRealtime() - pausedAt < 5 * 60_000L;
    }

    private void readState(PlaybackState s) {
        boolean was = playing;
        readActions(s);
        readQueue(s);
        if (s == null) { playing = false; return; }
        playing = s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING;
        position = Math.max(0, s.getPosition());
        positionAt = s.getLastPositionUpdateTime() > 0 ? s.getLastPositionUpdateTime() : SystemClock.elapsedRealtime();
        speed = s.getPlaybackSpeed() == 0 ? 1f : s.getPlaybackSpeed();
        if (was && !playing) pausedAt = SystemClock.elapsedRealtime();
        if (playing) pausedAt = 0;
    }

    /** The player's own buttons (like, shuffle, repeat...) with their icons. */
    static final class Action {
        PlaybackState.CustomAction action;
        android.graphics.drawable.Drawable icon;
    }

    final java.util.List<Action> actions = new java.util.ArrayList<>();
    private final java.util.Map<String, android.graphics.drawable.Drawable> iconCache = new java.util.HashMap<>();
    long stateActions;

    private void readActions(PlaybackState s) {
        actions.clear();
        stateActions = s != null ? s.getActions() : 0;
        if (s == null || controller == null) return;
        String pkg = controller.getPackageName();
        for (PlaybackState.CustomAction ca : s.getCustomActions()) {
            Action a = new Action();
            a.action = ca;
            String key = pkg + ":" + ca.getIcon();
            android.graphics.drawable.Drawable d = iconCache.get(key);
            if (d == null && ca.getIcon() != 0) {
                try {
                    android.content.res.Resources res = hub.ctx.getPackageManager().getResourcesForApplication(pkg);
                    d = res.getDrawable(ca.getIcon(), null);
                    if (d != null) iconCache.put(key, d);
                } catch (Exception ignored) {
                }
            }
            a.icon = d == null ? null : d.getConstantState() != null ? d.getConstantState().newDrawable().mutate() : d;
            actions.add(a);
            if (actions.size() >= 4) break;
        }
    }

    void custom(Action a) {
        if (controller == null || a == null) return;
        try { controller.getTransportControls().sendCustomAction(a.action, a.action.getExtras()); } catch (RuntimeException ignored) {}
    }

    void seekBy(long ms) {
        if (controller == null) return;
        long to = Math.max(0, position() + ms);
        if (duration > 0) to = Math.min(duration - 500, to);
        seekTo(to);
    }

    void seekTo(long ms) {
        if (controller == null) return;
        try { controller.getTransportControls().seekTo(Math.max(0, ms)); } catch (RuntimeException ignored) {}
        position = Math.max(0, ms);
        positionAt = SystemClock.elapsedRealtime();
    }

    boolean canSeek() { return (stateActions & PlaybackState.ACTION_SEEK_TO) != 0 && duration > 0; }

    void playPause() {
        if (controller == null) return;
        try {
            if (playing) controller.getTransportControls().pause();
            else controller.getTransportControls().play();
        } catch (RuntimeException ignored) {}
    }

    void next() {
        if (controller != null) try { controller.getTransportControls().skipToNext(); } catch (RuntimeException ignored) {}
    }

    void prev() {
        if (controller != null) try { controller.getTransportControls().skipToPrevious(); } catch (RuntimeException ignored) {}
    }

    /** Cheap blur (scale down, then up with filtering) and three dominant colors. */
    private void prepareArt(final Bitmap b) {
        if (b == null || b.isRecycled()) {
            artBlur = null;
            return;
        }
        Bitmap small;
        try {
            Bitmap src = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
            small = Bitmap.createScaledBitmap(src, 24, 24, true);
        } catch (RuntimeException e) {
            return;
        }
        artBlur = Bitmap.createScaledBitmap(small, 6, 6, true);
        int[] px = new int[24 * 24];
        small.getPixels(px, 0, 24, 0, 0, 24, 24);
        // 12 hue buckets, weighted by saturation and brightness
        float[] score = new float[12];
        float[][] sum = new float[12][3];
        float[] hsv = new float[3];
        for (int c : px) {
            Color.colorToHSV(c, hsv);
            if (hsv[2] < 0.18f) continue;
            int bucket = Math.min(11, (int) (hsv[0] / 30f));
            float w = hsv[1] * hsv[1] * hsv[2] + 0.02f;
            score[bucket] += w;
            sum[bucket][0] += Color.red(c) * w;
            sum[bucket][1] += Color.green(c) * w;
            sum[bucket][2] += Color.blue(c) * w;
        }
        int[] out = new int[3];
        boolean[] used = new boolean[12];
        for (int k = 0; k < 3; k++) {
            int bi = -1;
            for (int i = 0; i < 12; i++) {
                if (used[i]) continue;
                // keep picks at least two buckets apart for variety
                boolean near = false;
                for (int j = 0; j < 12; j++) {
                    if (used[j] && Math.min(Math.abs(i - j), 12 - Math.abs(i - j)) < 2) near = true;
                }
                if (near && k > 0) continue;
                if (bi < 0 || score[i] > score[bi]) bi = i;
            }
            if (bi < 0 || score[bi] <= 0.05f) {
                out[k] = k == 0 ? 0xFF8C7BD6 : out[0];
                if (k > 0) {
                    Color.colorToHSV(out[0], hsv);
                    hsv[0] = (hsv[0] + 40 * k) % 360;
                    out[k] = Color.HSVToColor(hsv);
                }
                continue;
            }
            used[bi] = true;
            int c = Color.rgb((int) (sum[bi][0] / score[bi]), (int) (sum[bi][1] / score[bi]), (int) (sum[bi][2] / score[bi]));
            Color.colorToHSV(c, hsv);
            hsv[1] = Math.min(1f, Math.max(0.35f, hsv[1] * 1.15f));
            hsv[2] = Math.max(0.62f, hsv[2]);
            out[k] = Color.HSVToColor(hsv);
        }
        c1 = out[0];
        c2 = out[1];
        c3 = out[2];
    }
}
