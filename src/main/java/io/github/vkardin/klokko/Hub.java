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
        if (d.isEmpty() && kept != null && kept.kind == Delivery.NAVIGATION) kept = null;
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
        String top = d.isEmpty() ? null : d.get(0).identity();
        if (top != null && !top.equals(lastDeliveryKey)) deliveryNewAt = SystemClock.uptimeMillis();
        lastDeliveryKey = top;
        deliveries.clear();
        deliveries.addAll(d);
    }

    /** Order status read from a delivery or taxi app notification. */
    static final class Delivery {
        static final String[] APPS = {"glovo", "bolt", "mtakso", "wolt", "uber", "uklon", "rocket", "novaposhta", "meest",
                "ukrposhta", "zakaz", "silpo", "atb", "foodtech", "eats", "eda", "lavka", "yango", "taxi", "deliveroo", "justeat",
                "doordash", "rozetka"};
        static final String[] TAXI = {"uber", "bolt", "mtakso", "uklon", "taxi", "lyft", "freenow", "cabify", "ontaxi"};
        static final String[] NAV = {"com.google.android.apps.maps", "com.waze", "ru.yandex.yandexnavi", "ru.yandex.yandexmaps",
                "net.osmand", "app.organicmaps", "com.mapswithme", "com.here.app", "com.sygic", "com.citymapper", "com.tomtom"};
        static final int DELIVERY = 0, RIDE = 1, NAVIGATION = 2, OTHER = 3;

        // Android 16 live updates: promoted notifications and their segmented progress bar
        static final int FLAG_PROMOTED = 0x00040000;
        static final String X_CRITICAL = "android.shortCriticalText", X_SEGMENTS = "android.progressSegments",
                X_POINTS = "android.progressPoints", X_TRACKER = "android.progressTrackerIcon",
                X_REQUEST_PROMOTED = "android.requestPromotedOngoing";

        String key, pkg, app, title, text, sub, critical;
        int kind;
        boolean dismissed, promoted;
        int progress = -1, max;
        boolean indeterminate, ongoing;
        long when;
        int color;
        int[] segLen, segColor, pointPos, pointColor;      // null when the app gives a plain bar
        android.graphics.drawable.Drawable icon, tracker;
        android.graphics.Bitmap picture;
        android.app.PendingIntent open;

        /** Long names anywhere in the package, short ones only at the start of a part (so "atb" is not "combatbook"). */
        static boolean isDeliveryApp(String pkg) {
            String p = pkg.toLowerCase();
            if (p.startsWith("chat.rocket")) return false;
            String[] parts = p.split("[._]");
            for (String a : APPS) {
                if (a.length() >= 5) { if (p.contains(a)) return true; continue; }
                for (String part : parts) if (part.startsWith(a)) return true;
            }
            return false;
        }

        /** Sales, discounts and news from a shop or taxi app, not an order. */
        static boolean isPromo(android.app.Notification n, String all) {
            if ("promo".equals(n.category) || "recommendation".equals(n.category) || "social".equals(n.category)) return true;
            if (android.os.Build.VERSION.SDK_INT >= 26 && n.getChannelId() != null) {
                String ch = n.getChannelId().toLowerCase();
                String[] bad = {"promo", "marketing", "advert", "offer", "news", "sale", "campaign", "discount", "recommend", "digest"};
                for (String b : bad) if (ch.contains(b)) return true;
            }
            String[] k = {"знижк", "скидк", "розпродаж", "распродаж", "промокод", "promo", "купон", "coupon",
                    "кешбек", "кэшбэк", "cashback", "sale", "discount", "black friday", "тільки сьогодні", "только сегодня",
                    "вигідн", "выгодн", "даруємо", "дарим", "подарун", "подарок", "новинк", "спецпропозиц", "спецпредлож",
                    "встигніть", "успейте", "безкоштовна доставка", "бесплатная доставка", "free delivery", "off your"};
            for (String s : k) if (all.contains(s)) return true;
            // "акція", but not "транзакція"
            if (java.util.regex.Pattern.compile("(^|[^а-яёіїєґ'’ʼ])акц[іи]").matcher(all).find()) return true;
            return java.util.regex.Pattern.compile("[-−–]\\s?\\d{1,2}\\s?%|\\d{1,2}\\s?%\\s*(off|знижк|скидк)").matcher(all).find();
        }

        /** Words that only an actual order, parcel or ride uses. */
        static boolean isOrder(String all) {
            String[] k = {"замовлен", "заказ", "order", "кур'єр", "курʼєр", "кур’єр", "курьер", "courier", "водій", "водитель",
                    "driver", "в дорозі", "в пути", "on the way", "прибуд", "приїде", "приедет", "arriv", "підтвердж",
                    "подтвержд", "confirmed", "готуєть", "готовит", "prepar", "забрав", "забрал", "picked up", "посилк", "посылк",
                    "parcel", "package", "відправлен", "отправлен", "ттн", "відділен", "отделени", "поштомат", "почтомат",
                    "ready for pickup", "поїздк", "поездк", "your trip", "your ride", "доставля", "доставим", "доставимо"};
            for (String s : k) if (all.contains(s)) return true;
            return false;
        }

        static boolean isNavApp(String pkg) {
            for (String a : NAV) if (pkg.startsWith(a)) return true;
            return false;
        }

        static boolean isRideApp(String pkg) {
            String p = pkg.toLowerCase();
            for (String a : TAXI) if (p.contains(a.toLowerCase())) return true;
            return false;
        }

        static Delivery from(Context c, android.service.notification.StatusBarNotification s, boolean anyLive) {
            android.app.Notification n = s.getNotification();
            android.os.Bundle x = n.extras;
            if (x.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION)) return null;
            if (c.getPackageName().equals(s.getPackageName())) return null;
            if (android.app.Notification.CATEGORY_CALL.equals(n.category) || android.app.Notification.CATEGORY_ALARM.equals(n.category)) return null;
            int max = x.getInt(android.app.Notification.EXTRA_PROGRESS_MAX, 0);
            boolean indet = x.getBoolean(android.app.Notification.EXTRA_PROGRESS_INDETERMINATE, false);
            java.util.ArrayList<android.os.Bundle> segs = bundles(x, X_SEGMENTS);
            boolean hasProgress = max > 0 || indet || segs != null;
            boolean promoted = s.isOngoing() && ((n.flags & FLAG_PROMOTED) != 0 || x.getBoolean(X_REQUEST_PROMOTED, false));
            // turn-by-turn guidance: its own category, or a maps app's ongoing card with a manoeuvre arrow
            boolean nav = s.isOngoing() && Prefs.bool(c, Prefs.LIVE_NAV, true) && ("navigation".equals(n.category)
                    || (isNavApp(s.getPackageName()) && n.getLargeIcon() != null && !"service".equals(n.category)
                    && !"status".equals(n.category) && !"progress".equals(n.category) && !"location_sharing".equals(n.category)));
            boolean known = isDeliveryApp(s.getPackageName());
            if (!known && !nav && !promoted && !(anyLive && s.isOngoing() && hasProgress)) return null;
            if ((n.flags & android.app.Notification.FLAG_GROUP_SUMMARY) != 0) return null;
            CharSequence t = x.getCharSequence(android.app.Notification.EXTRA_TITLE);
            CharSequence tx = x.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT);
            if (tx == null) tx = x.getCharSequence(android.app.Notification.EXTRA_TEXT);
            if (t == null && tx == null) return null;
            if (!nav && !promoted) {
                // a shop or taxi app sends sales too: it must look like an order, and not like an advert
                CharSequence sb = x.getCharSequence(android.app.Notification.EXTRA_SUB_TEXT);
                String all = ((t == null ? "" : t) + " " + (tx == null ? "" : tx) + " " + (sb == null ? "" : sb)).toLowerCase();
                if (isPromo(n, all)) return null;
                if (!s.isOngoing() && !hasProgress && !isOrder(all)) return null;
            }
            Delivery d = new Delivery();
            d.key = s.getKey();
            d.pkg = s.getPackageName();
            d.promoted = promoted;
            d.kind = nav ? NAVIGATION : isRideApp(d.pkg) ? RIDE : known ? DELIVERY : OTHER;
            CharSequence crit = x.getCharSequence(X_CRITICAL);
            d.critical = crit == null || crit.length() == 0 ? null : crit.toString();
            if (segs != null) {
                int sum = 0;
                d.segLen = new int[segs.size()];
                d.segColor = new int[segs.size()];
                for (int i = 0; i < segs.size(); i++) {
                    d.segLen[i] = Math.max(0, segs.get(i).getInt("length", 0));
                    d.segColor[i] = segs.get(i).getInt("colorInt", 0);
                    sum += d.segLen[i];
                }
                if (sum <= 0) d.segLen = d.segColor = null;
                else if (max <= 0) max = sum;
            }
            java.util.ArrayList<android.os.Bundle> pts = bundles(x, X_POINTS);
            if (pts != null) {
                d.pointPos = new int[pts.size()];
                d.pointColor = new int[pts.size()];
                for (int i = 0; i < pts.size(); i++) {
                    d.pointPos[i] = pts.get(i).getInt("position", 0);
                    d.pointColor[i] = pts.get(i).getInt("colorInt", 0);
                }
            }
            if (max <= 0 && (d.segLen != null || d.pointPos != null) && !indet) max = 100;
            try {
                Object ti = x.getParcelable(X_TRACKER);
                if (ti instanceof android.graphics.drawable.Icon) d.tracker = ((android.graphics.drawable.Icon) ti).loadDrawable(c);
            } catch (RuntimeException ignored) {}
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

        @SuppressWarnings("deprecation")
        private static java.util.ArrayList<android.os.Bundle> bundles(android.os.Bundle x, String k) {
            try {
                java.util.ArrayList<android.os.Bundle> l = x.getParcelableArrayList(k);
                return l == null || l.isEmpty() ? null : l;
            } catch (RuntimeException e) {
                return null;
            }
        }

        /** Navigation and other updates change every few seconds; only a new trip or order is news. */
        String identity() {
            return kind == NAVIGATION || kind == OTHER ? key : key + "|" + title;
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
            if (kind == NAVIGATION) return false;
            String all = (title + " " + text).toLowerCase();
            String[] k = {"рядом", "поруч", "біля", "подъезжа", "під'їжджа", "прибыл", "прибув", "на месте", "на місці",
                    "у двери", "біля дверей", "nearby", "arriv", "outside", "is here", "встречайте", "зустрічайте"};
            for (String s : k) if (all.contains(s)) return true;
            return false;
        }

        /** "15 min", "15–25 min" or "18:40" found in the notification text. */
        String eta() {
            if (critical != null) return critical;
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
