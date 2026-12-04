package io.github.vkardin.klokko;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Time-synced lyrics from the open LRCLIB database. */
final class Lyrics {
    static final int NONE = 0, LOADING = 1, SYNCED = 2, PLAIN = 3, MISSING = 4;

    private final Hub hub;
    int state = NONE;
    final List<Long> times = new ArrayList<>();
    final List<String> lines = new ArrayList<>();
    private String key;

    private static final Map<String, Object[]> cache = new LinkedHashMap<String, Object[]>(32, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Object[]> e) { return size() > 40; }
    };

    private static final Pattern LINE = Pattern.compile("\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\]");

    Lyrics(Hub hub) { this.hub = hub; }

    void clear() {
        key = null;
        state = NONE;
        times.clear();
        lines.clear();
    }

    /** Index of the line playing at position ms, or -1 before the first line. */
    int index(long pos) {
        if (state != SYNCED) return -1;
        int lo = 0, hi = times.size() - 1, ans = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (times.get(mid) <= pos) { ans = mid; lo = mid + 1; } else hi = mid - 1;
        }
        return ans;
    }

    void load(String title, String artist, String album, long durationMs) {
        if (title == null) { clear(); return; }
        final String t = cleanTitle(title);
        final String a = artist == null ? "" : artist.replaceAll("(?i)\\s*-\\s*topic$", "").trim();
        final String k = (a + "\u0000" + t).toLowerCase();
        if (k.equals(key)) return;
        key = k;
        times.clear();
        lines.clear();
        Object[] cached = cache.get(k);
        if (cached != null) {
            apply(k, (Integer) cached[0], (String) cached[1]);
            return;
        }
        state = LOADING;
        final String al = album == null ? "" : album;
        final long dur = durationMs / 1000;
        hub.io.execute(() -> {
            int st = MISSING;
            String body = null;
            try {
                String base = "https://lrclib.net/api/";
                String q = "track_name=" + enc(t) + "&artist_name=" + enc(a);
                JSONObject found = null;
                try {
                    String url = base + "get?" + q + (al.isEmpty() ? "" : "&album_name=" + enc(al))
                            + (dur > 0 ? "&duration=" + dur : "");
                    found = new JSONObject(WeatherRepo.get(url));
                } catch (Exception ignored) {
                }
                if (found == null || (found.optString("syncedLyrics", "").isEmpty()
                        && found.optString("plainLyrics", "").isEmpty())) {
                    JSONArray arr = new JSONArray(WeatherRepo.get(base + "search?" + q));
                    JSONObject plain = null;
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        if (!o.optString("syncedLyrics", "").isEmpty() && !o.isNull("syncedLyrics")) {
                            if (dur <= 0 || Math.abs(o.optDouble("duration", dur) - dur) < 6) { found = o; break; }
                        }
                        if (plain == null && !o.isNull("plainLyrics") && !o.optString("plainLyrics", "").isEmpty()) plain = o;
                    }
                    if (found == null) found = plain;
                }
                if (found != null) {
                    String synced = found.isNull("syncedLyrics") ? "" : found.optString("syncedLyrics", "");
                    String plain = found.isNull("plainLyrics") ? "" : found.optString("plainLyrics", "");
                    if (!synced.isEmpty()) { st = SYNCED; body = synced; }
                    else if (!plain.isEmpty()) { st = PLAIN; body = plain; }
                }
            } catch (Exception ignored) {
            }
            final int fst = st;
            final String fb = body;
            hub.main.post(() -> {
                synchronized (cache) { cache.put(k, new Object[]{fst, fb}); }
                if (k.equals(key)) {
                    apply(k, fst, fb);
                    hub.changed();
                }
            });
        });
    }

    private void apply(String k, int st, String body) {
        times.clear();
        lines.clear();
        state = st;
        if (body == null) return;
        if (st == SYNCED) {
            for (String raw : body.split("\n")) {
                Matcher m = LINE.matcher(raw);
                List<Long> stamps = new ArrayList<>();
                int end = 0;
                while (m.find()) {
                    long ms = Long.parseLong(m.group(1)) * 60_000 + Long.parseLong(m.group(2)) * 1000;
                    String frac = m.group(3);
                    if (frac != null) {
                        if (frac.length() == 1) ms += Long.parseLong(frac) * 100;
                        else if (frac.length() == 2) ms += Long.parseLong(frac) * 10;
                        else ms += Long.parseLong(frac.substring(0, 3));
                    }
                    stamps.add(ms);
                    end = m.end();
                }
                String text = raw.substring(end).trim();
                for (Long s : stamps) {
                    int at = 0;
                    while (at < times.size() && times.get(at) <= s) at++;
                    times.add(at, s);
                    lines.add(at, text);
                }
            }
            if (lines.isEmpty()) state = MISSING;
        } else {
            for (String raw : body.split("\n")) {
                String s = raw.trim();
                if (!s.isEmpty()) lines.add(s);
            }
        }
    }

    static String cleanTitle(String t) {
        String s = t;
        s = s.replaceAll("(?i)\\s*[\\(\\[](official|lyric|lyrics|audio|video|visualizer|music video|hd|4k|mv)[^\\)\\]]*[\\)\\]]", "");
        s = s.replaceAll("(?i)\\s*-\\s*(remaster(ed)?|\\d{4} remaster(ed)?|radio edit|single version|mono|stereo).*$", "");
        s = s.replaceAll("(?i)\\s*[\\(\\[]\\s*(feat\\.?|ft\\.?|with)\\s[^\\)\\]]*[\\)\\]]", "");
        return s.trim();
    }

    private static String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8"); }
}
