package io.github.vkardin.klokko;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Live data for the faces. Sources are started only while at least one screen is visible
 * and stopped right after, so nothing runs in the background.
 */
final class Hub {
    private static Hub instance;

    static synchronized Hub get(Context c) {
        if (instance == null) instance = new Hub(c.getApplicationContext());
        return instance;
    }

    final Context ctx;
    final Handler main = new Handler(Looper.getMainLooper());
    final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<Runnable> listeners = new ArrayList<>();
    private int users;

    final WeatherRepo weather;
    final EventsRepo events;
    final MediaHub media;
    final UaRepo ua;

    // battery
    int level = -1;
    boolean charging;
    boolean wireless;
    int temperature;        // tenths of a degree
    int voltage;            // mV
    float watts;
    long fullInMs = -1;

    // system
    long ramUsed, ramTotal, diskUsed, diskTotal;
    int cpuMhz;
    private long sysAt;

    // notifications, filled by KlokkoListener
    final List<NotifItem> notifs = new ArrayList<>();
    boolean listenerConnected;

    private Hub(Context c) {
        ctx = c;
        weather = new WeatherRepo(this);
        events = new EventsRepo(this);
        media = new MediaHub(this);
        ua = new UaRepo(this);
    }

    private final BroadcastReceiver battery = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            readBattery(i);
            changed();
        }
    };

    private final BroadcastReceiver timeChange = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            events.refresh(true);
            changed();
        }
    };

    void acquire(Runnable onChange) {
        if (!listeners.contains(onChange)) listeners.add(onChange);
        if (users++ == 0) start();
    }

    void release(Runnable onChange) {
        listeners.remove(onChange);
        if (users > 0 && --users == 0) stop();
    }

    boolean active() { return users > 0; }

    private void start() {
        Intent sticky = register(battery, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky != null) readBattery(sticky);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        register(timeChange, f);
        media.start();
        weather.refresh(false);
        events.refresh(false);
        ua.tick();
    }

    private Intent register(BroadcastReceiver r, IntentFilter f) {
        if (Build.VERSION.SDK_INT >= 33) return ctx.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
        return ctx.registerReceiver(r, f);
    }

    private void stop() {
        try { ctx.unregisterReceiver(battery); } catch (RuntimeException ignored) {}
        try { ctx.unregisterReceiver(timeChange); } catch (RuntimeException ignored) {}
        media.stop();
    }

    void changed() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(this::changed);
            return;
        }
        for (int i = 0; i < listeners.size(); i++) listeners.get(i).run();
    }

    private void readBattery(Intent i) {
        int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        level = l < 0 ? -1 : Math.round(l * 100f / Math.max(1, s));
        int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        int plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        charging = plugged != 0 && status != BatteryManager.BATTERY_STATUS_DISCHARGING;
        wireless = plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS;
        temperature = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
        voltage = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
        readPower();
    }

    /** Charging power and time to full. Cheap calls into the battery service. */
    void readPower() {
        try {
            BatteryManager bm = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
            if (bm == null) return;
            long ua = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            if (ua == Long.MIN_VALUE || ua == 0) {
                watts = 0;
            } else {
                // some devices report mA, most report uA
                double amps = Math.abs(ua) > 20000 ? Math.abs(ua) / 1_000_000.0 : Math.abs(ua) / 1000.0;
                watts = (float) (amps * voltage / 1000.0);
            }
            if (Build.VERSION.SDK_INT >= 28 && charging) {
                fullInMs = bm.computeChargeTimeRemaining();
            } else {
                fullInMs = -1;
            }
        } catch (RuntimeException ignored) {
        }
    }

    /** RAM, storage and CPU clock, at most every few seconds. */
    void refreshSystem() {
        long t = SystemClock.uptimeMillis();
        if (t - sysAt < 4000 && ramTotal > 0) return;
        sysAt = t;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            ramTotal = mi.totalMem;
            ramUsed = mi.totalMem - mi.availMem;
            StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
            diskTotal = fs.getTotalBytes();
            diskUsed = diskTotal - fs.getAvailableBytes();
        } catch (RuntimeException ignored) {
        }
        cpuMhz = readCpu();
        readPower();
    }

    private static int readCpu() {
        int best = 0;
        for (int i = 0; i < 10; i++) {
            try (BufferedReader r = new BufferedReader(new FileReader(
                    "/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq"))) {
                String s = r.readLine();
                if (s != null) best = Math.max(best, Integer.parseInt(s.trim()) / 1000);
            } catch (Exception e) {
                if (i > 0) break;
            }
        }
        return best;
    }

    // deliveries, filled by KlokkoListener
    final List<Delivery> deliveries = new ArrayList<>();
    long deliveryNewAt;
    private String lastDeliveryKey;

    private final java.util.Map<String, Long> firstSeen = new java.util.HashMap<>();
    boolean deliveryNear;
    long deliveryNearAt;

    long deliverySince(Delivery d) {
        Long t = firstSeen.get(d.pkg);
        return t == null ? 0 : t;
    }

    // last known order, kept after its notification is swiped away
    private Delivery kept;
    private long keptAt;

    /** Drops a kept order once it is done or has gone quiet; called on redraw ticks. */
    void expireDeliveries() {
        if (kept == null || deliveries.isEmpty() || deliveries.get(0) != kept || !kept.dismissed) return;
        long age = System.currentTimeMillis() - keptAt;
        if ((kept.done() && age > 10 * 60_000L) || age > 90 * 60_000L) clearDelivery();
    }

    void clearDelivery() {
        kept = null;
        deliveries.clear();
        firstSeen.clear();
        lastDeliveryKey = null;
        changed();
    }

    void setDeliveries(List<Delivery> d) {
        if (d.isEmpty() && kept != null && !(kept.done() && System.currentTimeMillis() - keptAt > 10 * 60_000L)
                && System.currentTimeMillis() - keptAt < 90 * 60_000L) {
            kept.dismissed = true;
            deliveries.clear();
            deliveries.add(kept);
            return;
        }
        if (!d.isEmpty()) {
            kept = d.get(0);
            keptAt = System.currentTimeMillis();
        } else {
            kept = null;
        }
        for (Delivery x : d) if (!firstSeen.containsKey(x.pkg)) firstSeen.put(x.pkg, System.currentTimeMillis());
        boolean near = !d.isEmpty() && d.get(0).near();
        if (near && !deliveryNear) deliveryNearAt = SystemClock.uptimeMillis();
        deliveryNear = near;
        if (d.isEmpty()) firstSeen.clear();
        String top = d.isEmpty() ? null : d.get(0).key + "|" + d.get(0).title;
        if (top != null && !top.equals(lastDeliveryKey)) deliveryNewAt = SystemClock.uptimeMillis();
        lastDeliveryKey = top;
        deliveries.clear();
        deliveries.addAll(d);
    }

    /** Order status read from a delivery or taxi app notification. */
    static final class Delivery {
        static final String[] APPS = {"glovo", "bolt", "mtakso", "wolt", "uber", "uklon", "rocket", "novaposhta", "meest",
                "ukrposhta", "zakaz", "silpo", "atb", "foodtech", "eats", "yandex", "deliveroo", "justeat", "doordash", "rozetka"};

        String key, pkg, app, title, text, sub;
        boolean dismissed;
        int progress = -1, max;
        boolean indeterminate, ongoing;
        long when;
        int color;
        android.graphics.drawable.Drawable icon;
        android.graphics.Bitmap picture;
        android.app.PendingIntent open;

        static boolean isDeliveryApp(String pkg) {
            String p = pkg.toLowerCase();
            for (String a : APPS) if (p.contains(a)) return true;
            return false;
        }

        static Delivery from(Context c, android.service.notification.StatusBarNotification s, boolean anyLive) {
            android.app.Notification n = s.getNotification();
            android.os.Bundle x = n.extras;
            if (x.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION)) return null;
            if (c.getPackageName().equals(s.getPackageName())) return null;
            int max = x.getInt(android.app.Notification.EXTRA_PROGRESS_MAX, 0);
            boolean indet = x.getBoolean(android.app.Notification.EXTRA_PROGRESS_INDETERMINATE, false);
            boolean hasProgress = max > 0 || indet;
            boolean known = isDeliveryApp(s.getPackageName());
            if (!known && !(anyLive && s.isOngoing() && hasProgress)) return null;
            if ((n.flags & android.app.Notification.FLAG_GROUP_SUMMARY) != 0) return null;
            CharSequence t = x.getCharSequence(android.app.Notification.EXTRA_TITLE);
            CharSequence tx = x.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT);
            if (tx == null) tx = x.getCharSequence(android.app.Notification.EXTRA_TEXT);
            if (t == null && tx == null) return null;
            Delivery d = new Delivery();
            d.key = s.getKey();
            d.pkg = s.getPackageName();
            d.title = t == null ? "" : t.toString();
            d.text = tx == null ? "" : tx.toString().replace('\n', ' ');
            CharSequence sub = x.getCharSequence(android.app.Notification.EXTRA_SUB_TEXT);
            d.sub = sub == null ? null : sub.toString();
            d.max = max;
            d.progress = max > 0 ? x.getInt(android.app.Notification.EXTRA_PROGRESS, 0) : -1;
            d.indeterminate = indet;
            d.ongoing = s.isOngoing();
            d.when = s.getPostTime();
            d.color = n.color;
            d.open = n.contentIntent;
            try {
                android.content.pm.PackageManager pm = c.getPackageManager();
                android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(s.getPackageName(), 0);
                d.app = pm.getApplicationLabel(ai).toString();
                d.icon = pm.getApplicationIcon(ai);
            } catch (Exception e) {
                d.app = s.getPackageName();
            }
            Object pic = x.getParcelable(android.app.Notification.EXTRA_PICTURE);
            if (pic instanceof android.graphics.Bitmap) d.picture = (android.graphics.Bitmap) pic;
            if (d.picture == null) {
                try {
                    android.graphics.drawable.Icon li = n.getLargeIcon();
                    if (li != null) {
                        android.graphics.drawable.Drawable dr = li.loadDrawable(c);
                        if (dr instanceof android.graphics.drawable.BitmapDrawable)
                            d.picture = ((android.graphics.drawable.BitmapDrawable) dr).getBitmap();
                    }
                } catch (RuntimeException ignored) {}
            }
            return d;
        }

        /** The order is finished. */
        boolean done() {
            String all = (title + " " + text).toLowerCase();
            String[] k = {"доставлен", "доставлено", "delivered", "отримано", "получен", "смачного", "приятного аппетита",
                    "enjoy your", "виконано", "выполнен", "завершен", "завершено", "completed", "оцініть", "оцените", "rate your"};
            for (String s : k) if (all.contains(s)) return true;
            return false;
        }

        /** The courier is close or already here. */
        boolean near() {
            String all = (title + " " + text).toLowerCase();
            String[] k = {"рядом", "поруч", "біля", "подъезжа", "під'їжджа", "прибыл", "прибув", "на месте", "на місці",
                    "у двери", "біля дверей", "nearby", "arriv", "outside", "is here", "встречайте", "зустрічайте"};
            for (String s : k) if (all.contains(s)) return true;
            return false;
        }

        /** "15 min", "15–25 min" or "18:40" found in the notification text. */
        String eta() {
            String all = title + " " + text + " " + (sub == null ? "" : sub);
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("(\\d{1,3})\\s*[–—-]\\s*(\\d{1,3})\\s*(мин|хв|min)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(all);
            if (m.find()) return m.group(1) + "–" + m.group(2) + " " + m.group(3);
            m = java.util.regex.Pattern.compile("(\\d{1,3})\\s*(мин|хв|min)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(all);
            if (m.find()) return m.group(1) + " " + m.group(2);
            m = java.util.regex.Pattern.compile("\\b([01]?\\d|2[0-3])[:.]([0-5]\\d)\\b").matcher(all);
            if (m.find()) return m.group(1) + ":" + m.group(2);
            return null;
        }
    }

    // ringing call or alarm from another app, shown over everything
    Urgent urgent;
    // call in progress, shown as a small green pill
    Urgent call;

    static final class Urgent {
        static final int CALL = 1, ALARM = 2;
        int kind;
        String key, pkg, app, title, text;
        android.graphics.drawable.Drawable avatar;
        android.app.PendingIntent open, yes, no;    // yes = answer / second action, no = decline / first action
        String yesLabel, noLabel;
        long when;
        long seenAt;                                // uptime when Klokko first saw it, for the fade-in
    }

    // newest notification for the in-app banner
    NotifItem banner;
    long bannerAt;

    static final class NotifItem {
        android.app.PendingIntent open;
        android.app.Notification.Action reply;
        String page;          // set for Klokko's own info cards: tap opens this page
        String key, pkg, app, title, text;
        android.graphics.drawable.Drawable icon;
        android.graphics.drawable.Drawable small;   // the app's monochrome status bar icon
        long when;
        int color;
    }
}
