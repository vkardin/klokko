package io.github.vkardin.klokko;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/**
 * Clock faces people put together themselves: a font, a colour and a layout, plus the date, seconds
 * and an info line. Each face keeps its settings under its own keys, face_&lt;id&gt;_*.
 */
final class Custom {
    static final int MAX = 6;

    static final String[] FONTS = {"bebas", "black", "semibold", "light", "thin", "serif", "italic", "mono", "wide", "widelight", "text"};
    static final String[] COLORS = {"grad", "accent", "duo", "white", "hue"};
    static final String[] LAYOUTS = {"center", "stack", "corner", "side"};

    static String key(String id, String what) { return "face_" + id + "_" + what; }

    static String font(String f) {
        switch (f) {
            case "black": return Fonts.BLACK;
            case "semibold": return Fonts.SEMIBOLD;
            case "light": return Fonts.LIGHT;
            case "thin": return Fonts.THIN;
            case "serif": return Fonts.SERIF;
            case "italic": return Fonts.SERIF_ITALIC;
            case "mono": return Fonts.MONO;
            case "wide": return Fonts.WIDE_BOLD;
            case "widelight": return Fonts.WIDE_LIGHT;
            case "text": return Fonts.TEXT_BOLD;
            default: return Fonts.BEBAS;
        }
    }

    /** All slots; only the ones listed in Prefs.CUSTOM_FACES are shown. */
    static List<Face> all() {
        List<Face> l = new ArrayList<>();
        for (int i = 1; i <= MAX; i++) l.add(new MyFace("my" + i, i));
        return l;
    }

    static List<String> ids(Context c) {
        return Prefs.list(c, Prefs.CUSTOM_FACES, "");
    }

    /** Makes a new face with pleasant defaults and puts it on screen. Returns its id, or null if all slots are taken. */
    static String create(Context c) {
        List<String> ids = ids(c);
        String id = null;
        for (int i = 1; i <= MAX; i++) if (!ids.contains("my" + i)) { id = "my" + i; break; }
        if (id == null) return null;
        int n = ids.size();
        String[] fonts = {"bebas", "thin", "serif", "wide", "mono", "black"};
        String[] layouts = {"center", "corner", "stack", "side", "center", "corner"};
        android.content.SharedPreferences.Editor ed = Prefs.get(c).edit()
                .putString(key(id, "font"), fonts[n % fonts.length])
                .putString(key(id, "color"), n % 2 == 0 ? "grad" : "duo")
                .putString(key(id, "layout"), layouts[n % layouts.length])
                .putInt(key(id, "size"), 90)
                .putInt(key(id, "hue"), 200)
                .putBoolean(key(id, "date"), true)
                .putBoolean(key(id, "sec"), false)
                .putBoolean(key(id, "info"), true);
        ids.add(id);
        ed.putString(Prefs.CUSTOM_FACES, String.join(",", ids));
        String clocks = Prefs.str(c, Prefs.CLOCKS, null);
        if (clocks != null && !clocks.isEmpty()) ed.putString(Prefs.CLOCKS, clocks + "," + id);
        ed.putString(Prefs.CLOCK_CURRENT, id);
        ed.apply();
        return id;
    }

    static void delete(Context c, String id) {
        List<String> ids = ids(c);
        ids.remove(id);
        android.content.SharedPreferences.Editor ed = Prefs.get(c).edit().putString(Prefs.CUSTOM_FACES, String.join(",", ids));
        for (String k : new String[]{"font", "color", "layout", "size", "hue", "date", "sec", "info"}) ed.remove(key(id, k));
        List<String> clocks = Prefs.list(c, Prefs.CLOCKS, "");
        if (clocks.remove(id) && !clocks.isEmpty()) ed.putString(Prefs.CLOCKS, String.join(",", clocks));
        if (id.equals(Prefs.str(c, Prefs.CLOCK_CURRENT, ""))) ed.remove(Prefs.CLOCK_CURRENT);
        ed.apply();
    }

    static final class MyFace extends Face {
        final int number;

        MyFace(String id, int number) {
            super(id, R.string.f_custom);
            this.number = number;
        }

        @Override String label(Context c) { return c.getString(R.string.f_custom_n, number); }

        private boolean sec(Env e) { return e.seconds && Prefs.bool(e.ctx, key(id, "sec"), false); }

        @Override long tick(Env e) { return sec(e) ? TICK_SECOND : TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Context x = e.ctx;
            Palette p = e.p;
            String font = font(Prefs.str(x, key(id, "font"), "bebas"));
            String color = Prefs.str(x, key(id, "color"), "grad");
            String layout = Prefs.str(x, key(id, "layout"), "center");
            float k = Math.max(0.4f, Math.min(1f, Prefs.integer(x, key(id, "size"), 90) / 100f));
            boolean date = Prefs.bool(x, key(id, "date"), true);
            boolean sec = sec(e);
            boolean info = Prefs.bool(x, key(id, "info"), true);
            int hueCol = android.graphics.Color.HSVToColor(new float[]{Prefs.integer(x, key(id, "hue"), 200), 0.55f, 1f});
            int main = "white".equals(color) ? p.fg : "hue".equals(color) && !p.night ? hueCol : p.a1;
            boolean wide = b.width() > b.height();
            TextPaint t = Draw.text(Fonts.get(x, font), 10, main);
            String hh = e.hh(), mm = e.mm();
            String dateLine = e.weekday() + ", " + e.dateLong() + (e.is24 ? "" : "  " + e.ampm());
            String below = info ? Clocks.lineBelow(e) : null;
            TextPaint small = Draw.text(Fonts.get(x, Fonts.TEXT_MEDIUM), 12 * e.dp, p.fgDim);

            switch (layout) {
                case "stack": {
                    // hours over minutes, big, with the date to the side or below
                    float lineH = (wide ? b.height() * 0.4f : b.height() * 0.22f) * k;
                    Draw.fit(t, "00", (wide ? b.width() * 0.42f : b.width() * 0.75f) * k, lineH);
                    float cap = Draw.capHeight(t);
                    float gap = cap * 0.16f;
                    float blockH = cap * 2 + gap;
                    float tw = Math.max(t.measureText(hh), t.measureText(mm));
                    float cx = wide && (date || below != null) ? b.left + b.width() * 0.36f : b.centerX();
                    float top = b.centerY() - blockH / 2;
                    t.setTextAlign(Paint.Align.CENTER);
                    paint(t, color, p, hueCol, cx - tw / 2, top, cx + tw / 2, top + blockH, 0, 0);
                    c.drawText(hh, cx, top + cap, t);
                    paint(t, color, p, hueCol, cx - tw / 2, top, cx + tw / 2, top + blockH, 1, 0);
                    c.drawText(mm, cx, top + blockH, t);
                    small.setTextSize(Math.max(12 * e.dp, cap * 0.16f));
                    if (wide && (date || below != null)) {
                        float sx = cx + tw / 2 + b.width() * 0.06f, sw = b.right - sx;
                        float sy = b.centerY() - (date && below != null ? small.getTextSize() * 0.4f : -small.getTextSize() * 0.35f);
                        if (date) { small.setColor(p.a1); c.drawText(Draw.ellipsize(small, dateLine, sw), sx, sy, small); sy += small.getTextSize() * 1.6f; }
                        small.setColor(p.fgDim);
                        if (below != null) c.drawText(Draw.ellipsize(small, below, sw), sx, sy, small);
                        if (sec) c.drawText(":" + Env.two(e.second()), sx, sy + small.getTextSize() * 1.6f, small);
                    } else {
                        small.setTextAlign(Paint.Align.CENTER);
                        float sy = top + blockH + small.getTextSize() * 2.2f;
                        String l = (date ? dateLine : "") + (sec ? (date ? "  ·  " : "") + ":" + Env.two(e.second()) : "");
                        if (!l.isEmpty()) { c.drawText(Draw.ellipsize(small, l, b.width()), b.centerX(), sy, small); sy += small.getTextSize() * 1.6f; }
                        if (below != null) c.drawText(Draw.ellipsize(small, below, b.width()), b.centerX(), sy, small);
                    }
                    break;
                }
                case "corner": {
                    // lock-screen style: big time at the bottom left, the date above it
                    String s = hh + ":" + mm;
                    Draw.fit(t, s, b.width() * (wide ? 0.62f : 0.9f) * k, b.height() * (wide ? 0.5f : 0.24f) * k);
                    float cap = Draw.capHeight(t);
                    float tw = t.measureText(s);
                    float base = b.bottom - b.height() * 0.06f;
                    float x0 = b.left + b.width() * 0.03f;
                    paint(t, color, p, hueCol, x0, base - cap, x0 + tw, base, 2, x0 + t.measureText(hh) + t.measureText(":") / 2);
                    c.drawText(s, x0, base, t);
                    small.setTextSize(Math.max(13 * e.dp, cap * 0.17f));
                    float y = base - cap - small.getTextSize() * 1.2f;
                    if (below != null) { c.drawText(Draw.ellipsize(small, below, b.width() * 0.9f), x0 + cap * 0.03f, y, small); y -= small.getTextSize() * 1.5f; }
                    if (date) {
                        small.setColor(p.a1);
                        small.setTypeface(Fonts.get(x, Fonts.TEXT_BOLD));
                        c.drawText(Draw.ellipsize(small, dateLine, b.width() * 0.9f), x0 + cap * 0.03f, y, small);
                    }
                    if (sec) {
                        TextPaint st = Draw.text(Fonts.get(x, font), cap * 0.34f, p.fgDim);
                        c.drawText(Env.two(e.second()), x0 + tw + cap * 0.08f, base, st);
                    }
                    Status.corner(c, b, Status.BATTERY, e);
                    break;
                }
                case "side": {
                    // time on the left, the full info column on the right
                    String s = hh + ":" + mm;
                    boolean col = wide;
                    float area = col ? b.width() * 0.56f : b.width() * 0.9f;
                    Draw.fit(t, s, area * k, (col ? b.height() * 0.45f : b.height() * 0.25f) * k);
                    float cap = Draw.capHeight(t);
                    float tw = t.measureText(s);
                    float x0 = col ? b.left + (area - tw) / 2 : b.centerX() - tw / 2;
                    float base = col ? b.centerY() + cap / 2 : b.top + b.height() * 0.38f + cap / 2;
                    paint(t, color, p, hueCol, x0, base - cap, x0 + tw, base, 2, x0 + t.measureText(hh) + t.measureText(":") / 2);
                    c.drawText(s, x0, base, t);
                    if (sec) {
                        TextPaint st = Draw.text(Fonts.get(x, font), cap * 0.3f, p.fgDim);
                        st.setTextAlign(Paint.Align.RIGHT);
                        c.drawText(Env.two(e.second()), x0 + tw, base + st.getTextSize() * 1.25f, st);
                    }
                    RectF ir = col ? new RectF(b.left + area + b.width() * 0.05f, b.top + b.height() * 0.2f, b.right, b.bottom - b.height() * 0.2f)
                            : new RectF(b.left + b.width() * 0.12f, base + b.height() * 0.08f, b.right - b.width() * 0.08f, b.bottom);
                    if (date || info) Clocks.info(c, ir, e);
                    break;
                }
                default: {
                    String s = hh + ":" + mm;
                    Draw.fit(t, s, b.width() * (wide ? 0.82f : 0.9f) * k, b.height() * (wide ? 0.52f : 0.26f) * k);
                    float cap = Draw.capHeight(t);
                    float tw = t.measureText(s);
                    float x0 = b.centerX() - tw / 2;
                    float base = b.centerY() + cap / 2;
                    paint(t, color, p, hueCol, x0, base - cap, x0 + tw, base, 2, x0 + t.measureText(hh) + t.measureText(":") / 2);
                    c.drawText(s, x0, base, t);
                    small.setTextSize(Math.max(13 * e.dp, cap * 0.14f));
                    small.setTextAlign(Paint.Align.CENTER);
                    if (date) {
                        small.setColor(p.a1);
                        small.setLetterSpacing(0.06f);
                        c.drawText(Draw.ellipsize(small, dateLine.toUpperCase(), b.width() * 0.9f), b.centerX(), base - cap - small.getTextSize() * 1.3f, small);
                        small.setLetterSpacing(0);
                        small.setColor(p.fgDim);
                    }
                    float y = base + small.getTextSize() * 2.2f;
                    if (sec) {
                        TextPaint st = Draw.text(Fonts.get(x, font), cap * 0.3f, p.fgDim);
                        c.drawText(Env.two(e.second()), x0 + tw + cap * 0.06f, base, st);
                    }
                    if (below != null) c.drawText(Draw.ellipsize(small, below, b.width() * 0.85f), b.centerX(), y, small);
                }
            }
        }

        /**
         * Colours the time. part: 0 hours line, 1 minutes line, 2 the whole "hh:mm" in one go.
         * "duo" gives the hours the accent and the minutes plain white, as a gradient with a hard stop.
         */
        private static void paint(TextPaint t, String color, Palette p, int hue, float l, float top, float r, float bottom, int part, float split) {
            t.setShader(null);
            switch (color) {
                case "grad":
                    t.setShader(new LinearGradient(l, top, r, bottom, p.a1, p.a2, Shader.TileMode.CLAMP));
                    break;
                case "duo":
                    if (part == 2) {
                        float mid = Math.max(l + 1, Math.min(r - 1, split));
                        t.setShader(new LinearGradient(l, 0, r, 0, new int[]{p.a1, p.a1, p.fg, p.fg},
                                new float[]{0, Math.max(0, (mid - l) / Math.max(1, r - l) - 0.001f), (mid - l) / Math.max(1, r - l), 1}, Shader.TileMode.CLAMP));
                    } else {
                        t.setColor(part == 0 ? p.a1 : p.fg);
                    }
                    break;
                case "white":
                    t.setColor(p.fg);
                    break;
                case "hue":
                    t.setColor(p.night ? p.fg : hue);
                    break;
                default:
                    t.setColor(p.a1);
            }
        }
    }

    private Custom() {}
}
