package io.github.vkardin.klokko;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Weather page: full details, big and sky. */
final class WeatherFaces {

    static List<Face> faces() {
        List<Face> l = new ArrayList<>();
        l.add(new Full());
        l.add(new Big());
        l.add(new Sky());
        return l;
    }

    static boolean empty(Canvas c, RectF r, Env e) {
        WeatherRepo w = e.hub.weather;
        if (w.configured() && w.ready) return false;
        if (w.configured()) w.refresh(false);
        Widgets.hint(c, r, e.str(w.configured() ? R.string.loading : R.string.hint_weather), e);
        return true;
    }

    static String deg(float v) { return Math.round(v) + "°"; }

    static String dayName(Env e, int dow) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.DAY_OF_WEEK, dow);
        return Env.cap(android.text.format.DateFormat.format("EEE", c).toString());
    }

    /** Sky colours for the current weather and time of day. */
    static int[] sky(WeatherRepo w, Env e) {
        if (e.p.night) return new int[]{0xFF120606, 0xFF000000};
        int k = WeatherRepo.kind(w.code, w.day);
        if (!w.day) return new int[]{0xFF141A3A, 0xFF05060E};
        switch (k) {
            case 0: return new int[]{0xFF2F7BD8, 0xFF0E2A52};
            case 1: return new int[]{0xFF4A78B0, 0xFF16263F};
            case 4: case 6: return new int[]{0xFF34404F, 0xFF0D1117};
            case 5: return new int[]{0xFF6B7C93, 0xFF1A2230};
            case 3: return new int[]{0xFF59616B, 0xFF1A1D21};
            default: return new int[]{0xFF3F5068, 0xFF121821};
        }
    }

    // ------------------------------------------------------------------ full: everything

    static final class Full extends Face {
        Full() { super("wx_full", R.string.wx_full); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            if (empty(c, r, e)) return;
            WeatherRepo w = e.hub.weather;
            Palette p = e.p;
            boolean wide = r.width() > r.height();
            float s = Math.min(r.width(), r.height());
            RectF left = new RectF(r), right = new RectF(r);
            if (wide) { left.right = r.left + r.width() * 0.42f; right.left = left.right + r.width() * 0.04f; }
            else { left.bottom = r.top + r.height() * 0.42f; right.top = left.bottom + s * 0.04f; }
            // now
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), s * 0.045f, p.a1);
            t.setLetterSpacing(0.1f);
            c.drawText((Prefs.str(e.ctx, Prefs.CITY, "") + " · " + e.hh() + ":" + e.mm()).toUpperCase(), left.left, left.top + s * 0.05f, t);
            TextPaint big = Draw.text(Fonts.get(e.ctx, Fonts.LIGHT), s * 0.3f, p.fg);
            float cap = Draw.capHeight(big);
            float ty = left.top + s * 0.1f + cap;
            c.drawText(deg(w.temp), left.left - s * 0.01f, ty, big);
            float tw = big.measureText(deg(w.temp));
            Draw.weather(c, WeatherRepo.kind(w.code, w.day), Math.min(left.right - s * 0.1f, left.left + tw + s * 0.14f),
                    ty - cap * 0.55f, s * 0.2f, p);
            TextPaint d = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), s * 0.06f, p.fg);
            c.drawText(Draw.ellipsize(d, e.str(WeatherRepo.describe(w.code)), left.width()), left.left, ty + s * 0.09f, d);
            TextPaint sm = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.045f, p.fgDim);
            c.drawText("↑" + deg(w.high) + "  ↓" + deg(w.low) + "  ·  " + e.str(R.string.feels) + " " + deg(w.feels), left.left, ty + s * 0.16f, sm);
            // detail grid
            String[][] cells = {
                    {e.str(R.string.wx_wind), Math.round(w.wind) + " " + e.str(R.string.unit_kmh)},
                    {e.str(R.string.wx_humidity), w.humidity + "%"},
                    {e.str(R.string.wx_rain), Math.round(w.rainChance) + "%"},
                    {e.str(R.string.wx_uv), String.valueOf(Math.round(w.uv))},
                    {e.str(R.string.wx_pressure), Math.round(w.pressure * 0.750062f) + " " + e.str(R.string.unit_mmhg)},
                    {"AQI", e.hub.ua.aqi >= 0 ? e.hub.ua.aqi + " · " + e.str(UaRepo.aqiName(e.hub.ua.aqi)) : "—"}};
            int[] st = Astro.sunTimes(e.ctx, e.now);
            float gy = wide ? ty + s * 0.26f : ty + s * 0.24f;
            float cw = left.width() / 2, chh = s * 0.11f;
            for (int i = 0; i < cells.length; i++) {
                float x = left.left + (i % 2) * cw, y = gy + (i / 2) * chh;
                if (!wide && y > left.bottom) break;
                TextPaint a = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.036f, p.fgDim);
                c.drawText(cells[i][0], x, y, a);
                TextPaint b = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), s * 0.046f, p.fg);
                c.drawText(Draw.ellipsize(b, cells[i][1], cw - s * 0.02f), x, y + s * 0.052f, b);
            }
            if (st != null && wide) {
                float y = gy + 3 * chh + s * 0.02f;
                if (y < left.bottom) {
                    Draw.sunIcon(c, left.left + s * 0.025f, y - s * 0.013f, s * 0.06f, p.night ? p.fg : 0xFFFFC85A);
                    c.drawText(Astro.hm(e, st[0]) + "   →   " + Astro.hm(e, st[1]), left.left + s * 0.07f, y, sm);
                }
            }
            // hourly
            float hy = right.top + s * 0.02f;
            int n = Math.min(w.hourly.size(), wide ? 8 : 6);
            float hw = right.width() / Math.max(1, n);
            TextPaint hp = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.038f, p.fgDim);
            hp.setTextAlign(Paint.Align.CENTER);
            TextPaint tp = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), s * 0.045f, p.fg);
            tp.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < n; i++) {
                float[] h = w.hourly.get(i);
                float cx = right.left + hw * (i + 0.5f);
                c.drawText(Widgets.Weather.hourLabel(e, (int) h[0]), cx, hy + s * 0.04f, hp);
                int hh = (int) h[0];
                Draw.weather(c, WeatherRepo.kind((int) h[2], hh >= 7 && hh < 20), cx, hy + s * 0.1f, s * 0.08f, p);
                c.drawText(deg(h[1]), cx, hy + s * 0.18f, tp);
                if (h.length > 3 && h[3] >= 20) {
                    TextPaint rp = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.03f, p.night ? p.fgDim : 0xFF7CC4FF);
                    rp.setTextAlign(Paint.Align.CENTER);
                    c.drawText(Math.round(h[3]) + "%", cx, hy + s * 0.225f, rp);
                }
            }
            // daily
            float dy = hy + s * 0.29f;
            c.drawLine(right.left, dy - s * 0.03f, right.right, dy - s * 0.03f, Draw.stroke(p.fgFaint, 1 * e.dp));
            float minT = 999, maxT = -999;
            for (float[] dd : w.daily) { minT = Math.min(minT, dd[2]); maxT = Math.max(maxT, dd[1]); }
            float rowH = Math.min(s * 0.11f, (right.bottom - dy) / Math.max(1, w.daily.size()));
            for (int i = 0; i < w.daily.size(); i++) {
                float[] dd = w.daily.get(i);
                float y = dy + rowH * i + rowH * 0.6f;
                if (y > right.bottom) break;
                TextPaint a = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), s * 0.045f, p.fg);
                c.drawText(dayName(e, (int) dd[0]), right.left, y, a);
                Draw.weather(c, WeatherRepo.kind((int) dd[3], true), right.left + right.width() * 0.22f, y - s * 0.015f, s * 0.065f, p);
                a.setColor(p.fgDim);
                a.setTextAlign(Paint.Align.RIGHT);
                float bx0 = right.left + right.width() * 0.42f, bx1 = right.right - right.width() * 0.14f;
                c.drawText(deg(dd[2]), bx0 - s * 0.015f, y, a);
                a.setColor(p.fg);
                a.setTextAlign(Paint.Align.LEFT);
                c.drawText(deg(dd[1]), bx1 + s * 0.015f, y, a);
                float span = Math.max(1, maxT - minT);
                float bh = Math.max(5 * e.dp, s * 0.016f), by = y - s * 0.015f - bh / 2;
                Draw.tmp.set(bx0, by, bx1, by + bh);
                c.drawRoundRect(Draw.tmp, bh / 2, bh / 2, Draw.fill(p.fgFaint));
                float a0 = bx0 + (bx1 - bx0) * (dd[2] - minT) / span, a1 = bx0 + (bx1 - bx0) * (dd[1] - minT) / span;
                Paint g = Draw.fill(p.a1);
                if (!p.night) g.setShader(new LinearGradient(a0, 0, a1, 0, 0xFF7CC4FF, 0xFFFFB25B, Shader.TileMode.CLAMP));
                Draw.tmp.set(a0, by, Math.max(a0 + bh, a1), by + bh);
                c.drawRoundRect(Draw.tmp, bh / 2, bh / 2, g);
                g.setShader(null);
            }
        }
    }

    // ------------------------------------------------------------------ big

    static final class Big extends Face {
        Big() { super("wx_big", R.string.wx_big); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            if (empty(c, r, e)) return;
            WeatherRepo w = e.hub.weather;
            Palette p = e.p;
            float s = Math.min(r.width(), r.height());
            boolean wide = r.width() > r.height();
            float icx = wide ? r.left + r.width() * 0.25f : r.centerX();
            float icy = wide ? r.centerY() : r.top + r.height() * 0.25f;
            Draw.weather(c, WeatherRepo.kind(w.code, w.day), icx, icy, s * 0.62f, p);
            float tx = wide ? r.left + r.width() * 0.52f : r.left + r.width() * 0.1f;
            float top = wide ? r.centerY() - s * 0.3f : r.top + r.height() * 0.5f;
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.THIN), s * 0.42f, p.fg);
            float cap = Draw.capHeight(t);
            c.drawText(deg(w.temp), tx - s * 0.02f, top + cap, t);
            TextPaint d = Draw.text(Fonts.get(e.ctx, Fonts.WIDE_BOLD), s * 0.065f, p.fg);
            Draw.fitWidth(d, e.str(WeatherRepo.describe(w.code)), r.right - tx, s * 0.065f);
            c.drawText(e.str(WeatherRepo.describe(w.code)), tx, top + cap + s * 0.13f, d);
            TextPaint sm = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.05f, p.fgDim);
            c.drawText("↑" + deg(w.high) + "  ↓" + deg(w.low) + "  ·  " + Prefs.str(e.ctx, Prefs.CITY, ""), tx, top + cap + s * 0.22f, sm);
            c.drawText(e.hh() + ":" + e.mm() + "  ·  " + e.dateShort(), tx, top + cap + s * 0.3f, sm);
        }
    }

    // ------------------------------------------------------------------ sky: colour of the weather

    static final class Sky extends Face {
        Sky() { super("wx_sky", R.string.wx_sky); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            if (empty(c, r, e)) return;
            WeatherRepo w = e.hub.weather;
            Palette p = e.p;
            int[] g = sky(w, e);
            RectF full = new RectF(0, 0, r.right + r.left, r.bottom + r.top);
            Paint f = Draw.fill(g[0]);
            f.setShader(new LinearGradient(0, full.top, 0, full.bottom, g[0], g[1], Shader.TileMode.CLAMP));
            c.drawRect(full, f);
            f.setShader(null);
            float s = Math.min(r.width(), r.height());
            Draw.weather(c, WeatherRepo.kind(w.code, w.day), r.right - s * 0.25f, r.top + s * 0.25f, s * 0.42f, p);
            int fg = p.night ? p.fg : 0xFFFFFFFF;
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.SEMIBOLD), s * 0.2f, fg);
            c.drawText(e.hh() + ":" + e.mm(), r.left, r.top + Draw.capHeight(t), t);
            TextPaint b = Draw.text(Fonts.get(e.ctx, Fonts.LIGHT), s * 0.32f, fg);
            float cap = Draw.capHeight(b);
            c.drawText(deg(w.temp), r.left - s * 0.01f, r.bottom - s * 0.14f, b);
            TextPaint d = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), s * 0.055f, Palette.alpha(fg, 0.9f));
            c.drawText(e.str(WeatherRepo.describe(w.code)) + "  ·  " + Prefs.str(e.ctx, Prefs.CITY, ""), r.left, r.bottom - s * 0.04f, d);
            d.setTextAlign(Paint.Align.RIGHT);
            c.drawText(e.str(R.string.feels) + " " + deg(w.feels) + "  ·  ↑" + deg(w.high) + " ↓" + deg(w.low), r.right, r.bottom - s * 0.04f, d);
        }
    }

    private WeatherFaces() {}
}
