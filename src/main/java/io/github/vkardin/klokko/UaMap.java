package io.github.vkardin.klokko;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.RectF;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Simplified map of Ukraine's regions (Natural Earth, public domain), drawn with alert colours. */
final class UaMap {
    static final class Region {
        String id;
        boolean occupied;
        final Path path = new Path();
    }

    private static List<Region> regions;
    private static float mapW = 1000, mapH = 669;
    private static final Path tmp = new Path();
    private static final Matrix m = new Matrix();

    /** Map id -> start of the alert source's region name. */
    static final Map<String, String> NAMES = new LinkedHashMap<>();

    static {
        String[][] n = {{"vinnytsia", "Вінницька"}, {"volyn", "Волинська"}, {"dnipropetrovsk", "Дніпропетровська"},
                {"donetsk", "Донецька"}, {"zhytomyr", "Житомирська"}, {"zakarpattia", "Закарпатська"},
                {"zaporizhzhia", "Запорізька"}, {"ivano-frankivsk", "Івано-Франківська"}, {"kyiv", "Київська"},
                {"kyiv-city", "м. Київ"}, {"kirovohrad", "Кіровоградська"}, {"luhansk", "Луганська"}, {"lviv", "Львівська"},
                {"mykolaiv", "Миколаївська"}, {"odesa", "Одеська"}, {"poltava", "Полтавська"}, {"rivne", "Рівненська"},
                {"sumy", "Сумська"}, {"ternopil", "Тернопільська"}, {"kharkiv", "Харківська"}, {"kherson", "Херсонська"},
                {"khmelnytskyi", "Хмельницька"}, {"cherkasy", "Черкаська"}, {"chernivtsi", "Чернівецька"},
                {"chernihiv", "Чернігівська"}, {"crimea", "Автономна Республіка Крим"}, {"sevastopol", "м. Севастополь"}};
        for (String[] x : n) NAMES.put(x[0], x[1]);
    }

    static synchronized List<Region> load(Context c) {
        if (regions != null) return regions;
        regions = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("ua_map.txt"), "UTF-8"))) {
            String head = r.readLine();
            String[] hw = head.trim().split(" ");
            mapW = Float.parseFloat(hw[0]);
            mapH = Float.parseFloat(hw[1]);
            String line;
            while ((line = r.readLine()) != null) {
                int bar = line.indexOf('|');
                if (bar < 0) continue;
                Region g = new Region();
                g.id = line.substring(0, bar);
                if (g.id.endsWith("*")) { g.occupied = true; g.id = g.id.substring(0, g.id.length() - 1); }
                for (String ring : line.substring(bar + 1).split(";")) {
                    String[] pts = ring.trim().split(" ");
                    for (int i = 0; i < pts.length; i++) {
                        String[] xy = pts[i].split(",");
                        float x = Float.parseFloat(xy[0]), y = Float.parseFloat(xy[1]);
                        if (i == 0) g.path.moveTo(x, y); else g.path.lineTo(x, y);
                    }
                    g.path.close();
                }
                regions.add(g);
            }
        } catch (Exception ignored) {
        }
        return regions;
    }

    static boolean alertFor(UaRepo ua, String id) {
        String prefix = NAMES.get(id);
        if (prefix == null) return false;
        for (Map.Entry<String, Boolean> e : ua.states.entrySet()) {
            if (e.getKey().startsWith(prefix) && Boolean.TRUE.equals(e.getValue())) return true;
        }
        return false;
    }

    /** Fits the map into r and draws it. */
    static void draw(Canvas c, RectF r, Env e) {
        List<Region> list = load(e.ctx);
        if (list.isEmpty()) return;
        float s = Math.min(r.width() / mapW, r.height() / mapH);
        float ox = r.centerX() - mapW * s / 2, oy = r.centerY() - mapH * s / 2;
        m.setScale(s, s);
        m.postTranslate(ox, oy);
        UaRepo ua = e.hub.ua;
        Palette p = e.p;
        String mine = Prefs.str(e.ctx, Prefs.ALERT_REGION, "Дніпропетровська область");
        int red = p.night ? 0xFFB0302A : 0xFFFF453A;
        int calm = p.night ? 0x22FFFFFF : 0x2EFFFFFF;
        Region own = null;
        for (Region g : list) {
            tmp.set(g.path);
            tmp.transform(m);
            boolean on = alertFor(ua, g.id);
            int fill = on ? red : g.occupied ? 0x14FFFFFF : calm;
            c.drawPath(tmp, Draw.fill(fill));
            c.drawPath(tmp, Draw.stroke(0xFF000000, Math.max(1f, 1.2f * e.dp)));
            String n = NAMES.get(g.id);
            if (n != null && mine.startsWith(n)) own = g;
        }
        if (own != null) {
            tmp.set(own.path);
            tmp.transform(m);
            c.drawPath(tmp, Draw.stroke(p.night ? p.fg : 0xFFFFFFFF, 2.2f * e.dp));
        }
    }

    static float aspect() { return mapW / mapH; }

    private UaMap() {}
}
