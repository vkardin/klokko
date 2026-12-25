package io.github.vkardin.klokko;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The whole standby screen in a single view. Pages slide horizontally, styles slide vertically
 * (on the widgets page each half has its own stack). Redraws are scheduled only as often as the
 * visible face needs: once a minute for most digital clocks, once a second with a seconds hand.
 */
public class StandbyRoot extends View {

    interface Host {
        void onNight(boolean night, float dim);
        void openSettings();
        void exit();
        /** Shows a reply box for a notification; false if this host cannot. */
        boolean reply(Hub.NotifItem it);
        void onSunrise(float level);
        /** A call or an alarm is ringing: wake from the dark pocket/timeout state and brighten. */
        void onUrgent(boolean on);
    }

    static final String PAGE_CLOCK = "clock", PAGE_WIDGETS = "widgets", PAGE_MUSIC = "music", PAGE_PHOTOS = "photos", PAGE_DELIVERY = "delivery", PAGE_UA = "ua", PAGE_TIMER = "timer", PAGE_WEATHER = "weather";

    final Env env;
    private Host host;
    private final boolean preview;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, Face> clockFaces = new LinkedHashMap<>();
    private final Map<String, Face> widgetFaces = new LinkedHashMap<>();
    private final Map<String, Face> musicFaces = new LinkedHashMap<>();
    private final List<Face> photos = Photos.faces();
    private int photoIdx;
    private final List<Face> delivery = Delivery.faces();
    private int deliveryIdx;
    private final List<Face> uaFaces = Ua.faces();
    private int uaIdx;
    private final List<Face> timers = Timer.faces();
    private int timerIdx;
    private final List<Face> weatherFaces = WeatherFaces.faces();
    private int weatherIdx;
    private long seenAlert, seenNear, lastUaTick;
    private String seenUrgent;
    private float sunrise;
    private long seenDelivery;
    private boolean sleeping, forceNight;
    private int lastCycle = -1;
    private final RectF scaled = new RectF();
    private int safeL, safeT, safeR, safeB;

    // own rotation, so landscape works even with the system auto-rotate turned off
    private int vRot;                       // 0, 90 (left side up) or 270 (right side up)
    private android.view.OrientationEventListener orient;
    private final android.graphics.Matrix vm = new android.graphics.Matrix(), vmInv = new android.graphics.Matrix();

    private float vw() { return vRot == 0 ? getWidth() : getHeight(); }

    private float vh() { return vRot == 0 ? getHeight() : getWidth(); }

    private void startOrientation() {
        if (preview || orient != null) return;
        orient = new android.view.OrientationEventListener(getContext()) {
            @Override public void onOrientationChanged(int deg) {
                if (deg == ORIENTATION_UNKNOWN) return;
                int want = vRot;
                if (deg >= 65 && deg <= 115) want = 90;
                else if (deg >= 245 && deg <= 295) want = 270;
                else if (deg >= 335 || deg <= 25) want = 0;
                String mode = Prefs.str(getContext(), Prefs.ORIENTATION, "auto");
                if ("portrait".equals(mode) || "system".equals(mode)) want = 0;
                if ("landscape".equals(mode) && want == 0) want = vRot == 0 ? 270 : vRot;
                // the window itself already turned: nothing to do
                if (getWidth() > getHeight()) want = 0;
                if (want != vRot) {
                    vRot = want;
                    invalidate();
                }
            }
        };
        if (orient.canDetectOrientation()) orient.enable();
    }

    private void stopOrientation() {
        if (orient != null) orient.disable();
        orient = null;
        vRot = 0;
    }

    private void updateMatrix() {
        vm.reset();
        if (vRot == 90) { vm.setRotate(-90); vm.postTranslate(0, getHeight()); }
        else if (vRot == 270) { vm.setRotate(90); vm.postTranslate(getWidth(), 0); }
        vm.invert(vmInv);
    }

    /** Keeps text clear of the camera cutout while the background still fills the whole screen. */
    @Override public android.view.WindowInsets onApplyWindowInsets(android.view.WindowInsets in) {
        // the preview in the settings sits below the cutout already
        android.view.DisplayCutout dc = !preview && android.os.Build.VERSION.SDK_INT >= 28 ? in.getDisplayCutout() : null;
        if (dc != null) {
            safeL = dc.getSafeInsetLeft();
            safeT = dc.getSafeInsetTop();
            safeR = dc.getSafeInsetRight();
            safeB = dc.getSafeInsetBottom();
        } else {
            safeL = safeT = safeR = safeB = 0;
        }
        invalidate();
        return super.onApplyWindowInsets(in);
    }

    private final List<String> pages = new ArrayList<>();
    private final List<String> allPages = new ArrayList<>();
    private final List<Face> clocks = new ArrayList<>();
    private final List<Face> music = new ArrayList<>();
    private final List<Face> left = new ArrayList<>();
    private final List<Face> right = new ArrayList<>();
    private int page, clockIdx, musicIdx, leftIdx, rightIdx;

    // gestures
    private final GestureDetector gestures;
    private VelocityTracker velocity;
    private final int slop;
    private float downX, downY;
    private int axis; // 0 none, 1 horizontal, 2 vertical
    private int vTarget; // 0 page, 1 left panel, 2 right panel
    private float dragX, dragY;
    private ValueAnimator anim;
    private boolean running;
    private int jumpTarget = -1;

    // overlay
    private float overlay;
    private ValueAnimator overlayAnim;
    private final RectF gearRect = new RectF();
    private final RectF content = new RectF();
    private final RectF leftRect = new RectF(), rightRect = new RectF();

    // night
    private boolean night;
    private SensorManager sensors;
    private float lux = -1;
    private long luxSince;
    private boolean luxDark;

    private boolean wasPlaying;
    private final Set<Face> visibleFaces = new HashSet<>();
    private final Hub hub;

    public StandbyRoot(Context c) { this(c, false); }

    StandbyRoot(Context c, boolean preview) {
        super(c);
        this.preview = preview;
        env = new Env(c);
        env.preview = false;
        Prefs.upgrade(c);
        hub = Hub.get(c);
        env.hub = hub;
        for (Face f : Clocks.all()) clockFaces.put(f.id, f);
        for (Face f : Custom.all()) clockFaces.put(f.id, f);
        for (Face f : Widgets.all()) widgetFaces.put(f.id, f);
        for (Face f : Music.all()) musicFaces.put(f.id, f);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                onTap(e.getX(), e.getY());
                return true;
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                if (preview || host == null) return false;
                if (Prefs.bool(getContext(), Prefs.DOUBLE_TAP_EXIT, true)) host.exit();
                return true;
            }

            @Override public void onLongPress(MotionEvent e) {
                if (axis != 0 || host == null) return;
                if (PAGE_WIDGETS.equals(pages.get(clamp(page, pages.size()))) && urgentProgress() <= 0) {
                    // long press on the widgets page opens the layout editor right there
                    startEditing();
                    return;
                }
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                host.openSettings();
            }
        });
        loadConfig();
        setFocusable(true);
    }

    void setHost(Host h) { host = h; }

    // ------------------------------------------------------------------ config

    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener = (sp, key) -> {
        if (key == null) return;
        boolean mine = key.equals(Prefs.PAGE_CURRENT) || key.equals(Prefs.CLOCK_CURRENT) || key.equals(Prefs.MUSIC_CURRENT)
                || key.equals(Prefs.PHOTO_CURRENT) || key.equals(Prefs.DELIVERY_CURRENT)
                || key.equals(Prefs.UA_CURRENT) || key.equals(Prefs.TIMER_CURRENT) || key.equals(Prefs.WEATHER_CURRENT)
                || key.equals(Prefs.LEFT_IDX) || key.equals(Prefs.RIGHT_IDX);
        if (mine && !StandbyRoot.this.preview) return;
        if (key.equals(Prefs.LAT) || key.equals(Prefs.UNITS)) {
            StandbyRoot.this.hub.weather.invalidate();
            StandbyRoot.this.hub.weather.refresh(true);
        }
        loadConfig();
        invalidate();
    };

    void loadConfig() {
        Context c = getContext();
        allPages.clear();
        for (String s : Prefs.list(c, Prefs.PAGES, Prefs.join(Prefs.DEFAULT_PAGES))) {
            if (s.equals(PAGE_CLOCK) || s.equals(PAGE_WIDGETS) || s.equals(PAGE_MUSIC) || s.equals(PAGE_PHOTOS) || s.equals(PAGE_DELIVERY)
                    || s.equals(PAGE_UA) || s.equals(PAGE_TIMER) || s.equals(PAGE_WEATHER)) allPages.add(s);
        }
        if (allPages.isEmpty()) allPages.add(PAGE_CLOCK);
        pages.clear();
        pages.addAll(allPages);
        filterPages();
        fill(clocks, clockFaces, Prefs.list(c, Prefs.CLOCKS, String.join(",", clockFaces.keySet())));
        List<String> mine = Custom.ids(c);
        for (int i = clocks.size() - 1; i >= 0; i--) {
            if (clocks.get(i) instanceof Custom.MyFace && !mine.contains(clocks.get(i).id)) clocks.remove(i);
        }
        fill(music, musicFaces, Prefs.list(c, Prefs.MUSIC, String.join(",", musicFaces.keySet())));
        fill(left, widgetFaces, Prefs.list(c, Prefs.LEFT, Prefs.DEFAULT_LEFT));
        fill(right, widgetFaces, Prefs.list(c, Prefs.RIGHT, Prefs.DEFAULT_RIGHT));
        if (clocks.isEmpty()) clocks.add(clockFaces.get("bold"));
        if (music.isEmpty()) music.add(musicFaces.get("lyrics"));
        if (left.isEmpty()) left.add(widgetFaces.get("clock"));
        if (right.isEmpty()) right.add(widgetFaces.get("calendar"));
        page = clamp(Prefs.integer(c, Prefs.PAGE_CURRENT, 0), pages.size());
        clockIdx = indexOf(clocks, Prefs.str(c, Prefs.CLOCK_CURRENT, "bold"));
        musicIdx = indexOf(music, Prefs.str(c, Prefs.MUSIC_CURRENT, "lyrics"));
        photoIdx = indexOf(photos, Prefs.str(c, Prefs.PHOTO_CURRENT, "photo_full"));
        deliveryIdx = indexOf(delivery, Prefs.str(c, Prefs.DELIVERY_CURRENT, "delivery_status"));
        uaIdx = indexOf(uaFaces, Prefs.str(c, Prefs.UA_CURRENT, "ua_overview"));
        timerIdx = indexOf(timers, Prefs.str(c, Prefs.TIMER_CURRENT, "timer"));
        weatherIdx = indexOf(weatherFaces, Prefs.str(c, Prefs.WEATHER_CURRENT, "wx_full"));
        if (!editing()) {
            tiles.clear();
            tiles.addAll(Tiles.parse(Prefs.str(c, Prefs.WIDGET_LAYOUT, ""), widgetFaces));
        }
        leftIdx = clamp(Prefs.integer(c, Prefs.LEFT_IDX, 0), left.size());
        rightIdx = clamp(Prefs.integer(c, Prefs.RIGHT_IDX, 0), right.size());
        env.reload(night);
        if (host != null) host.onNight(night, dimLevel());
        updateVisible();
    }

    /** Music and delivery show up only while they have something to show. */
    private void filterPages() {
        if (!Prefs.bool(getContext(), Prefs.SMART_PAGES, true) || preview) return;
        for (int i = pages.size() - 1; i >= 0 && pages.size() > 1; i--) {
            String id = pages.get(i);
            if (PAGE_MUSIC.equals(id) && !hub.media.active()) pages.remove(i);
            else if (PAGE_DELIVERY.equals(id) && hub.deliveries.isEmpty()) pages.remove(i);
        }
    }

    /** Rebuilds the visible page list, keeping the current page if it is still there. */
    private void refreshPages() {
        if (axis != 0 || anim != null || pages.isEmpty()) return;
        String cur = pages.get(clamp(page, pages.size()));
        List<String> next = new ArrayList<>(allPages);
        List<String> old = new ArrayList<>(pages);
        pages.clear();
        pages.addAll(next);
        filterPages();
        if (pages.equals(old)) return;
        int i = pages.indexOf(cur);
        if (i < 0) {
            int home = pages.indexOf(PAGE_CLOCK);
            page = home >= 0 ? home : 0;
        } else page = i;
        updateVisible();
    }

    private static void fill(List<Face> out, Map<String, Face> all, List<String> ids) {
        out.clear();
        for (String id : ids) {
            Face f = all.get(id);
            if (f != null) out.add(f);
        }
    }

    private static int indexOf(List<Face> l, String id) {
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(id)) return i;
        return 0;
    }

    private static int clamp(int v, int size) {
        return size == 0 ? 0 : Math.max(0, Math.min(size - 1, v));
    }

    private void save() {
        if (preview) return;
        Prefs.get(getContext()).edit()
                .putInt(Prefs.PAGE_CURRENT, page)
                .putString(Prefs.CLOCK_CURRENT, clocks.get(clockIdx).id)
                .putString(Prefs.MUSIC_CURRENT, music.get(musicIdx).id)
                .putString(Prefs.PHOTO_CURRENT, photos.get(photoIdx).id)
                .putString(Prefs.DELIVERY_CURRENT, delivery.get(deliveryIdx).id)
                .putString(Prefs.UA_CURRENT, uaFaces.get(uaIdx).id)
                .putString(Prefs.TIMER_CURRENT, timers.get(timerIdx).id)
                .putString(Prefs.WEATHER_CURRENT, weatherFaces.get(weatherIdx).id)
                .putInt(Prefs.LEFT_IDX, leftIdx)
                .putInt(Prefs.RIGHT_IDX, rightIdx)
                .apply();
    }

    // ------------------------------------------------------------------ lifecycle

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Prefs.get(getContext()).registerOnSharedPreferenceChangeListener(prefsListener);
        resume();
    }

    @Override protected void onDetachedFromWindow() {
        pause();
        Prefs.get(getContext()).unregisterOnSharedPreferenceChangeListener(prefsListener);
        super.onDetachedFromWindow();
    }

    void resume() {
        if (running) return;
        running = true;
        hub.acquire(onData);
        wasPlaying = hub.media.playing;
        if (!preview) startSensors();
        startOrientation();
        updateNight();
        updateVisible();
        invalidate();
        if (!preview) showOverlay(true);
    }

    void pause() {
        if (editing()) editor.finish(false);
        if (!running) return;
        running = false;
        handler.removeCallbacksAndMessages(null);
        stopSensors();
        stopOrientation();
        for (Face f : visibleFaces) f.visible(env, false);
        visibleFaces.clear();
        hub.release(onData);
        if (anim != null) anim.cancel();
    }

    private final Runnable onData = () -> {
        refreshPages();
        MediaHub mh = StandbyRoot.this.hub.media;
        boolean playing = mh.playing;
        long nowUp = SystemClock.uptimeMillis();
        boolean fresh = playing && !wasPlaying && nowUp - StandbyRoot.this.lastPlayingAt > 90_000;   // a new listening session, not a track change
        if (fresh && !StandbyRoot.this.preview && Prefs.bool(getContext(), Prefs.AUTO_MUSIC, false)) {
            int mi = pages.indexOf(PAGE_MUSIC);
            if (mi >= 0 && mi != page && axis == 0 && anim == null) jumpTo(mi);
        }
        if (playing) StandbyRoot.this.lastPlayingAt = nowUp;
        wasPlaying = playing;
        String track = mh.has() && playing ? mh.title + "\u0000" + mh.artist : null;
        if (track != null && !track.equals(StandbyRoot.this.lastTrack)) {
            StandbyRoot.this.lastTrack = track;
            if (!PAGE_MUSIC.equals(pages.get(page))) {
                info(getContext().getString(R.string.now_playing), mh.title, mh.artist,
                        mh.art != null ? new android.graphics.drawable.BitmapDrawable(getResources(), mh.art) : null, PAGE_MUSIC);
            }
        }
        Hub.Urgent u = StandbyRoot.this.hub.urgent;
        String uk = u != null ? u.key : null;
        if (!StandbyRoot.this.preview && (uk == null ? seenUrgent != null : !uk.equals(seenUrgent))) {
            seenUrgent = uk;
            if (uk != null && anim == null && axis != 0) {
                // drop a half-done swipe: the card takes the touches from here
                axis = 0;
                dragX = dragY = 0;
                if (velocity != null) { velocity.recycle(); velocity = null; }
            }
            if (host != null) host.onUrgent(uk != null);
        }
        UaRepo ua = StandbyRoot.this.hub.ua;
        if (ua.alertChangedAt != 0 && ua.alertChangedAt != seenAlert) {
            seenAlert = ua.alertChangedAt;
            // the alert pill shows it on every page; the page itself is not switched any more
            if (ua.alert && !StandbyRoot.this.preview) buzz(new long[]{0, 500, 250, 500, 250, 500});
        }
        long near = StandbyRoot.this.hub.deliveryNearAt;
        if (near != 0 && near != seenNear) {
            seenNear = near;
            if (!StandbyRoot.this.preview) buzz(new long[]{0, 120, 100, 120, 100, 250});
        }
        long dn = StandbyRoot.this.hub.deliveryNewAt;
        if (dn != 0 && dn != seenDelivery) {
            seenDelivery = dn;
            int di = pages.indexOf(PAGE_DELIVERY);
            if (!StandbyRoot.this.preview && Prefs.bool(getContext(), Prefs.AUTO_DELIVERY, false)) {
                if (di >= 0 && di != page && axis == 0 && anim == null) jumpTo(di);
            } else if (!StandbyRoot.this.hub.deliveries.isEmpty() && (di < 0 || di != page) && !LiveCard.enabled(StandbyRoot.this.env)) {
                Hub.Delivery d = StandbyRoot.this.hub.deliveries.get(0);
                String eta = d.eta();
                info(d.app, d.title + (eta != null ? " · " + eta : ""), d.text, d.icon, PAGE_DELIVERY);
            }
        }
        invalidate();
    };

    private final Runnable tick = this::invalidate;
    private long lastPlayingAt;
    private String lastTrack;

    /** Klokko's own small card (now playing, delivery status) when that page is not on screen. */
    private void info(String head, String title, String text, android.graphics.drawable.Drawable icon, String pageId) {
        if (preview || !Prefs.bool(getContext(), Prefs.INFO_BANNERS, true)) return;
        Hub.NotifItem it = new Hub.NotifItem();
        it.key = "nocta:" + pageId;
        it.app = head == null ? "" : head;
        it.title = title == null ? "" : title;
        it.text = text == null ? "" : text;
        it.icon = icon;
        it.when = System.currentTimeMillis();
        it.page = pageId;
        hub.banner = it;
        hub.bannerAt = SystemClock.uptimeMillis();
        invalidate();
    }

    private void buzz(long[] pattern) {
        try {
            android.os.Vibrator v = getContext().getSystemService(android.os.Vibrator.class);
            if (v != null && v.hasVibrator()) v.vibrate(android.os.VibrationEffect.createWaveform(pattern, -1));
        } catch (RuntimeException ignored) {}
    }

    // ------------------------------------------------------------------ night mode

    private void startSensors() {
        String mode = Prefs.str(getContext(), Prefs.NIGHT, "auto");
        if (!"auto".equals(mode)) return;
        sensors = (SensorManager) getContext().getSystemService(Context.SENSOR_SERVICE);
        if (sensors == null) return;
        Sensor light = sensors.getDefaultSensor(Sensor.TYPE_LIGHT);
        if (light != null) sensors.registerListener(lightListener, light, SensorManager.SENSOR_DELAY_NORMAL);
    }

    private void stopSensors() {
        if (sensors != null) sensors.unregisterListener(lightListener);
        sensors = null;
    }

    private final SensorEventListener lightListener = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent ev) {
            float v = ev.values[0];
            lux = v;
            int thr = Prefs.integer(getContext(), Prefs.NIGHT_LUX, 4);
            boolean dark = luxDark ? v < thr * 2.5f + 2 : v < thr;
            long now = SystemClock.uptimeMillis();
            if (dark != luxDark) {
                if (luxSince == 0) luxSince = now;
                if (now - luxSince > 2500) {
                    luxDark = dark;
                    luxSince = 0;
                    updateNight();
                }
            } else {
                luxSince = 0;
            }
        }

        @Override public void onAccuracyChanged(Sensor s, int a) {}
    };

    private void updateNight() {
        String mode = Prefs.str(getContext(), Prefs.NIGHT, "auto");
        boolean n;
        switch (mode) {
            case "always": n = true; break;
            case "off": n = false; break;
            case "schedule": {
                Calendar cal = Calendar.getInstance();
                int m = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
                int from = Prefs.integer(getContext(), Prefs.NIGHT_FROM, 22 * 60);
                int to = Prefs.integer(getContext(), Prefs.NIGHT_TO, 7 * 60);
                n = from <= to ? (m >= from && m < to) : (m >= from || m < to);
                break;
            }
            default: n = luxDark;
        }
        if (forceNight) n = true;
        if (preview) n = "always".equals(mode);
        if (n != night) {
            night = n;
            env.reload(night);
            invalidate();
        }
        if (host != null) host.onNight(night, dimLevel());
    }

    private float dimLevel() {
        return Prefs.integer(getContext(), Prefs.NIGHT_DIM, 40) / 100f;
    }

    // ------------------------------------------------------------------ drawing

    @Override protected void onDraw(Canvas c) {
        if (getWidth() < 2 || getHeight() < 2) return;
        if (sleeping) {
            c.drawColor(0xFF000000);
            handler.removeCallbacks(tick);
            return;
        }
        env.tick();
        env.smooth = !preview && hub.charging && Prefs.bool(getContext(), Prefs.SMOOTH, true);
        cycle();
        refreshPages();
        if (env.uptime - lastUaTick > 5000) {
            lastUaTick = env.uptime;
            hub.expireDeliveries();
            hub.ua.tick();
            updateSunrise();
        }
        env.controls = overlay > 0.01f;
        if ("schedule".equals(Prefs.str(getContext(), Prefs.NIGHT, "auto")) && env.second() == 0) updateNight();
        c.drawColor(env.p.bg);
        if (getWidth() > getHeight() && vRot != 0) vRot = 0;
        updateMatrix();
        c.save();
        c.concat(vm);
        float w = vw(), h = vh();
        env.viewW = w;
        env.viewH = h;
        float padX = w * (w > h ? 0.025f : 0.04f), padY = h * (w > h ? 0.045f : 0.03f);
        // symmetric margins so faces stay centred, plus the cutout on its own side
        float sx = Math.max(safeL, safeR), sy = Math.max(safeT, safeB);
        if (vRot != 0) { float t = sx; sx = sy; sy = t; }   // the cutout turns with the picture
        content.set(padX + sx, padY + sy, w - padX - sx, h - padY - sy);
        liveBottom = content.bottom;
        boolean liveShow = liveOnPage();
        content.bottom -= live.reserve(env, h, liveShow);
        drawBackground(c, w, h);
        if (sunrise > 0) drawSunrise(c, w, h);
        c.save();
        if (!preview && Prefs.bool(getContext(), Prefs.BURN_IN, true)) {
            double a = Math.toRadians((env.hour() * 60 + env.minute()) * 37 % 360);
            float d = 5 * env.dp;
            c.translate((float) Math.cos(a) * d, (float) Math.sin(a) * d);
        }
        if (axis == 1 || (anim != null && dragX != 0)) {
            int n = pages.size();
            drawPage(c, page, dragX, true);
            if (dragX < 0) drawPage(c, jumpTarget >= 0 ? jumpTarget : (page + 1) % n, dragX + w, false);
            else if (dragX > 0) drawPage(c, (page - 1 + n) % n, dragX - w, false);
        } else {
            drawPage(c, page, 0, true);
        }
        if (!preview) {
            liveArea.set(content.left, content.top, content.right, liveBottom);
            live.draw(c, w, h, liveArea, liveBottom, liveShow, env);
        }
        drawStrip(c, w, h);
        c.restore();
        if (overlay > 0.01f) drawOverlay(c, w, h);
        drawCallPill(c, w, h);
        drawAlertPill(c, w, h);
        if (urgentProgress() <= 0) drawBanner(c, w, h); else bannerRect.setEmpty();
        if (env.p.night && !preview) {
            float dim = dimLevel();
            if (dim > 0) c.drawColor(Palette.alpha(0xFF000000, dim * 0.7f));
        }
        drawUrgent(c, w, h);
        c.restore();
        schedule();
    }

    // free layout of the widgets page and its editor
    private final List<Tiles.Tile> tiles = new ArrayList<>();
    private Tiles editor;
    private final RectF tileRect = new RectF();

    boolean editing() { return editor != null && editor.on; }

    private Tiles editor() {
        if (editor == null) {
            List<String> order = new ArrayList<>(widgetFaces.keySet());
            editor = new Tiles(this, env, widgetFaces, order, (list, classic) -> {
                tiles.clear();
                tiles.addAll(list);
                if (!preview) Prefs.get(getContext()).edit().putString(Prefs.WIDGET_LAYOUT, Tiles.format(list)).apply();
                updateVisible();
                showOverlay(true);
            });
        }
        return editor;
    }

    private void startEditing() {
        if (preview || editing()) return;
        List<Tiles.Tile> from = new ArrayList<>(tiles);
        if (from.isEmpty()) {
            // start from what the two halves show now
            from.add(new Tiles.Tile(left.get(clamp(leftIdx, left.size())).id, 0, 0, 3, 4));
            Face r = right.get(clamp(rightIdx, right.size()));
            if (!r.id.equals(from.get(0).id)) from.add(new Tiles.Tile(r.id, 3, 0, 3, 4));
        }
        axis = 0;
        dragX = dragY = 0;
        showOverlay(false);
        editor().start(from);
        updateVisible();
    }

    /** Back while editing leaves the editor and keeps the layout. */
    boolean leaveEditor() {
        if (!editing()) return false;
        editor.finish(false);
        return true;
    }

    private final LiveCard live = new LiveCard();
    private final RectF liveArea = new RectF();
    private float liveBottom;     // where the page content ends without the live card

    /** The live card shows on every page but the delivery page, which shows the order itself. */
    private boolean liveOnPage() {
        if (preview || pages.isEmpty() || editing()) return false;
        return !PAGE_DELIVERY.equals(pages.get(clamp(page, pages.size())));
    }

    private void drawPage(Canvas c, int idx, float dx, boolean main) {
        String id = pages.get(idx);
        c.save();
        c.translate(dx, 0);
        switch (id) {
            case PAGE_WIDGETS: drawWidgets(c, main); break;
            case PAGE_MUSIC: drawStack(c, scaledContent(), music, musicIdx, main && vTarget == 0); break;
            case PAGE_PHOTOS: drawStack(c, content, photos, photoIdx, main && vTarget == 0); break;
            case PAGE_DELIVERY: drawStack(c, content, delivery, deliveryIdx, main && vTarget == 0); break;
            case PAGE_UA: drawStack(c, content, uaFaces, uaIdx, main && vTarget == 0); break;
            case PAGE_TIMER: drawStack(c, content, timers, timerIdx, main && vTarget == 0); break;
            case PAGE_WEATHER: drawStack(c, content, weatherFaces, weatherIdx, main && vTarget == 0); break;
            default: drawStack(c, scaledContent(), clocks, clockIdx, main && vTarget == 0);
        }
        c.restore();
    }

    private void drawWidgets(Canvas c, boolean main) {
        if (editing() && main) {
            editor.draw(c, content, vw(), vh());
            return;
        }
        if (!tiles.isEmpty()) {
            float gap = Tiles.gap(content, env);
            for (Tiles.Tile t : tiles) {
                Face f = widgetFaces.get(t.id);
                if (f == null) continue;
                Tiles.rect(t, content, gap, tileRect);
                f.draw(c, new RectF(tileRect), env);
            }
            return;
        }
        float gap = Math.min(content.width(), content.height()) * 0.04f;
        if (content.width() >= content.height()) {
            float half = (content.width() - gap) / 2;
            leftRect.set(content.left, content.top, content.left + half, content.bottom);
            rightRect.set(content.right - half, content.top, content.right, content.bottom);
        } else {
            float half = (content.height() - gap) / 2;
            leftRect.set(content.left, content.top, content.right, content.top + half);
            rightRect.set(content.left, content.bottom - half, content.right, content.bottom);
        }
        drawStack(c, leftRect, left, leftIdx, main && vTarget == 1);
        drawStack(c, rightRect, right, rightIdx, main && vTarget == 2);
        if (env.controls) {
            drawStackDots(c, leftRect, left.size(), leftIdx);
            drawStackDots(c, rightRect, right.size(), rightIdx);
        }
    }

    private void drawStackDots(Canvas c, RectF r, int n, int idx) {
        if (n < 2) return;
        float s = 3 * env.dp, gap = 9 * env.dp;
        float x = r.right - 8 * env.dp;
        float y0 = r.centerY() - (n - 1) * gap / 2;
        for (int i = 0; i < n; i++) {
            c.drawCircle(x, y0 + i * gap, i == idx ? s * 1.3f : s,
                    Draw.fill(Palette.alpha(i == idx ? env.p.fg : env.p.fgDim, overlay)));
        }
    }

    private void drawStack(Canvas c, RectF r, List<Face> list, int idx, boolean dragging) {
        Face f = list.get(clamp(idx, list.size()));
        boolean moving = dragging && dragY != 0 && list.size() > 1;
        if (!moving) {
            f.draw(c, r, env);
            return;
        }
        float h = r.height() + content.top;
        c.save();
        c.clipRect(r.left - 2, r.top - 2, r.right + 2, r.bottom + 2);
        float frac = Math.min(1, Math.abs(dragY) / h);
        int n = list.size();
        Face other = dragY < 0 ? list.get((idx + 1) % n) : list.get((idx - 1 + n) % n);
        int save = c.saveLayerAlpha(r.left - 2, r.top - 2, r.right + 2, r.bottom + 2, Math.round(255 * (1 - frac)));
        c.translate(0, dragY);
        f.draw(c, r, env);
        c.restoreToCount(save);
        save = c.saveLayerAlpha(r.left - 2, r.top - 2, r.right + 2, r.bottom + 2, Math.round(255 * frac));
        c.translate(0, dragY < 0 ? dragY + h : dragY - h);
        other.draw(c, r, env);
        c.restoreToCount(save);
        c.restore();
    }

    private void drawOverlay(Canvas c, float w, float h) {
        Palette p = env.p;
        int n = pages.size();
        float dot = 3.2f * env.dp, gap = 12 * env.dp;
        float y = h - 14 * env.dp;
        float x0 = w / 2 - (n - 1) * gap / 2;
        for (int i = 0; i < n; i++) {
            c.drawCircle(x0 + i * gap, y, i == page ? dot * 1.35f : dot,
                    Draw.fill(Palette.alpha(i == page ? p.fg : p.fgDim, overlay)));
        }
        // style name pill
        String label = currentLabel();
        if (label != null) {
            TextPaint t = Draw.text(Fonts.get(getContext(), Fonts.TEXT_MEDIUM), 13 * env.dp, Palette.alpha(p.fg, overlay));
            float tw = t.measureText(label);
            float ph = 30 * env.dp;
            Draw.tmp.set(w / 2 - tw / 2 - 14 * env.dp, 12 * env.dp, w / 2 + tw / 2 + 14 * env.dp, 12 * env.dp + ph);
            c.drawRoundRect(Draw.tmp, ph / 2, ph / 2, Draw.fill(Palette.alpha(Palette.mix(p.bg, p.fg, 0.14f), overlay * 0.95f)));
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(label, w / 2, Draw.tmp.centerY() + 4.5f * env.dp, t);
            t.setTextAlign(Paint.Align.LEFT);
        }
        if (host != null) {
            float gs = 40 * env.dp;
            gearRect.set(w - gs - 12 * env.dp, 8 * env.dp, w - 12 * env.dp, 8 * env.dp + gs);
            c.drawCircle(gearRect.centerX(), gearRect.centerY(), gs / 2,
                    Draw.fill(Palette.alpha(Palette.mix(p.bg, p.fg, 0.14f), overlay * 0.95f)));
            Draw.gear(c, gearRect.centerX(), gearRect.centerY(), gs * 0.5f, Palette.alpha(p.fg, overlay));
        } else {
            gearRect.setEmpty();
        }
    }

    /** Small red pill on every page while an air raid alert is on. */
    private void drawAlertPill(Canvas c, float w, float h) {
        UaRepo ua = hub.ua;
        if (preview || !ua.alert || PAGE_UA.equals(pages.get(page)) || bannerProgress() > 0) return;
        float dp = env.dp;
        String style = Prefs.str(getContext(), Prefs.ALERT_STYLE, "pill");
        if ("off".equals(style)) return;
        if ("dot".equals(style)) {
            float rr = 17 * dp, cx = 14 * dp + rr, cy2 = (callRect.isEmpty() ? 12 * dp : callRect.bottom + 8 * dp) + rr;
            c.drawCircle(cx, cy2, rr, Draw.fill(env.p.night ? 0xFF7A1A16 : 0xFFE0302A));
            threatIcon(c, cx, cy2, rr * 1.15f, ua.types.isEmpty() ? "air_raid" : ua.types.iterator().next());
            return;
        }
        String s = getContext().getString(R.string.alert_on) + (ua.alertSince > 0 ? " · " + Ua.since(env, ua.alertSince) : "");
        android.text.TextPaint t = Draw.text(Fonts.get(getContext(), Fonts.TEXT_BOLD), 13 * dp, 0xFFFFFFFF);
        float tw = t.measureText(s);
        float top = callRect.isEmpty() ? 12 * dp : callRect.bottom + 8 * dp;
        RectF r = new RectF(14 * dp, top, 14 * dp + tw + 34 * dp, top + 30 * dp);
        c.drawRoundRect(r, 15 * dp, 15 * dp, Draw.fill(env.p.night ? 0xFF7A1A16 : 0xFFE0302A));
        c.drawCircle(r.left + 14 * dp, r.centerY(), 4 * dp, Draw.fill(0xFFFFFFFF));
        c.drawText(s, r.left + 24 * dp, r.centerY() + 4.5f * dp, t);
    }

    /** White glyph for the threat type: rocket for air raid, burst for shelling, etc. */
    static void threatIcon(Canvas c, float cx, float cy, float s, String type) {
        int w = 0xFFFFFFFF;
        android.graphics.Path p = Draw.p();
        switch (type) {
            case "artillery_shelling": {
                for (int i = 0; i < 8; i++) {
                    float a = i * 45;
                    c.drawLine(Draw.px(cx, s * 0.12f, a), Draw.py(cy, s * 0.12f, a), Draw.px(cx, s * (i % 2 == 0 ? 0.4f : 0.3f), a),
                            Draw.py(cy, s * (i % 2 == 0 ? 0.4f : 0.3f), a), Draw.stroke(w, s * 0.08f));
                }
                c.drawCircle(cx, cy, s * 0.1f, Draw.fill(w));
                break;
            }
            case "chemical":
            case "nuclear": {
                c.drawCircle(cx, cy, s * 0.08f, Draw.fill(w));
                for (int i = 0; i < 3; i++) {
                    Draw.tmp.set(cx - s * 0.36f, cy - s * 0.36f, cx + s * 0.36f, cy + s * 0.36f);
                    c.drawArc(Draw.tmp, -90 + i * 120 - 30, 60, true, Draw.fill(w));
                }
                c.drawCircle(cx, cy, s * 0.13f, Draw.fill(0xFFE0302A));
                c.drawCircle(cx, cy, s * 0.07f, Draw.fill(w));
                break;
            }
            case "urban_fights": {
                c.drawLine(cx - s * 0.3f, cy - s * 0.3f, cx + s * 0.3f, cy + s * 0.3f, Draw.stroke(w, s * 0.1f));
                c.drawLine(cx + s * 0.3f, cy - s * 0.3f, cx - s * 0.3f, cy + s * 0.3f, Draw.stroke(w, s * 0.1f));
                break;
            }
            default: {
                // rocket, tilted
                c.save();
                c.rotate(45, cx, cy);
                p.moveTo(cx, cy - s * 0.42f);
                p.quadTo(cx + s * 0.15f, cy - s * 0.2f, cx + s * 0.12f, cy + s * 0.18f);
                p.lineTo(cx + s * 0.25f, cy + s * 0.34f);
                p.lineTo(cx + s * 0.1f, cy + s * 0.3f);
                p.lineTo(cx, cy + s * 0.38f);
                p.lineTo(cx - s * 0.1f, cy + s * 0.3f);
                p.lineTo(cx - s * 0.25f, cy + s * 0.34f);
                p.lineTo(cx - s * 0.12f, cy + s * 0.18f);
                p.quadTo(cx - s * 0.15f, cy - s * 0.2f, cx, cy - s * 0.42f);
                p.close();
                c.drawPath(p, Draw.fill(w));
                c.restore();
            }
        }
    }

    /** Warm light rising before the next alarm, like a wake-up lamp. */
    private void updateSunrise() {
        float lvl = 0;
        if (!preview && Prefs.bool(getContext(), Prefs.SUNRISE, true)) {
            android.app.AlarmManager am = (android.app.AlarmManager) getContext().getSystemService(Context.ALARM_SERVICE);
            android.app.AlarmManager.AlarmClockInfo n = am != null ? am.getNextAlarmClock() : null;
            if (n != null) {
                long left = n.getTriggerTime() - System.currentTimeMillis();
                long span = Prefs.integer(getContext(), Prefs.SUNRISE_MIN, 20) * 60_000L;
                if (left > 0 && left <= span) lvl = 1f - left / (float) span;
            }
        }
        if (Math.abs(lvl - sunrise) > 0.001f || (lvl == 0 && sunrise != 0)) {
            sunrise = lvl;
            if (host != null) host.onSunrise(lvl);
        }
    }

    private void drawSunrise(Canvas c, float w, float h) {
        float k = sunrise;
        int warm = Palette.mix(0xFF5A0F05, 0xFFFFB36B, k);
        Paint f = Draw.fill(warm);
        f.setShader(new android.graphics.RadialGradient(w / 2, h * 1.05f, Math.max(w, h) * (0.5f + 0.6f * k),
                Palette.alpha(warm, 0.35f + 0.5f * k), warm & 0x00FFFFFF, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, f);
        f.setShader(null);
    }

    private final RectF bannerRect = new RectF();
    private final RectF bReply = new RectF(), bClose = new RectF();
    static final long BANNER_MS = 6500;

    private long bannerDur() {
        long base = Prefs.integer(getContext(), Prefs.BANNER_SECONDS, 6) * 1000L;
        return hub.banner != null && hub.banner.reply != null ? Math.max(base, 9000) : base;
    }

    private float bannerProgress() {
        if (preview || hub.banner == null || hub.bannerAt == 0 || !Prefs.bool(getContext(), Prefs.BANNERS, true)) return 0;
        long t = env.uptime - hub.bannerAt;
        long dur = bannerDur();
        if (t < 0 || t > dur) return 0;
        float in = Math.min(1, t / 320f), out = Math.min(1, (dur - t) / 320f);
        float v = Math.min(in, out);
        return 1 - (1 - v) * (1 - v) * (1 - v);
    }

    /** Own notification card, styled like the faces. */
    private void drawBanner(Canvas c, float w, float h) {
        float k = bannerProgress();
        if (k <= 0) { bannerRect.setEmpty(); return; }
        Hub.NotifItem it = hub.banner;
        Palette p = env.p;
        float dp = env.dp;
        float bw = Math.min(w - 32 * dp, 640 * dp), bh = 84 * dp;
        float top = 14 * dp - (1 - k) * (bh + 30 * dp);
        bannerRect.set(w / 2 - bw / 2, top, w / 2 + bw / 2, top + bh);
        int bg = p.night ? 0xF0120808 : 0xF01C1C24;
        c.drawRoundRect(bannerRect, 28 * dp, 28 * dp, Draw.fill(Palette.alpha(bg, k)));
        c.drawRoundRect(bannerRect, 28 * dp, 28 * dp, Draw.stroke(Palette.alpha(p.fgFaint, k), 1 * dp));
        float ic = 44 * dp, x = bannerRect.left + 18 * dp, cy = bannerRect.centerY();
        if (it.page != null && it.icon instanceof android.graphics.drawable.BitmapDrawable) {
            Photos.drawCover(c, ((android.graphics.drawable.BitmapDrawable) it.icon).getBitmap(),
                    new RectF(x, cy - ic / 2, x + ic, cy + ic / 2), ic * 0.22f, k, 1f, 0, 0);
        } else if (it.icon != null) {
            it.icon.setBounds((int) x, (int) (cy - ic / 2), (int) (x + ic), (int) (cy + ic / 2));
            it.icon.setAlpha(Math.round(255 * k * (p.night ? 0.5f : 1f)));
            it.icon.draw(c);
            it.icon.setAlpha(255);
        }
        float tx = x + ic + 14 * dp, tw = bannerRect.right - tx - 18 * dp;
        // reply and close buttons
        float bs = 40 * dp;
        bClose.set(bannerRect.right - 14 * dp - bs, cy - bs / 2, bannerRect.right - 14 * dp, cy + bs / 2);
        c.drawCircle(bClose.centerX(), bClose.centerY(), bs / 2, Draw.fill(Palette.alpha(p.fg, 0.1f * k)));
        float xx = bs * 0.18f;
        c.drawLine(bClose.centerX() - xx, bClose.centerY() - xx, bClose.centerX() + xx, bClose.centerY() + xx, Draw.stroke(Palette.alpha(p.fg, k), 2 * dp));
        c.drawLine(bClose.centerX() + xx, bClose.centerY() - xx, bClose.centerX() - xx, bClose.centerY() + xx, Draw.stroke(Palette.alpha(p.fg, k), 2 * dp));
        tw -= bs + 10 * dp;
        bReply.setEmpty();
        if (it.reply != null && host != null) {
            android.text.TextPaint rp = Draw.text(Fonts.get(getContext(), Fonts.TEXT_BOLD), 13 * dp, Palette.alpha(0xFF14111F, k));
            String rs = getContext().getString(R.string.reply);
            float rw = rp.measureText(rs) + 28 * dp;
            bReply.set(bClose.left - 10 * dp - rw, cy - bs / 2, bClose.left - 10 * dp, cy + bs / 2);
            c.drawRoundRect(bReply, bs / 2, bs / 2, Draw.fill(Palette.alpha(p.a1, k)));
            rp.setTextAlign(Paint.Align.CENTER);
            c.drawText(rs, bReply.centerX(), bReply.centerY() + 4.5f * dp, rp);
            tw -= rw + 10 * dp;
        }
        boolean priv = Prefs.bool(getContext(), Prefs.NOTIF_PRIVATE, false);
        android.text.TextPaint a = Draw.text(Fonts.get(getContext(), Fonts.TEXT_MEDIUM), 12 * dp, Palette.alpha(p.a1, k));
        String head = (it.app == null ? "" : it.app) + (it.page != null ? "" : " · "
                + android.text.format.DateFormat.getTimeFormat(getContext()).format(new java.util.Date(it.when)));
        c.drawText(Draw.ellipsize(a, head, tw), tx, cy - 14 * dp, a);
        a = Draw.text(Fonts.get(getContext(), Fonts.TEXT_BOLD), 15 * dp, Palette.alpha(p.fg, k));
        c.drawText(Draw.ellipsize(a, priv ? it.app : it.title, tw), tx, cy + 4 * dp, a);
        a = Draw.text(Fonts.get(getContext(), Fonts.TEXT), 13.5f * dp, Palette.alpha(p.fgDim, k));
        c.drawText(Draw.ellipsize(a, priv ? getContext().getString(R.string.hidden_content) : it.text, tw), tx, cy + 22 * dp, a);
    }

    // ------------------------------------------------------------------ calls and alarms

    private final RectF callRect = new RectF();
    private final RectF uYes = new RectF(), uNo = new RectF(), uBody = new RectF();

    private float urgentProgress() {
        Hub.Urgent u = hub.urgent;
        if (preview || u == null) return 0;
        float t = Math.min(1, Math.max(0, (env.uptime - u.seenAt) / 320f));
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    private static void send(android.app.PendingIntent pi) {
        if (pi == null) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
                o.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                pi.send(null, 0, null, null, null, null, o.toBundle());
            } else {
                pi.send();
            }
        } catch (Exception ignored) {
        }
    }

    /** Green pill while a call is going on, with its length; tap returns to the call. */
    private void drawCallPill(Canvas c, float w, float h) {
        callRect.setEmpty();
        Hub.Urgent call = hub.call;
        if (preview || call == null) return;
        float dp = env.dp;
        long secs = Math.max(0, (System.currentTimeMillis() - call.when) / 1000);
        String s = call.when > 0 && secs < 24 * 3600
                ? (secs >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", secs / 3600, secs / 60 % 60, secs % 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", secs / 60, secs % 60))
                : getContext().getString(R.string.call_ongoing);
        TextPaint t = Draw.text(Fonts.get(getContext(), Fonts.TEXT_BOLD), 13 * dp, 0xFFFFFFFF);
        float tw = t.measureText(s);
        callRect.set(14 * dp, 12 * dp, 14 * dp + tw + 46 * dp, 42 * dp);
        c.drawRoundRect(callRect, 15 * dp, 15 * dp, Draw.fill(env.p.night ? 0xFF0F5A2C : 0xFF30A46C));
        handset(c, callRect.left + 17 * dp, callRect.centerY(), 17 * dp, 0, 0xFFFFFFFF);
        c.drawText(s, callRect.left + 32 * dp, callRect.centerY() + 4.5f * dp, t);
    }

    /** Full-screen card for a ringing call or alarm: who, and big answer / decline buttons. */
    private void drawUrgent(Canvas c, float w, float h) {
        float k = urgentProgress();
        uYes.setEmpty();
        uNo.setEmpty();
        uBody.setEmpty();
        if (k <= 0) return;
        Hub.Urgent u = hub.urgent;
        float dp = env.dp, m = Math.min(w, h);
        boolean isCall = u.kind == Hub.Urgent.CALL;
        c.drawColor(Palette.alpha(0xF2000000, k));
        float lift = (1 - k) * 24 * dp;
        // avatar with soft rings that breathe while it rings
        float ar = m * 0.1f, acx = w / 2, acy = h * 0.25f + lift;
        float ph = ((env.uptime - u.seenAt) % 1600) / 1600f;
        int ring = isCall ? 0xFF34C759 : env.p.a1;
        for (int i = 0; i < 2; i++) {
            float q = (ph + i * 0.5f) % 1f;
            c.drawCircle(acx, acy, ar * (1 + q * 0.7f), Draw.stroke(Palette.alpha(ring, k * (1 - q) * 0.55f), 2 * dp));
        }
        c.drawCircle(acx, acy, ar, Draw.fill(Palette.alpha(0xFF24222C, k)));
        if (u.avatar != null) {
            c.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addCircle(acx, acy, ar, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            u.avatar.setBounds(Math.round(acx - ar), Math.round(acy - ar), Math.round(acx + ar), Math.round(acy + ar));
            u.avatar.setAlpha(Math.round(255 * k));
            u.avatar.draw(c);
            u.avatar.setAlpha(255);
            c.restore();
        } else if (isCall) {
            String ini = u.title.isEmpty() ? "" : u.title.substring(0, u.title.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.getDefault());
            if (!ini.isEmpty() && Character.isLetter(ini.codePointAt(0))) {
                TextPaint ip = Draw.text(Fonts.get(getContext(), Fonts.WIDE_BOLD), ar * 0.9f, Palette.alpha(0xFFFFFFFF, k));
                ip.setTextAlign(Paint.Align.CENTER);
                c.drawText(ini, acx, acy + ar * 0.32f, ip);
            } else {
                handset(c, acx, acy, ar * 0.9f, 0, Palette.alpha(0xFFFFFFFF, k));
            }
        } else {
            bell(c, acx, acy, ar * 0.95f, Palette.alpha(0xFFFFFFFF, k));
        }
        // name and what it is
        float tw = w * 0.86f;
        TextPaint tp = Draw.text(Fonts.get(getContext(), Fonts.WIDE_BOLD), Math.min(m * 0.075f, 34 * dp), Palette.alpha(0xFFFFFFFF, k));
        tp.setTextAlign(Paint.Align.CENTER);
        String title = u.title.isEmpty() ? u.app : u.title;
        float ty = acy + ar * 1.75f + tp.getTextSize() * 0.4f;
        c.drawText(Draw.ellipsize(tp, title, tw), w / 2, ty, tp);
        TextPaint sp = Draw.text(Fonts.get(getContext(), Fonts.TEXT), Math.min(m * 0.04f, 16 * dp), Palette.alpha(0xB3FFFFFF, k));
        sp.setTextAlign(Paint.Align.CENTER);
        String sub = isCall ? getContext().getString(R.string.call_incoming) + " · " + u.app
                : (u.text.isEmpty() ? u.app : u.text);
        float sy = ty + sp.getTextSize() * 1.7f;
        c.drawText(Draw.ellipsize(sp, sub, tw), w / 2, sy, sp);
        uBody.set(0, acy - ar * 1.7f, w, sy + sp.getTextSize());
        // buttons
        float br = Math.min(m * 0.085f, 40 * dp);
        float by = Math.min(h - br - 34 * dp, Math.max(sy + br + 26 * dp, h * 0.76f)) + lift;
        float gap = Math.min(w * 0.18f, 150 * dp);
        TextPaint lp = Draw.text(Fonts.get(getContext(), Fonts.TEXT_MEDIUM), 13 * dp, Palette.alpha(0xCCFFFFFF, k));
        lp.setTextAlign(Paint.Align.CENTER);
        if (isCall) {
            if (u.no != null) {
                float x = u.yes != null ? w / 2 - gap : w / 2;
                uNo.set(x - br, by - br, x + br, by + br);
                c.drawCircle(x, by, br, Draw.fill(Palette.alpha(0xFFE5484D, k)));
                handset(c, x, by, br * 0.95f, 135, Palette.alpha(0xFFFFFFFF, k));
                c.drawText(getContext().getString(R.string.call_decline), x, by + br + 20 * dp, lp);
            }
            if (u.yes != null) {
                float x = u.no != null ? w / 2 + gap : w / 2;
                uYes.set(x - br, by - br, x + br, by + br);
                float pulse = 1 + 0.06f * (float) Math.sin(ph * Math.PI * 2);
                c.drawCircle(x, by, br * pulse, Draw.fill(Palette.alpha(0xFF30A46C, k)));
                handset(c, x, by, br * 0.95f, 0, Palette.alpha(0xFFFFFFFF, k));
                c.drawText(getContext().getString(R.string.call_answer), x, by + br + 20 * dp, lp);
            }
        } else {
            // alarm or timer: its own actions as wide pills (snooze, stop)
            TextPaint bp = Draw.text(Fonts.get(getContext(), Fonts.TEXT_BOLD), 16 * dp, Palette.alpha(0xFFFFFFFF, k));
            bp.setTextAlign(Paint.Align.CENTER);
            float bh = 56 * dp;
            String nl = u.noLabel != null ? u.noLabel : getContext().getString(R.string.call_dismiss);
            String yl = u.yesLabel != null ? u.yesLabel : getContext().getString(R.string.call_dismiss);
            float bw = Math.min(w * 0.32f, Math.max(bp.measureText(nl), u.yes != null ? bp.measureText(yl) : 0) + 64 * dp);
            if (u.no != null) {
                float x = u.yes != null ? w / 2 - bw / 2 - 8 * dp : w / 2;
                uNo.set(x - bw / 2, by - bh / 2, x + bw / 2, by + bh / 2);
                c.drawRoundRect(uNo, bh / 2, bh / 2, Draw.fill(Palette.alpha(0xFF2C2A34, k)));
                c.drawText(Draw.ellipsize(bp, nl, bw - 24 * dp), x, by + 5.5f * dp, bp);
            }
            if (u.yes != null) {
                float x = u.no != null ? w / 2 + bw / 2 + 8 * dp : w / 2;
                uYes.set(x - bw / 2, by - bh / 2, x + bw / 2, by + bh / 2);
                c.drawRoundRect(uYes, bh / 2, bh / 2, Draw.fill(Palette.alpha(env.p.a1, k)));
                bp.setColor(Palette.alpha(0xFF14111F, k));
                c.drawText(Draw.ellipsize(bp, yl, bw - 24 * dp), x, by + 5.5f * dp, bp);
            }
            if (u.no == null && u.yes == null) {
                c.drawText(getContext().getString(R.string.call_open), w / 2, by + 5 * dp, lp);
            }
        }
    }

    /** Phone handset: a thick arc with rounded ends; angle 135 turns it into "hang up". */
    private static void handset(Canvas c, float cx, float cy, float s, float angle, int color) {
        c.save();
        c.rotate(angle - 45, cx, cy);
        Paint st = Draw.stroke(color, s * 0.2f);
        st.setStrokeCap(Paint.Cap.ROUND);
        Draw.tmp.set(cx - s * 0.36f, cy - s * 0.36f, cx + s * 0.36f, cy + s * 0.36f);
        c.drawArc(Draw.tmp, 100, 160, false, st);
        Paint f = Draw.fill(color);
        float er = s * 0.15f;
        c.drawCircle(Draw.px(cx, s * 0.36f, 100 + 90), Draw.py(cy, s * 0.36f, 100 + 90), er, f);
        c.drawCircle(Draw.px(cx, s * 0.36f, 260 + 90), Draw.py(cy, s * 0.36f, 260 + 90), er, f);
        c.restore();
    }

    /** Simple bell for alarms and timers. */
    private static void bell(Canvas c, float cx, float cy, float s, int color) {
        android.graphics.Path p = Draw.p();
        p.moveTo(cx - s * 0.32f, cy + s * 0.2f);
        p.quadTo(cx - s * 0.3f, cy - s * 0.36f, cx, cy - s * 0.36f);
        p.quadTo(cx + s * 0.3f, cy - s * 0.36f, cx + s * 0.32f, cy + s * 0.2f);
        p.lineTo(cx + s * 0.38f, cy + s * 0.26f);
        p.lineTo(cx - s * 0.38f, cy + s * 0.26f);
        p.close();
        c.drawPath(p, Draw.fill(color));
        c.drawCircle(cx, cy + s * 0.36f, s * 0.07f, Draw.fill(color));
    }

    private void tapUrgent(float x, float y) {
        Hub.Urgent u = hub.urgent;
        if (u == null) return;
        float pad = 10 * env.dp;
        RectF yes = new RectF(uYes), no = new RectF(uNo);
        yes.inset(-pad, -pad);
        no.inset(-pad, -pad);
        if (!uYes.isEmpty() && yes.contains(x, y)) {
            send(u.yes);
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        } else if (!uNo.isEmpty() && no.contains(x, y)) {
            send(u.no);
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        } else if (uBody.contains(x, y)) {
            send(u.open);
        }
    }

    // ------------------------------------------------------------------ notification strip

    /** One icon per app with waiting notifications, newest app first. */
    private final List<Hub.NotifItem> stripItems = new ArrayList<>();
    private final List<RectF> stripHits = new ArrayList<>();
    /** When each app's icon first appeared, for the fade-in. */
    private final Map<String, Long> stripSeen = new java.util.HashMap<>();
    private static final int STRIP_MAX = 7;
    private static final long STRIP_FADE = 450;

    private boolean stripOn() {
        return !preview && Prefs.bool(getContext(), Prefs.NOTIF_STRIP, true);
    }

    /** Quiet row of monochrome app icons at the bottom edge, so it is clear what has come in. */
    private void drawStrip(Canvas c, float w, float h) {
        stripItems.clear();
        stripHits.clear();
        if (!stripOn() || hub.notifs.isEmpty() || editing()) {
            stripSeen.clear();
            return;
        }
        Set<String> pkgs = new HashSet<>();
        for (Hub.NotifItem it : hub.notifs) if (pkgs.add(it.pkg)) stripItems.add(it);
        stripSeen.keySet().retainAll(pkgs);
        for (String pk : pkgs) if (!stripSeen.containsKey(pk)) stripSeen.put(pk, env.uptime);
        // the page dots take this place while the controls are up
        float vis = 1 - overlay;
        if (vis <= 0.01f) return;
        Palette p = env.p;
        float dp = env.dp;
        float s = 15 * dp, gap = 14 * dp;
        int n = Math.min(stripItems.size(), STRIP_MAX);
        int more = stripItems.size() - n;
        TextPaint mt = null;
        String ms = null;
        float mw = 0;
        if (more > 0) {
            ms = "+" + more;
            mt = Draw.text(Fonts.get(getContext(), Fonts.TEXT_MEDIUM), 11.5f * dp, p.fgDim);
            mw = mt.measureText(ms);
        }
        float total = n * s + (n - 1) * gap + (more > 0 ? gap * 0.8f + mw : 0);
        float cy = Math.min(h - 13 * dp, liveBottom + (h - liveBottom) / 2);
        float x = w / 2 - total / 2;
        int tint = p.night ? p.fgDim : Palette.mix(p.fgDim, p.fg, 0.25f);
        for (int i = 0; i < n; i++) {
            Hub.NotifItem it = stripItems.get(i);
            Long since = stripSeen.get(it.pkg);
            float k = since == null ? 1 : Math.min(1, Math.max(0, (env.uptime - since) / (float) STRIP_FADE));
            k = 1 - (1 - k) * (1 - k) * (1 - k);
            float cx = x + s / 2;
            float sz = s * (0.6f + 0.4f * k);
            float alpha = vis * k * (p.night ? 0.75f : 0.9f);
            android.graphics.drawable.Drawable d = it.small;
            if (d != null) {
                d.setBounds(Math.round(cx - sz / 2), Math.round(cy - sz / 2), Math.round(cx + sz / 2), Math.round(cy + sz / 2));
                d.setTint(tint);
                d.setAlpha(Math.round(255 * alpha));
                d.draw(c);
            } else {
                c.drawCircle(cx, cy, sz * 0.28f, Draw.fill(Palette.alpha(tint, alpha)));
            }
            RectF hit = new RectF(cx - s / 2 - gap / 2, cy - s / 2 - 12 * dp, cx + s / 2 + gap / 2, h);
            stripHits.add(hit);
            x += s + gap;
        }
        if (mt != null) {
            mt.setColor(Palette.alpha(tint, vis * (p.night ? 0.75f : 0.9f)));
            c.drawText(ms, x - gap + gap * 0.8f, cy + 4 * dp, mt);
        }
    }

    /** Still fading icons in: frames are needed for a moment. */
    private boolean stripAnimating() {
        if (!stripOn()) return false;
        for (Long t : stripSeen.values()) if (env.uptime - t < STRIP_FADE + 50) return true;
        return false;
    }

    /** Tap on an icon shows that app's newest notification as a card, or opens it when cards are off. */
    private boolean tapStrip(float x, float y) {
        if (overlay > 0.5f) return false;
        for (int i = 0; i < stripHits.size() && i < stripItems.size(); i++) {
            if (!stripHits.get(i).contains(x, y)) continue;
            Hub.NotifItem it = stripItems.get(i);
            if (Prefs.bool(getContext(), Prefs.BANNERS, true)) {
                hub.banner = it;
                hub.bannerAt = SystemClock.uptimeMillis();
            } else {
                try {
                    if (it.open != null) it.open.send();
                } catch (Exception ignored) {}
            }
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            invalidate();
            return true;
        }
        return false;
    }

    private String currentLabel() {
        String id = pages.get(page);
        Context c = getContext();
        if (PAGE_CLOCK.equals(id)) return clocks.get(clockIdx).label(c) + "  " + (clockIdx + 1) + "/" + clocks.size();
        if (PAGE_MUSIC.equals(id)) return c.getString(music.get(musicIdx).name);
        if (PAGE_PHOTOS.equals(id)) return c.getString(photos.get(photoIdx).name);
        if (PAGE_DELIVERY.equals(id)) return c.getString(delivery.get(deliveryIdx).name);
        if (PAGE_UA.equals(id)) return c.getString(uaFaces.get(uaIdx).name);
        if (PAGE_TIMER.equals(id)) return c.getString(timers.get(timerIdx).name);
        if (PAGE_WEATHER.equals(id)) return c.getString(weatherFaces.get(weatherIdx).name);
        if (!tiles.isEmpty()) return c.getString(R.string.page_widgets);
        return c.getString(left.get(leftIdx).name) + "  ·  " + c.getString(right.get(rightIdx).name);
    }

    private RectF scaledContent() {
        float k = Prefs.integer(getContext(), Prefs.SCALE, 100) / 100f;
        if (Math.abs(k - 1) < 0.01f) return content;
        float dw = content.width() * (1 - k) / 2, dh = content.height() * (1 - k) / 2;
        scaled.set(content.left + dw, content.top + dh, content.right - dw, content.bottom - dh);
        return scaled;
    }

    private void drawBackground(Canvas c, float w, float h) {
        String bg = Prefs.str(getContext(), Prefs.BACKGROUND, "black");
        String id = pages.get(page);
        if (PAGE_PHOTOS.equals(id) || PAGE_MUSIC.equals(id) || "black".equals(bg)) return;
        Palette p = env.p;
        if ("photo".equals(bg)) {
            android.graphics.Bitmap b = Photos.get(getContext()).current(env);
            if (b != null) {
                Photos.drawCover(c, b, new RectF(0, 0, w, h), 0, p.night ? 0.12f : 0.32f, 1.05f, 0, 0);
                return;
            }
        }
        Paint f = Draw.fill(0xFF000000);
        int[] cols = {p.a1, p.a2, p.a3};
        float[][] pos = {{0.15f, 0.2f}, {0.85f, 0.85f}, {0.7f, 0.1f}};
        float a = p.night ? 0.06f : 0.16f;
        for (int i = 0; i < 3; i++) {
            float x = w * pos[i][0], y = h * pos[i][1], r = Math.max(w, h) * 0.55f;
            f.setShader(new android.graphics.RadialGradient(x, y, r, Palette.alpha(cols[i], a), cols[i] & 0x00FFFFFF,
                    android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, f);
        }
        f.setShader(null);
    }

    /** Switches the clock face every N minutes when enabled. */
    private void cycle() {
        int every = Prefs.integer(getContext(), Prefs.CYCLE, 0);
        if (every <= 0 || clocks.size() < 2 || preview || axis != 0 || anim != null) return;
        int m = env.hour() * 60 + env.minute();
        int slot = m / every;
        if (lastCycle == -1) { lastCycle = slot; return; }
        if (slot != lastCycle) {
            lastCycle = slot;
            if (PAGE_CLOCK.equals(pages.get(page))) {
                clockIdx = (clockIdx + 1) % clocks.size();
                updateVisible();
            }
        }
    }

    /** Black screen without redraws (pocket or timeout); the system then turns the display off. */
    void setSleeping(boolean s) {
        if (sleeping == s) return;
        sleeping = s;
        invalidate();
    }

    void setForceNight(boolean f) {
        forceNight = f;
        updateNight();
    }

    // ------------------------------------------------------------------ ticking

    private void schedule() {
        handler.removeCallbacks(tick);
        if (!running) return;
        if (anim != null || axis != 0) return; // animation drives frames
        long t = Face.TICK_MINUTE;
        for (Face f : visibleFaces) t = Math.min(t, f.tick(env));
        if (overlayAnim != null) t = Face.TICK_FRAME;
        if (hub.ua.alert && !preview) t = Math.min(t, 1000);
        if (hub.call != null && !preview) t = Math.min(t, 1000);
        if (urgentProgress() > 0) t = Face.TICK_FRAME;
        if (sunrise > 0) t = Math.min(t, 10_000);
        if (stripAnimating() || live.animating(env)) t = Face.TICK_FRAME;
        if (editing()) t = editor.busy() ? Face.TICK_FRAME : Math.min(t, 120);   // the outlines breathe a little
        if (hub.bannerAt != 0) {
            long bt = env.uptime - hub.bannerAt;
            long bd = bannerDur();
            if (bt >= 0 && bt < 360 || (bt > bd - 360 && bt < bd + 50)) t = Face.TICK_FRAME;
            else if (bt >= 0 && bt < bd) t = Math.min(t, bd - 340 - bt);
        }
        if (t < 250) {
            postInvalidateOnAnimation(); // in step with the display refresh, no judder
            return;
        }
        long now = System.currentTimeMillis();
        long delay;
        if (t >= 1000) delay = t - (now % t) + 8;
        else delay = t;
        handler.postDelayed(tick, delay);
    }

    private void updateVisible() {
        Set<Face> now = new HashSet<>();
        if (!pages.isEmpty()) {
            String id = pages.get(clamp(page, pages.size()));
            if (PAGE_WIDGETS.equals(id) && editing()) {
                now.addAll(editor.visible());
            } else if (PAGE_WIDGETS.equals(id) && !tiles.isEmpty()) {
                for (Tiles.Tile t : tiles) {
                    Face f = widgetFaces.get(t.id);
                    if (f != null) now.add(f);
                }
            } else if (PAGE_WIDGETS.equals(id)) {
                now.add(left.get(clamp(leftIdx, left.size())));
                now.add(right.get(clamp(rightIdx, right.size())));
            } else if (PAGE_MUSIC.equals(id)) {
                now.add(music.get(clamp(musicIdx, music.size())));
            } else if (PAGE_PHOTOS.equals(id)) {
                now.add(photos.get(clamp(photoIdx, photos.size())));
            } else if (PAGE_DELIVERY.equals(id)) {
                now.add(delivery.get(clamp(deliveryIdx, delivery.size())));
            } else if (PAGE_UA.equals(id)) {
                now.add(uaFaces.get(clamp(uaIdx, uaFaces.size())));
            } else if (PAGE_TIMER.equals(id)) {
                now.add(timers.get(clamp(timerIdx, timers.size())));
            } else if (PAGE_WEATHER.equals(id)) {
                now.add(weatherFaces.get(clamp(weatherIdx, weatherFaces.size())));
            } else {
                now.add(clocks.get(clamp(clockIdx, clocks.size())));
            }
        }
        if (!running) {
            visibleFaces.clear();
            visibleFaces.addAll(now);
            return;
        }
        for (Face f : visibleFaces) if (!now.contains(f)) f.visible(env, false);
        for (Face f : now) if (!visibleFaces.contains(f)) f.visible(env, true);
        visibleFaces.clear();
        visibleFaces.addAll(now);
    }

    // ------------------------------------------------------------------ touch

    @Override public boolean onTouchEvent(MotionEvent raw) {
        MotionEvent e = raw;
        if (vRot != 0) {
            e = MotionEvent.obtain(raw);
            e.transform(vmInv);
        }
        try {
            return touch(e);
        } finally {
            if (e != raw) e.recycle();
        }
    }

    private boolean touch(MotionEvent e) {
        if (urgentProgress() > 0) {
            // the call card takes every touch; nothing underneath moves
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { downX = e.getX(); downY = e.getY(); }
            if (e.getActionMasked() == MotionEvent.ACTION_UP
                    && Math.abs(e.getX() - downX) < slop * 2 && Math.abs(e.getY() - downY) < slop * 2) tapUrgent(e.getX(), e.getY());
            return true;
        }
        if (editing()) {
            editor.touch(e, content, slop);
            if (e.getActionMasked() == MotionEvent.ACTION_UP) updateVisible();   // a widget may have been swapped or added
            return true;
        }
        gestures.onTouchEvent(e);
        if (velocity == null) velocity = VelocityTracker.obtain();
        velocity.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (anim != null) anim.end();
                downX = e.getX();
                downY = e.getY();
                axis = 0;
                vTarget = 0;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (axis == 0) {
                    if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                        axis = pages.size() > 1 ? 1 : 0;
                    } else if (Math.abs(dy) > slop) {
                        axis = 2;
                        vTarget = 0;
                        if (PAGE_WIDGETS.equals(pages.get(page))) {
                            vTarget = leftRect.contains(downX, downY) ? 1 : 2;
                            if (!leftRect.contains(downX, downY) && !rightRect.contains(downX, downY)) {
                                vTarget = content.width() >= content.height()
                                        ? (downX < vw() / 2f ? 1 : 2) : (downY < vh() / 2f ? 1 : 2);
                            }
                        }
                    }
                }
                if (axis == 1) { dragX = dx; dragY = 0; invalidate(); }
                if (axis == 2 && stackSize() > 1) { dragY = dy; dragX = 0; invalidate(); }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                velocity.computeCurrentVelocity(1000);
                float vx = velocity.getXVelocity(), vy = velocity.getYVelocity();
                velocity.recycle();
                velocity = null;
                if (axis == 1) settleHorizontal(vx);
                else if (axis == 2 && stackSize() > 1) settleVertical(vy);
                else { axis = 0; dragX = dragY = 0; invalidate(); }
                return true;
            }
        }
        return true;
    }

    private int stackSize() {
        String id = pages.get(page);
        if (PAGE_MUSIC.equals(id)) return music.size();
        if (PAGE_PHOTOS.equals(id)) return photos.size();
        if (PAGE_DELIVERY.equals(id)) return delivery.size();
        if (PAGE_UA.equals(id)) return uaFaces.size();
        if (PAGE_TIMER.equals(id)) return timers.size();
        if (PAGE_WEATHER.equals(id)) return weatherFaces.size();
        if (PAGE_WIDGETS.equals(id)) return !tiles.isEmpty() ? 1 : vTarget == 1 ? left.size() : right.size();
        return clocks.size();
    }

    private void settleHorizontal(float vx) {
        float w = vw();
        int dir = 0;
        if (dragX < -w * 0.22f || vx < -1200) dir = 1;
        else if (dragX > w * 0.22f || vx > 1200) dir = -1;
        final int d = dir;
        animateTo(dragX, d == 0 ? 0 : -d * w, true, () -> {
            if (d != 0) {
                int n = pages.size();
                page = (page + d + n) % n;
                save();
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        });
    }

    private void settleVertical(float vy) {
        float h = (vTarget == 0 ? content.height() : (vTarget == 1 ? leftRect.height() : rightRect.height())) + content.top;
        int dir = 0;
        if (dragY < -h * 0.18f || vy < -1100) dir = 1;
        else if (dragY > h * 0.18f || vy > 1100) dir = -1;
        final int d = dir;
        animateTo(dragY, d == 0 ? 0 : -d * h, false, () -> {
            if (d != 0) {
                String id = pages.get(page);
                if (PAGE_MUSIC.equals(id)) musicIdx = (musicIdx + d + music.size()) % music.size();
                else if (PAGE_PHOTOS.equals(id)) photoIdx = (photoIdx + d + photos.size()) % photos.size();
                else if (PAGE_DELIVERY.equals(id)) deliveryIdx = (deliveryIdx + d + delivery.size()) % delivery.size();
                else if (PAGE_UA.equals(id)) uaIdx = (uaIdx + d + uaFaces.size()) % uaFaces.size();
                else if (PAGE_TIMER.equals(id)) timerIdx = (timerIdx + d + timers.size()) % timers.size();
                else if (PAGE_WEATHER.equals(id)) weatherIdx = (weatherIdx + d + weatherFaces.size()) % weatherFaces.size();
                else if (PAGE_WIDGETS.equals(id)) {
                    if (vTarget == 1) leftIdx = (leftIdx + d + left.size()) % left.size();
                    else rightIdx = (rightIdx + d + right.size()) % right.size();
                } else clockIdx = (clockIdx + d + clocks.size()) % clocks.size();
                save();
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                showOverlay(true);
            }
        });
    }

    private void animateTo(float from, float to, final boolean horizontal, final Runnable end) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(from, to);
        anim.setDuration(Math.max(160, Math.min(420, (long) (Math.abs(to - from) / Math.max(1, vw()) * 520))));
        anim.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        anim.addUpdateListener(a -> {
            float v = (float) a.getAnimatedValue();
            if (horizontal) dragX = v; else dragY = v;
            invalidate();
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean done;
            @Override public void onAnimationEnd(android.animation.Animator a) { finish(); }
            @Override public void onAnimationCancel(android.animation.Animator a) { finish(); }
            void finish() {
                if (done) return;
                done = true;
                end.run();
                dragX = dragY = 0;
                axis = 0;
                vTarget = 0;
                anim = null;
                updateVisible();
                invalidate();
            }
        });
        anim.start();
    }

    private void jumpTo(int target) {
        axis = 1;
        final int t = target;
        float w = vw();
        jumpTarget = t;
        animateTo(0, -w, true, () -> { page = t; jumpTarget = -1; save(); });
    }

    private void onTap(float x, float y) {
        if (!callRect.isEmpty() && hub.call != null) {
            RectF cr = new RectF(callRect);
            cr.inset(-8 * env.dp, -8 * env.dp);
            if (cr.contains(x, y)) {
                send(hub.call.open);
                return;
            }
        }
        if (!bannerRect.isEmpty() && bannerRect.contains(x, y) && hub.banner != null) {
            Hub.NotifItem it = hub.banner;
            RectF cl = new RectF(bClose); cl.inset(-8 * env.dp, -8 * env.dp);
            if (it.page != null) {
                if (!cl.contains(x, y)) {
                    int pi = pages.indexOf(it.page);
                    if (pi >= 0 && pi != page) jumpTo(pi);
                }
            } else if (cl.contains(x, y)) {
                NoctaListener.dismiss(it.key);
            } else if (!bReply.isEmpty() && bReply.contains(x, y) && host != null) {
                host.reply(it);
            } else {
                try {
                    if (it.open != null) it.open.send();
                } catch (Exception ignored) {}
            }
            hub.bannerAt = 0;
            invalidate();
            return;
        }
        if (!preview && live.tap(x, y, env)) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            invalidate();
            return;
        }
        if (tapStrip(x, y)) return;
        if (overlay > 0.5f && !gearRect.isEmpty() && host != null) {
            RectF g = new RectF(gearRect);
            g.inset(-12 * env.dp, -12 * env.dp);
            if (g.contains(x, y)) { host.openSettings(); return; }
        }
        // faces get taps first (music controls, mini player)
        if (PAGE_WIDGETS.equals(pages.get(page)) && !tiles.isEmpty()) {
            float gap = Tiles.gap(content, env);
            for (Tiles.Tile t : tiles) {
                Face f = widgetFaces.get(t.id);
                Tiles.rect(t, content, gap, tileRect);
                if (f != null && tileRect.contains(x, y) && f.tap(x, y, new RectF(tileRect), env)) {
                    invalidate();
                    showOverlay(true);
                    return;
                }
            }
        } else {
            for (Face f : visibleFaces) {
                RectF r = content;
                if (PAGE_WIDGETS.equals(pages.get(page))) r = leftRect.contains(x, y) ? leftRect : rightRect;
                if (f.tap(x, y, r, env)) { invalidate(); showOverlay(true); return; }
            }
        }
        showOverlay(overlay < 0.5f);
    }

    private final Runnable hideOverlay = () -> showOverlay(false);

    void showOverlay(boolean show) {
        handler.removeCallbacks(hideOverlay);
        float target = show ? 1 : 0;
        if (overlayAnim != null) overlayAnim.cancel();
        overlayAnim = ValueAnimator.ofFloat(overlay, target);
        overlayAnim.setDuration(show ? 180 : 420);
        overlayAnim.setInterpolator(new DecelerateInterpolator());
        overlayAnim.addUpdateListener(a -> { overlay = (float) a.getAnimatedValue(); invalidate(); });
        overlayAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) { overlayAnim = null; invalidate(); }
        });
        overlayAnim.start();
        if (show) handler.postDelayed(hideOverlay, Prefs.integer(getContext(), Prefs.OVERLAY_SECONDS, 4) * 1000L + 500);
    }
}
