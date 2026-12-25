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
    /** The old name of the zone: phones with Android 11 and older may not know "Europe/Kyiv" and would take it for GMT. */
    static final TimeZone KYIV = TimeZone.getTimeZone("Europe/Kiev");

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

    boolean alert;             // the whole region is under alert
    final java.util.Map<String, Boolean> states = new java.util.HashMap<>();   // region name -> region-wide alert
    final java.util.Set<String> types = new java.util.LinkedHashSet<>();         // alert types in my region
    final java.util.List<String> places = new java.util.ArrayList<>();          // districts / communities under alert in my region
    long alertSince;           // epoch ms, 0 when unknown
    boolean alertReady;
    long alertChangedAt;       // uptime when the state flipped
    private long alertFetched, alertOkAt;
    private boolean alertLoading;
    /** siren.pp.ua region id -> region name, for districts and communities; loaded once. */
    private volatile java.util.Map<String, String> sirenTree;

    static final String SIREN = "https://siren.pp.ua/api/v3/";
    /** A stale answer must not keep an old alert on screen. */
    private static final long ALERT_STALE = 5 * 60_000L;

    /** One answer from any source. */
    private static final class AlertState {
        final java.util.Map<String, Boolean> map = new java.util.HashMap<>();
        final java.util.Set<String> types = new java.util.LinkedHashSet<>();
        final java.util.List<String> places = new java.util.ArrayList<>();
        boolean on;
        long since;
    }

    void refreshAlerts() {
        if (!Prefs.bool(hub.ctx, Prefs.ALERTS, true) || alertLoading) return;
        long t = SystemClock.elapsedRealtime();
        if (alertReady && alertOkAt != 0 && t - alertOkAt > ALERT_STALE) {
            // no fresh data for minutes: show "loading" instead of an alert that may be long over
            alert = false;
            alertReady = false;
            states.clear();
            types.clear();
            places.clear();
            hub.main.post(hub::changed);   // called while drawing: let the frame finish first
        }
        if (alertFetched != 0 && t - alertFetched < 45_000) return;
        alertFetched = t;
        alertLoading = true;
        final String region = Prefs.str(hub.ctx, Prefs.ALERT_REGION, "Дніпропетровська область");
        final String token = Prefs.str(hub.ctx, Prefs.ALERTS_TOKEN, "").trim();
        final String district = Prefs.str(hub.ctx, Prefs.ALERT_DISTRICT, "");
        final String districtName = Prefs.str(hub.ctx, Prefs.ALERT_DISTRICT_NAME, "");
        hub.io.execute(() -> {
            AlertState st = null;
            // An alert counts when it covers the whole region or a district (only my district, if one is
            // chosen). Community-only alerts, like the shelling of Nikopol or Marhanets that goes on for
            // days, are listed but do not turn the screen red, unless they are in my district.
            if (!token.isEmpty()) {
                try { st = fromAlertsInUa(region, districtName, token); } catch (Exception ignored) {}
            }
            if (st == null) {
                try { st = fromSiren(region, district); } catch (Exception ignored) {}
            }
            if (st == null) {
                try { st = fromUbilling(region); } catch (Exception ignored) {}
            }
            final AlertState s = st;
            hub.main.post(() -> {
                alertLoading = false;
                if (s == null) return;
                if (alertReady && s.on != alert) alertChangedAt = SystemClock.uptimeMillis();
                alert = s.on;
                alertSince = s.since;
                states.clear();
                states.putAll(s.map);
                types.clear();
                types.addAll(s.types);
                places.clear();
                places.addAll(s.places);
                alertReady = true;
                alertOkAt = SystemClock.elapsedRealtime();
                hub.changed();
            });
        });
    }

    /** alerts.in.ua with the user's token: threat types and places. */
    private static AlertState fromAlertsInUa(String region, String district, String token) throws Exception {
        JSONObject a = new JSONObject(WeatherRepo.get("https://api.alerts.in.ua/v1/alerts/active.json?token="
                + java.net.URLEncoder.encode(token, "UTF-8")));
        JSONArray arr = a.getJSONArray("alerts");
        AlertState st = new AlertState();
        for (String o : OBLASTS) st.map.put(o, false);
        java.util.Set<String> partTypes = new java.util.LinkedHashSet<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject x = arr.getJSONObject(i);
            String oblast = x.optString("location_oblast");
            String type = x.optString("location_type");
            boolean whole = "oblast".equals(type);
            if ((whole || "raion".equals(type)) && OBLASTS_SET.contains(oblast)) st.map.put(oblast, true);
            if (!region.equals(oblast)) continue;
            boolean mine = whole
                    || "raion".equals(type) && (district.isEmpty() || district.equals(x.optString("location_title")))
                    || !district.isEmpty() && district.equals(x.optString("location_raion"));
            if (!whole) {
                String title = shortPlace(x.optString("location_title"));
                if (!title.isEmpty() && !st.places.contains(title)) st.places.add(title);
            }
            if (mine) {
                st.on = true;
                st.types.add(x.optString("alert_type"));
                long since = iso(x.optString("started_at"));
                if (since > 0 && (st.since == 0 || since < st.since)) st.since = since;
            } else {
                partTypes.add(x.optString("alert_type"));
            }
        }
        if (!st.on) st.types.addAll(partTypes);
        return st;
    }

    /** siren.pp.ua: public, no key, alerts down to communities. Only "Red" levels count. */
    private AlertState fromSiren(String region, String district) throws Exception {
        java.util.Map<String, String> tree = sirenTree;
        if (tree == null) {
            tree = loadSirenTree();   // without it districts cannot be placed: fail over to the next source
            sirenTree = tree;
        }
        JSONArray arr = new JSONArray(WeatherRepo.get(SIREN + "alerts"));
        AlertState st = new AlertState();
        for (String o : OBLASTS) st.map.put(o, false);
        String regionId = null;
        for (java.util.Map.Entry<String, String> en : SIREN_STATES.entrySet()) if (en.getValue().equals(region)) regionId = en.getKey();
        java.util.Set<String> partTypes = new java.util.LinkedHashSet<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject entry = arr.getJSONObject(i);
            String entryId = entry.optString("regionId");
            JSONArray active = entry.optJSONArray("activeAlerts");
            if (active == null) continue;
            for (int k = 0; k < active.length(); k++) {
                JSONObject al = active.getJSONObject(k);
                if (!red(al)) continue;
                String id = al.optString("regionId");
                String type = sirenType(al.optString("type"));
                String state = SIREN_STATES.get(id);
                if ("State".equals(al.optString("regionType")) && state != null && OBLASTS_SET.contains(state)) {
                    st.map.put(state, true);
                    if (id.equals(regionId)) {
                        st.on = true;
                        st.types.add(type);
                        long since = sirenSince(al);
                        if (since > 0 && (st.since == 0 || since < st.since)) st.since = since;
                    }
                    continue;
                }
                // a district or community alert: which region is it in?
                String owner = tree.get(id);
                if (owner == null) owner = tree.get(entryId);
                if (owner == null) owner = CITY_STATES.get(id);
                // the cities of Kharkiv and Zaporizhzhia have alerts of their own, like a district
                boolean isDistrict = "District".equals(al.optString("regionType")) || CITY_STATES.containsKey(id);
                if (owner != null && isDistrict && OBLASTS_SET.contains(owner)) st.map.put(owner, true);   // shaded on the map
                if (owner == null || !owner.equals(region)) continue;
                boolean mine = isDistrict ? district.isEmpty() || district.equals(id)
                        : !district.isEmpty() && district.equals(DISTRICT_OF.get(id));
                if (mine) {
                    st.on = true;
                    st.types.add(type);
                    long since = sirenSince(al);
                    if (since > 0 && (st.since == 0 || since < st.since)) st.since = since;
                } else {
                    partTypes.add(type);
                }
                String name = isDistrict ? NAMES_BY_ID.get(id) : null;
                if (name == null) name = id.equals(entryId) ? entry.optString("regionName") : null;
                String title = shortPlace(name == null ? "" : name);
                if (!title.isEmpty() && !st.places.contains(title)) st.places.add(title);
            }
        }
        if (!st.on) st.types.addAll(partTypes);
        return st;
    }

    /** Fallback: ubilling.net.ua. It marks a whole region even for one community, so no partial info. */
    private static AlertState fromUbilling(String region) throws Exception {
        JSONObject o = new JSONObject(WeatherRepo.get("https://ubilling.net.ua/aerialalerts/"));
        JSONObject all = o.getJSONObject("states");
        AlertState st = new AlertState();
        java.util.Iterator<String> keys = all.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            JSONObject v = all.optJSONObject(k);
            if (v != null && OBLASTS_SET.contains(k)) st.map.put(k, v.optBoolean("alertnow", false));
        }
        JSONObject mine = all.optJSONObject(region);
        st.on = mine != null && mine.optBoolean("alertnow", false);
        if (st.on) {
            try {
                SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
                f.setTimeZone(KYIV);
                st.since = f.parse(mine.optString("changed")).getTime();
            } catch (Exception ignored) {}
        }
        // for calm regions "changed" is only the cache time, so no "calm for" here
        return st;
    }

    private static final java.util.Map<String, String> NAMES_BY_ID = new java.util.concurrent.ConcurrentHashMap<>();
    /** community id -> its district id */
    private static final java.util.Map<String, String> DISTRICT_OF = new java.util.concurrent.ConcurrentHashMap<>();
    /** region name -> its districts as {id, name} */
    private static final java.util.Map<String, List<String[]>> DISTRICTS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Districts of a region for the settings, {siren id, name}. Blocking, call from a background thread. */
    List<String[]> districts(String region) throws Exception {
        if (sirenTree == null) sirenTree = loadSirenTree();
        List<String[]> d = DISTRICTS.get(region);
        return d == null ? new ArrayList<String[]>() : d;
    }

    /** Fetch alerts on the next tick, after the region or district changed. */
    void refreshAlertsSoon() {
        alertFetched = 0;
    }

    /** Walks the siren.pp.ua region tree: every district and community id -> its region name. */
    private static java.util.Map<String, String> loadSirenTree() throws Exception {
        JSONObject o = new JSONObject(WeatherRepo.get(SIREN + "regions"));
        JSONArray states = o.getJSONArray("states");
        java.util.Map<String, String> out = new java.util.HashMap<>();
        for (int i = 0; i < states.length(); i++) {
            JSONObject s = states.getJSONObject(i);
            String name = SIREN_STATES.get(s.optString("regionId"));
            if (name == null) continue;
            List<String[]> list = new ArrayList<>();
            JSONArray kids = s.optJSONArray("regionChildIds");
            if (kids != null) for (int k = 0; k < kids.length(); k++) {
                JSONObject d = kids.getJSONObject(k);
                if ("District".equals(d.optString("regionType"))) list.add(new String[]{d.optString("regionId"), d.optString("regionName")});
            }
            java.util.Collections.sort(list, (x, y) -> x[1].compareTo(y[1]));
            DISTRICTS.put(name, list);
            walk(kids, name, null, out);
        }
        return out;
    }

    private static void walk(JSONArray kids, String state, String district, java.util.Map<String, String> out) throws Exception {
        if (kids == null) return;
        for (int i = 0; i < kids.length(); i++) {
            JSONObject k = kids.getJSONObject(i);
            String id = k.optString("regionId");
            out.put(id, state);
            NAMES_BY_ID.put(id, k.optString("regionName"));
            String d = district;
            if ("District".equals(k.optString("regionType"))) d = id;
            else if (district != null) DISTRICT_OF.put(id, district);
            walk(k.optJSONArray("regionChildIds"), state, d, out);
        }
    }

    /** siren.pp.ua state ids. Kharkiv and Zaporizhzhia cities have their own ids, see CITY_STATES. */
    static final java.util.Map<String, String> SIREN_STATES = new java.util.HashMap<>();
    static final java.util.Map<String, String> CITY_STATES = new java.util.HashMap<>();
    static final java.util.Set<String> OBLASTS_SET = new java.util.HashSet<>(java.util.Arrays.asList(OBLASTS));
    static {
        String[][] ids = {{"4", "Вінницька область"}, {"8", "Волинська область"}, {"9", "Дніпропетровська область"},
                {"28", "Донецька область"}, {"10", "Житомирська область"}, {"11", "Закарпатська область"},
                {"12", "Запорізька область"}, {"13", "Івано-Франківська область"}, {"14", "Київська область"},
                {"31", "м. Київ"}, {"15", "Кіровоградська область"}, {"16", "Луганська область"},
                {"27", "Львівська область"}, {"17", "Миколаївська область"}, {"18", "Одеська область"},
                {"19", "Полтавська область"}, {"5", "Рівненська область"}, {"20", "Сумська область"},
                {"21", "Тернопільська область"}, {"22", "Харківська область"}, {"23", "Херсонська область"},
                {"3", "Хмельницька область"}, {"24", "Черкаська область"}, {"26", "Чернівецька область"},
                {"25", "Чернігівська область"}};
        for (String[] p : ids) SIREN_STATES.put(p[0], p[1]);
        CITY_STATES.put("1293", "Харківська область");
        CITY_STATES.put("564", "Запорізька область");
        NAMES_BY_ID.put("1293", "м. Харків");
        NAMES_BY_ID.put("564", "м. Запоріжжя");
    }

    private static boolean red(JSONObject al) {
        JSONArray lv = al.optJSONArray("activeAlertLevels");
        if (lv == null || lv.length() == 0) return true;
        for (int i = 0; i < lv.length(); i++) {
            JSONObject l = lv.optJSONObject(i);
            if (l != null && "Red".equals(l.optString("alertLevel"))) return true;
        }
        return false;
    }

    private static long sirenSince(JSONObject al) {
        JSONArray lv = al.optJSONArray("activeAlertLevels");
        long best = 0;
        if (lv != null) for (int i = 0; i < lv.length(); i++) {
            JSONObject l = lv.optJSONObject(i);
            if (l == null) continue;
            long t = iso(l.optString("createdAt"));
            if (t > 0 && (best == 0 || t < best)) best = t;
        }
        return best != 0 ? best : iso(al.optString("lastUpdate"));
    }

    /** "2026-12-03T23:50:42.619496Z" or "...42.000Z" -> epoch ms (UTC), 0 if unreadable. */
    static long iso(String s) {
        if (s == null || s.length() < 19) return 0;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f.parse(s.substring(0, 19)).getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    private static String sirenType(String t) {
        switch (t) {
            case "ARTILLERY": return "artillery_shelling";
            case "URBAN_FIGHTS": return "urban_fights";
            case "CHEMICAL": return "chemical";
            case "NUCLEAR": return "nuclear";
            default: return "air_raid";
        }
    }

    /** "м. Нікополь та Нікопольська територіальна громада" -> "Нікополь". */
    static String shortPlace(String s) {
        if (s == null) return "";
        s = s.trim();
        if (s.startsWith("м. ")) {
            int and = s.indexOf(" та ");
            s = (and > 0 ? s.substring(3, and) : s.substring(3)).trim();
        }
        s = s.replace(" територіальна громада", " громада").replace(" район", " р-н");
        return s;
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
                Calendar kyiv = Calendar.getInstance(KYIV);
                SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                df.setTimeZone(KYIV);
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
        Calendar k = Calendar.getInstance(KYIV);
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
