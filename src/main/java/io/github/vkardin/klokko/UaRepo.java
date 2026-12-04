package io.github.vkardin.klokko;

import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Air raid alerts (ubilling.net.ua, no key), power outage schedules (the Koly Ye open data),
 * NBU exchange rates and air quality (Open-Meteo). Everything refreshes only while a screen is on.
 */
final class UaRepo {
    static final String[] OBLASTS = {
            "Вінницька область", "Волинська область", "Дніпропетровська область", "Донецька область",
            "Житомирська область", "Закарпатська область", "Запорізька область", "Івано-Франківська область",
            "Київська область", "м. Київ", "Кіровоградська область", "Луганська область", "Львівська область",
            "Миколаївська область", "Одеська область", "Полтавська область", "Рівненська область",
            "Сумська область", "Тернопільська область", "Харківська область", "Херсонська область",
            "Хмельницька область", "Черкаська область", "Чернівецька область", "Чернігівська область"};

    static final String KOLY = "https://vkardin.github.io/koly/v1/";

    private final Hub hub;
    UaRepo(Hub hub) { this.hub = hub; }

    // ---------------------------------------------------------------- alerts

    boolean alert;
    final java.util.Map<String, Boolean> states = new java.util.HashMap<>();   // region name -> alert
    final java.util.Set<String> types = new java.util.LinkedHashSet<>();         // alert types in my region (alerts.in.ua)
    final java.util.List<String> places = new java.util.ArrayList<>();          // districts / towns under alert in my region
    long alertSince;           // epoch ms
    boolean alertReady;
    long alertChangedAt;       // uptime when the state flipped
    private long alertFetched;
    private boolean alertLoading;

    void refreshAlerts() {
        if (!Prefs.bool(hub.ctx, Prefs.ALERTS, true) || alertLoading) return;
        long t = SystemClock.elapsedRealtime();
        if (alertFetched != 0 && t - alertFetched < 45_000) return;
        alertFetched = t;
        alertLoading = true;
        final String region = Prefs.str(hub.ctx, Prefs.ALERT_REGION, "Дніпропетровська область");
        hub.io.execute(() -> {
            try {
                JSONObject o = new JSONObject(WeatherRepo.get("https://ubilling.net.ua/aerialalerts/"));
                JSONObject all = o.getJSONObject("states");
                final java.util.Map<String, Boolean> map = new java.util.HashMap<>();
                java.util.Iterator<String> keys = all.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    JSONObject v = all.optJSONObject(k);
                    if (v != null) map.put(k, v.optBoolean("alertnow", false));
                }
                // optional details: threat type and places, needs a free alerts.in.ua token
                final java.util.Set<String> ty = new java.util.LinkedHashSet<>();
                final java.util.List<String> pl = new java.util.ArrayList<>();
                String token = Prefs.str(hub.ctx, Prefs.ALERTS_TOKEN, "").trim();
                if (!token.isEmpty()) {
                    try {
                        JSONObject a = new JSONObject(WeatherRepo.get("https://api.alerts.in.ua/v1/alerts/active.json?token="
                                + java.net.URLEncoder.encode(token, "UTF-8")));
                        JSONArray arr = a.optJSONArray("alerts");
                        if (arr != null) for (int i = 0; i < arr.length(); i++) {
                            JSONObject x = arr.getJSONObject(i);
                            if (!region.equals(x.optString("location_oblast"))) continue;
                            ty.add(x.optString("alert_type"));
                            if (!"oblast".equals(x.optString("location_type"))) pl.add(x.optString("location_title"));
                        }
                    } catch (Exception ignored) {}
                }
                JSONObject st = all.optJSONObject(region);
                final boolean on = st != null && st.optBoolean("alertnow", false);
                long since = 0;
                if (st != null) {
                    try {
                        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
                        f.setTimeZone(TimeZone.getTimeZone("Europe/Kyiv"));
                        since = f.parse(st.optString("changed")).getTime();
                    } catch (Exception ignored) {}
                }
                final long s = since;
                hub.main.post(() -> {
                    if (on != alert || !alertReady) {
                        if (alertReady) alertChangedAt = SystemClock.uptimeMillis();
                    }
                    alert = on;
                    alertSince = s;
                    states.clear();
                    states.putAll(map);
                    types.clear();
                    types.addAll(ty);
                    places.clear();
                    places.addAll(pl);
                    alertReady = true;
                    alertLoading = false;
                    hub.changed();
                });
            } catch (Exception e) {
                hub.main.post(() -> alertLoading = false);
            }
        });
    }

    /** Names of other regions under alert, short form. */
    java.util.List<String> alertRegions() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, Boolean> en : states.entrySet()) {
            if (Boolean.TRUE.equals(en.getValue())) out.add(en.getKey().replace(" область", "").replace("м. ", ""));
        }
        java.util.Collections.sort(out);
        return out;
    }

    static int typeName(String t) {
        switch (t) {
            case "artillery_shelling": return R.string.at_artillery;
            case "urban_fights": return R.string.at_fights;
            case "chemical": return R.string.at_chemical;
            case "nuclear": return R.string.at_nuclear;
            default: return R.string.at_air;
        }
    }

    // ---------------------------------------------------------------- outages

    static final class Slot {
        int from, to;      // minutes of day
        boolean maybe;
    }

    final List<Slot> today = new ArrayList<>(), tomorrow = new ArrayList<>();
    boolean outageReady, emergency;
    String outageError;
    private long outageFetched;
    private boolean outageLoading;
    final List<String[]> regions = new ArrayList<>();   // {id, name}
    final List<String> groups = new ArrayList<>();

    void refreshOutages(boolean force) {
        if (outageLoading) return;
        long t = SystemClock.elapsedRealtime();
        if (!force && outageFetched != 0 && t - outageFetched < 10 * 60_000L) return;
        outageFetched = t;
        outageLoading = true;
        final String region = Prefs.str(hub.ctx, Prefs.OUTAGE_REGION, "dnipropetrovsk");
        final String group = Prefs.str(hub.ctx, Prefs.OUTAGE_GROUP, "4.1");
        final String lang = hub.ctx.getResources().getConfiguration().getLocales().get(0).getLanguage();
        hub.io.execute(() -> {
            try {
                // index: region names and groups
                final List<String[]> regs = new ArrayList<>();
                final List<String> grps = new ArrayList<>();
                try {
                    JSONObject idx = new JSONObject(WeatherRepo.get(KOLY + "index.json"));
                    JSONArray arr = idx.getJSONArray("regions");
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject r = arr.getJSONObject(i);
                        JSONObject nm = r.optJSONObject("name");
                        String name = nm == null ? r.getString("id") : nm.optString(lang, nm.optString("uk", r.getString("id")));
                        if (name.isEmpty()) name = nm.optString("uk", r.getString("id"));
                        regs.add(new String[]{r.getString("id"), name});
                        if (r.getString("id").equals(region)) {
                            JSONArray g = r.optJSONArray("groups");
                            if (g != null) for (int k = 0; k < g.length(); k++) grps.add(g.getString(k));
                        }
                    }
                } catch (Exception ignored) {}
                JSONObject f = new JSONObject(WeatherRepo.get(KOLY + "regions/" + region + ".json"));
                final boolean em = f.optJSONObject("emergency") != null && f.getJSONObject("emergency").optBoolean("active");
                Calendar kyiv = Calendar.getInstance(TimeZone.getTimeZone("Europe/Kyiv"));
                SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                df.setTimeZone(TimeZone.getTimeZone("Europe/Kyiv"));
                String d0 = df.format(kyiv.getTime());
                kyiv.add(Calendar.DAY_OF_YEAR, 1);
                String d1 = df.format(kyiv.getTime());
                final List<Slot> a = new ArrayList<>(), b = new ArrayList<>();
                JSONArray days = f.optJSONArray("days");
                if (days != null) {
                    for (int i = 0; i < days.length(); i++) {
                        JSONObject day = days.getJSONObject(i);
                        String date = day.optString("date");
                        List<Slot> into = date.equals(d0) ? a : date.equals(d1) ? b : null;
                        if (into == null) continue;
                        JSONArray iv = day.optJSONObject("groups") != null ? day.getJSONObject("groups").optJSONArray(group) : null;
                        if (iv == null) continue;
                        for (int k = 0; k < iv.length(); k++) {
                            JSONObject s = iv.getJSONObject(k);
                            Slot sl = new Slot();
                            sl.from = hm(s.getString("from"));
                            sl.to = hm(s.getString("to"));
                            sl.maybe = "maybe".equals(s.optString("type"));
                            into.add(sl);
                        }
                    }
                }
                hub.main.post(() -> {
                    if (!regs.isEmpty()) { regions.clear(); regions.addAll(regs); }
                    if (!grps.isEmpty()) { groups.clear(); groups.addAll(grps); }
                    today.clear(); today.addAll(a);
                    tomorrow.clear(); tomorrow.addAll(b);
                    emergency = em;
                    outageReady = true;
                    outageError = null;
                    outageLoading = false;
                    hub.changed();
                });
            } catch (Exception e) {
                hub.main.post(() -> { outageLoading = false; outageError = e.getClass().getSimpleName(); hub.changed(); });
            }
        });
    }

    static int hm(String s) {
        String[] p = s.split(":");
        return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
    }

    /** Current Kyiv minute of the day. */
    static int nowMin() {
        Calendar k = Calendar.getInstance(TimeZone.getTimeZone("Europe/Kyiv"));
        return k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
    }

    /** 0 = power on, 1 = off, 2 = maybe off. */
    int state() {
        int m = nowMin();
        for (Slot s : today) if (m >= s.from && m < s.to) return s.maybe ? 2 : 1;
        return 0;
    }

    /** Minutes until the next switch (today or early tomorrow), or -1. */
    int minutesToChange() {
        int m = nowMin();
        int st = state();
        if (st != 0) {
            for (Slot s : today) if (m >= s.from && m < s.to) {
                int end = s.to;
                if (end >= 1440) for (Slot t : tomorrow) if (t.from == 0) end = 1440 + t.to;
                return end - m;
            }
        }
        for (Slot s : today) if (s.from > m) return s.from - m;
        for (Slot s : tomorrow) return 1440 - m + s.from;
        return -1;
    }

    // ---------------------------------------------------------------- NBU rates

    float usd, eur;
    boolean ratesReady;
    private long ratesFetched;

    void refreshRates() {
        long t = SystemClock.elapsedRealtime();
        if (ratesFetched != 0 && t - ratesFetched < 3 * 3600_000L) return;
        ratesFetched = t;
        hub.io.execute(() -> {
            try {
                JSONArray a = new JSONArray(WeatherRepo.get("https://bank.gov.ua/NBUStatService/v1/statdirectory/exchange?json"));
                float u = 0, e = 0;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    if ("USD".equals(o.optString("cc"))) u = (float) o.getDouble("rate");
                    if ("EUR".equals(o.optString("cc"))) e = (float) o.getDouble("rate");
                }
                final float fu = u, fe = e;
                hub.main.post(() -> { usd = fu; eur = fe; ratesReady = fu > 0; hub.changed(); });
            } catch (Exception ignored) {
                ratesFetched = 0;
            }
        });
    }

    // ---------------------------------------------------------------- air quality

    int aqi = -1;
    float pm25;
    private long aqFetched;

    void refreshAir() {
        String lat = Prefs.str(hub.ctx, Prefs.LAT, ""), lon = Prefs.str(hub.ctx, Prefs.LON, "");
        if (lat.isEmpty()) return;
        long t = SystemClock.elapsedRealtime();
        if (aqFetched != 0 && t - aqFetched < 60 * 60_000L) return;
        aqFetched = t;
        hub.io.execute(() -> {
            try {
                JSONObject o = new JSONObject(WeatherRepo.get("https://air-quality-api.open-meteo.com/v1/air-quality?latitude="
                        + lat + "&longitude=" + lon + "&current=european_aqi,pm2_5"));
                JSONObject c = o.getJSONObject("current");
                final int a = c.optInt("european_aqi", -1);
                final float pm = (float) c.optDouble("pm2_5", 0);
                hub.main.post(() -> { aqi = a; pm25 = pm; hub.changed(); });
            } catch (Exception ignored) {
                aqFetched = 0;
            }
        });
    }

    static int aqiName(int a) {
        if (a < 0) return R.string.aq_unknown;
        if (a <= 20) return R.string.aq_good;
        if (a <= 40) return R.string.aq_fair;
        if (a <= 60) return R.string.aq_moderate;
        if (a <= 80) return R.string.aq_poor;
        return R.string.aq_bad;
    }

    static int aqiColor(int a) {
        if (a <= 20) return 0xFF50D890;
        if (a <= 40) return 0xFFB6E35A;
        if (a <= 60) return 0xFFFFC64A;
        if (a <= 80) return 0xFFFF8A4A;
        return 0xFFFF5A5A;
    }

    /** Called on every redraw tick; each source keeps its own pace. */
    void tick() {
        refreshAlerts();
        if (Prefs.bool(hub.ctx, Prefs.OUTAGES, true)) refreshOutages(false);
        refreshRates();
        refreshAir();
    }
}
