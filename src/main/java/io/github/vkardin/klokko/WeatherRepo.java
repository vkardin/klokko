package io.github.vkardin.klokko;

import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** Weather from Open-Meteo (no account or key needed), refreshed at most every 30 minutes. */
final class WeatherRepo {
    static final String UA = "Klokko/2.2 (+https://github.com/vkardin)";

    private final Hub hub;
    private long fetchedAt;
    private boolean loading;

    boolean ready;
    float temp, feels, high, low, wind;
    int humidity, code;
    boolean day = true;
    final List<float[]> hourly = new ArrayList<>(); // {hour, temp, code, rain%}
    final List<float[]> daily = new ArrayList<>();  // {dayOfWeek, max, min, code, rain%}
    float uv, pressure, rainChance;

    WeatherRepo(Hub hub) { this.hub = hub; }

    boolean configured() {
        return !Prefs.str(hub.ctx, Prefs.LAT, "").isEmpty();
    }

    void refresh(boolean force) {
        if (!configured() || loading) return;
        long now = SystemClock.elapsedRealtime();
        if (!force && ready && now - fetchedAt < 30 * 60_000L) return;
        if (!force && !ready && fetchedAt != 0 && now - fetchedAt < 5 * 60_000L) return;
        loading = true;
        fetchedAt = now;
        final String lat = Prefs.str(hub.ctx, Prefs.LAT, "");
        final String lon = Prefs.str(hub.ctx, Prefs.LON, "");
        final boolean f = "f".equals(Prefs.str(hub.ctx, Prefs.UNITS, "c"));
        hub.io.execute(() -> {
            try {
                String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                        + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,is_day,wind_speed_10m,surface_pressure"
                        + "&hourly=temperature_2m,weather_code,precipitation_probability"
                        + "&daily=temperature_2m_max,temperature_2m_min,weather_code,uv_index_max,precipitation_probability_max"
                        + "&timezone=auto&forecast_days=5" + (f ? "&temperature_unit=fahrenheit" : "");
                JSONObject o = new JSONObject(get(url));
                JSONObject cur = o.getJSONObject("current");
                final float t = (float) cur.getDouble("temperature_2m");
                final float fl = (float) cur.optDouble("apparent_temperature", t);
                final int hum = cur.optInt("relative_humidity_2m");
                final int wc = cur.optInt("weather_code");
                final boolean d = cur.optInt("is_day", 1) == 1;
                final float w = (float) cur.optDouble("wind_speed_10m", 0);
                final float pr = (float) cur.optDouble("surface_pressure", 0);
                JSONObject daily = o.getJSONObject("daily");
                final float hi = (float) daily.getJSONArray("temperature_2m_max").getDouble(0);
                final float lo = (float) daily.getJSONArray("temperature_2m_min").getDouble(0);
                final float uvx = (float) daily.optJSONArray("uv_index_max").optDouble(0, 0);
                final float rc = (float) daily.optJSONArray("precipitation_probability_max").optDouble(0, 0);
                final List<float[]> days = new ArrayList<>();
                JSONArray dt = daily.getJSONArray("time");
                for (int i = 1; i < dt.length(); i++) {
                    java.util.Calendar cal = java.util.Calendar.getInstance();
                    String ds = dt.getString(i);
                    cal.set(Integer.parseInt(ds.substring(0, 4)), Integer.parseInt(ds.substring(5, 7)) - 1, Integer.parseInt(ds.substring(8, 10)));
                    days.add(new float[]{cal.get(java.util.Calendar.DAY_OF_WEEK),
                            (float) daily.getJSONArray("temperature_2m_max").getDouble(i),
                            (float) daily.getJSONArray("temperature_2m_min").getDouble(i),
                            daily.getJSONArray("weather_code").getInt(i),
                            (float) daily.optJSONArray("precipitation_probability_max").optDouble(i, 0)});
                }
                JSONObject h = o.getJSONObject("hourly");
                JSONArray times = h.getJSONArray("time");
                JSONArray temps = h.getJSONArray("temperature_2m");
                JSONArray codes = h.getJSONArray("weather_code");
                JSONArray rains = h.optJSONArray("precipitation_probability");
                String curTime = cur.optString("time", "");
                final List<float[]> hours = new ArrayList<>();
                int start = 0;
                for (int i = 0; i < times.length(); i++) {
                    if (times.getString(i).compareTo(curTime) > 0) { start = i; break; }
                }
                for (int i = start; i < Math.min(times.length(), start + 12); i++) {
                    String ts = times.getString(i);
                    int hour = Integer.parseInt(ts.substring(11, 13));
                    hours.add(new float[]{hour, (float) temps.getDouble(i), codes.getInt(i), rains != null ? (float) rains.optDouble(i, 0) : 0});
                }
                hub.main.post(() -> {
                    temp = t; feels = fl; humidity = hum; code = wc; day = d; wind = w;
                    high = hi; low = lo;
                    uv = uvx; pressure = pr; rainChance = rc;
                    WeatherRepo.this.daily.clear();
                    WeatherRepo.this.daily.addAll(days);
                    hourly.clear();
                    hourly.addAll(hours);
                    ready = true;
                    loading = false;
                    hub.changed();
                });
            } catch (Exception e) {
                hub.main.post(() -> loading = false);
            }
        });
    }

    void invalidate() {
        ready = false;
        fetchedAt = 0;
    }

    /** Icon kind for Draw.weather. */
    static int kind(int code, boolean day) {
        if (code == 0 || code == 1) return day ? 0 : 7;
        if (code == 2) return day ? 1 : 2;
        if (code == 3) return 2;
        if (code == 45 || code == 48) return 3;
        if (code >= 95) return 6;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return 5;
        if (code >= 51) return 4;
        return 2;
    }

    static int describe(int code) {
        if (code == 0) return R.string.w_clear;
        if (code == 1) return R.string.w_mostly_clear;
        if (code == 2) return R.string.w_partly;
        if (code == 3) return R.string.w_overcast;
        if (code == 45 || code == 48) return R.string.w_fog;
        if (code >= 51 && code <= 57) return R.string.w_drizzle;
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return R.string.w_rain;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return R.string.w_snow;
        if (code >= 95) return R.string.w_storm;
        return R.string.w_cloudy;
    }

    static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(10000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "application/json");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new java.io.IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return out.toString("UTF-8");
            }
        } finally {
            c.disconnect();
        }
    }

    static final class Place {
        String name, region;
        double lat, lon;
    }

    /** Blocking city search, call from a background thread. */
    static List<Place> search(String query, Locale locale) throws Exception {
        String lang = locale.getLanguage();
        String url = "https://geocoding-api.open-meteo.com/v1/search?count=8&format=json&language=" + lang
                + "&name=" + URLEncoder.encode(query, "UTF-8");
        JSONObject o = new JSONObject(get(url));
        List<Place> out = new ArrayList<>();
        JSONArray arr = o.optJSONArray("results");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject r = arr.getJSONObject(i);
            Place p = new Place();
            p.name = r.optString("name");
            String admin = r.optString("admin1", "");
            String country = r.optString("country", "");
            p.region = admin.isEmpty() ? country : admin + ", " + country;
            p.lat = r.getDouble("latitude");
            p.lon = r.getDouble("longitude");
            out.add(p);
        }
        return out;
    }

    static int hourNow() { return Calendar.getInstance().get(Calendar.HOUR_OF_DAY); }
}
