package io.github.vkardin.klokko;

import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;

import java.util.List;
import java.util.Random;

/** AMOLED faces: mostly black, only thin light. */
final class Clocks3 {

    static void addTo(List<Face> l) {
        l.add(new Eclipse());
        l.add(new Halo());
        l.add(new Terminal());
        l.add(new Stars());
        l.add(new Pulse());
        l.add(new Columns());
        l.add(new Outline());
        l.add(new Horizon());
    }

    static TextPaint tp(Env e, String f, float s, int c) { return Draw.text(Fonts.get(e.ctx, f), s, c); }

    // ------------------------------------------------------------------ eclipse: black disc with a corona

    static final class Eclipse extends Face {
        Eclipse() { super("eclipse", R.string.f_eclipse); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            float R = Math.min(b.width(), b.height()) * 0.34f;
            float cx = b.centerX(), cy = b.centerY();
            // corona rotates slowly with the minutes
            float rot = (e.hour() * 60 + e.minute()) * 0.25f;
            Paint f = Draw.fill(0xFFFFFFFF);
            f.setShader(new RadialGradient(cx, cy, R * 1.6f,
                    new int[]{Palette.alpha(p.a1, 0f), Palette.alpha(p.a1, p.night ? 0.35f : 0.75f), Palette.alpha(p.a3, 0.18f), 0x00000000},
                    new float[]{0.6f, 0.64f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, R * 1.6f, f);
            f.setShader(null);
            Paint ray = Draw.stroke(Palette.alpha(p.a1, p.night ? 0.25f : 0.45f), R * 0.012f);
            Random rnd = new Random(42);
            for (int i = 0; i < 48; i++) {
                float a = rot + i * 7.5f + rnd.nextFloat() * 4;
                float len = R * (0.08f + rnd.nextFloat() * 0.22f);
                c.drawLine(Draw.px(cx, R * 1.04f, a), Draw.py(cy, R * 1.04f, a), Draw.px(cx, R * 1.04f + len, a), Draw.py(cy, R * 1.04f + len, a), ray);
            }
            c.drawCircle(cx, cy, R, Draw.fill(0xFF000000));
            c.drawCircle(cx, cy, R, Draw.stroke(Palette.alpha(p.a1, 0.9f), R * 0.012f));
            TextPaint t = tp(e, Fonts.THIN, 10, p.fg);
            Draw.fit(t, "00:00", R * 1.5f, R * 0.42f);
            Draw.centered(c, e.hh() + ":" + e.mm(), cx, cy, t);
            TextPaint d = tp(e, Fonts.TEXT_MEDIUM, R * 0.09f, p.fgDim);
            d.setTextAlign(Paint.Align.CENTER);
            d.setLetterSpacing(0.2f);
            c.drawText(e.dateShort().toUpperCase(), cx, cy + R * 0.42f, d);
            d.setLetterSpacing(0);
            d.setTextAlign(Paint.Align.LEFT);
            Status.draw(c, cx, cy - R * 0.36f, R * 0.08f, Status.BOTH, Status.CENTER, p.fgDim, e);
        }
    }

    // ------------------------------------------------------------------ halo: seconds as a travelling light

    static final class Halo extends Face {
        final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        Halo() { super("halo", R.string.f_halo); }

        @Override long tick(Env e) { return e.seconds && (!e.p.night || e.smooth) ? TICK_FRAME : TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            float R = Math.min(b.width(), b.height()) * 0.42f;
            float cx = b.centerX(), cy = b.centerY();
            c.drawCircle(cx, cy, R, Draw.stroke(Palette.alpha(p.fg, 0.07f), R * 0.008f));
            float m = Clocks.minuteAngle(e);
            Draw.tmp.set(cx - R, cy - R, cx + R, cy + R);
            c.drawArc(Draw.tmp, -90, Math.max(0.5f, m), false, Draw.stroke(Palette.alpha(p.a2, 0.55f), R * 0.01f));
            float a = e.seconds ? (System.currentTimeMillis() % 60000) / 60000f * 360f : m;
            float x = Draw.px(cx, R, a), y = Draw.py(cy, R, a);
            glow.setColor(p.a1);
            glow.setMaskFilter(new BlurMaskFilter(R * 0.06f, BlurMaskFilter.Blur.NORMAL));
            c.drawCircle(x, y, R * 0.05f, glow);
            glow.setMaskFilter(null);
            c.drawCircle(x, y, R * 0.018f, Draw.fill(p.night ? p.fg : 0xFFFFFFFF));
            TextPaint t = tp(e, Fonts.LIGHT, 10, p.fg);
            Draw.fit(t, "00:00", R * 1.3f, R * 0.36f);
            Draw.centered(c, e.hh() + ":" + e.mm(), cx, cy - R * 0.04f, t);
            TextPaint d = tp(e, Fonts.TEXT_MEDIUM, R * 0.075f, p.a1);
            d.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.weekday() + ", " + e.dateLong(), cx, cy + R * 0.32f, d);
            d.setTextAlign(Paint.Align.LEFT);
            Status.draw(c, cx, cy + R * 0.5f, R * 0.07f, Status.BATTERY, Status.CENTER, p.fgDim, e);
        }
    }

    // ------------------------------------------------------------------ terminal

    static final class Terminal extends Face {
        Terminal() { super("terminal", R.string.f_terminal); }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            int green = p.night ? p.fg : 0xFF5CFF8A;
            Hub h = e.hub;
            String[] lines = new String[9];
            int n = 0;
            lines[n++] = "$ date";
            lines[n++] = e.weekday() + " " + e.dateLong() + "  " + e.hh() + ":" + e.mm() + (e.seconds ? ":" + Env.two(e.second()) : "");
            lines[n++] = "$ battery";
            lines[n++] = h != null && h.level >= 0 ? h.level + "%" + (h.charging ? "  charging" + (h.watts >= 1 ? " " + Math.round(h.watts) + "W" : "") : "  discharging") : "n/a";
            if (h != null && h.weather.ready) {
                lines[n++] = "$ weather";
                lines[n++] = Math.round(h.weather.temp) + "°  " + e.str(WeatherRepo.describe(h.weather.code));
            }
            EventsRepo.Event ev = h != null ? h.events.next() : null;
            if (ev != null) {
                lines[n++] = "$ next";
                lines[n++] = android.text.format.DateFormat.getTimeFormat(e.ctx).format(new java.util.Date(ev.begin)) + "  " + ev.title;
            }
            lines[n++] = "$ ";
            float size = Math.min(b.height() / (n + 3.5f), b.width() / 34f);
            TextPaint t = tp(e, Fonts.MONO, size, green);
            float big = size * 3.2f;
            TextPaint bt = tp(e, Fonts.MONO, big, green);
            float y = b.top + big;
            c.drawText(e.hh() + ":" + e.mm(), b.left, y, bt);
            y += size * 1.6f;
            for (int i = 0; i < n; i++) {
                boolean cmd = lines[i].startsWith("$");
                t.setColor(cmd ? Palette.alpha(green, 0.55f) : green);
                c.drawText(Draw.ellipsize(t, lines[i], b.width()), b.left, y, t);
                if (i == n - 1 && (!e.seconds || e.second() % 2 == 0)) {
                    float cx = b.left + t.measureText(lines[i]);
                    Draw.tmp.set(cx, y - size * 0.85f, cx + size * 0.6f, y + size * 0.15f);
                    c.drawRect(Draw.tmp, Draw.fill(green));
                }
                y += size * 1.35f;
            }
        }
    }

    // ------------------------------------------------------------------ stars

    static final class Stars extends Face {
        Stars() { super("stars", R.string.f_stars); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            int day = e.now.get(java.util.Calendar.DAY_OF_YEAR);
            Random r = new Random(day * 31L);
            int twinkle = e.minute();
            for (int i = 0; i < 140; i++) {
                float x = b.left + r.nextFloat() * b.width();
                float y = b.top + r.nextFloat() * b.height();
                float s = (0.6f + r.nextFloat() * r.nextFloat() * 1.8f) * e.dp;
                float al = 0.25f + r.nextFloat() * 0.6f;
                if ((i + twinkle) % 7 == 0) al *= 0.35f;
                int col = r.nextFloat() < 0.15f ? p.a1 : p.fg;
                c.drawCircle(x, y, s, Draw.fill(Palette.alpha(col, al * (p.night ? 0.6f : 1f))));
            }
            // constellation line through a few stars, changes every hour
            Random cr = new Random(day * 100L + e.hour());
            Path path = new Path();
            float px0 = b.left + b.width() * (0.55f + cr.nextFloat() * 0.3f), py0 = b.top + b.height() * (0.1f + cr.nextFloat() * 0.2f);
            path.moveTo(px0, py0);
            for (int i = 0; i < 5; i++) {
                float x = b.left + b.width() * (0.5f + cr.nextFloat() * 0.45f);
                float y = b.top + b.height() * (0.08f + cr.nextFloat() * 0.35f);
                path.lineTo(x, y);
                c.drawCircle(x, y, 2.2f * e.dp, Draw.fill(p.fg));
            }
            c.drawPath(path, Draw.stroke(Palette.alpha(p.a1, 0.35f), 1 * e.dp));
            TextPaint t = tp(e, Fonts.THIN, 10, p.fg);
            Draw.fit(t, "00:00", b.width() * 0.5f, b.height() * 0.32f);
            float cap = Draw.capHeight(t);
            c.drawText(e.hh() + ":" + e.mm(), b.left, b.bottom - cap * 0.35f, t);
            TextPaint d = tp(e, Fonts.TEXT_MEDIUM, Math.max(12 * e.dp, cap * 0.14f), p.fgDim);
            c.drawText(e.weekday() + " · " + e.dateLong(), b.left + cap * 0.04f, b.bottom - cap * 1.5f, d);
            Status.draw(c, b.right, b.bottom - cap * 0.35f, d.getTextSize(), Status.BOTH, Status.RIGHT, p.fgDim, e);
        }
    }

    // ------------------------------------------------------------------ pulse line

    static final class Pulse extends Face {
        Pulse() { super("pulse", R.string.f_pulse); }

        @Override long tick(Env e) { return e.p.night && !e.smooth ? TICK_SECOND : TICK_FRAME; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            float mid = b.top + b.height() * 0.62f;
            float amp = b.height() * 0.12f;
            Path path = new Path();
            path.moveTo(b.left, mid);
            float period = b.width() / 3f;
            float head = b.left + b.width() * ((System.currentTimeMillis() % 60000) / 60000f);
            for (float x = b.left; x <= head; x += 2 * e.dp) {
                float ph = ((x - b.left) % period) / period;
                float y = mid;
                if (ph > 0.42f && ph < 0.46f) y = mid - amp * 0.2f;
                else if (ph >= 0.46f && ph < 0.5f) y = mid + amp * 0.35f;
                else if (ph >= 0.5f && ph < 0.54f) y = mid - amp;
                else if (ph >= 0.54f && ph < 0.58f) y = mid + amp * 0.5f;
                else if (ph >= 0.66f && ph < 0.74f) y = mid - amp * 0.18f * (float) Math.sin((ph - 0.66f) / 0.08f * Math.PI);
                path.lineTo(x, y);
            }
            Paint st = Draw.stroke(p.a1, 2.2f * e.dp);
            st.setShader(new android.graphics.LinearGradient(head - b.width() * 0.6f, 0, head, 0,
                    Palette.alpha(p.a1, 0f), p.a1, Shader.TileMode.CLAMP));
            c.drawPath(path, st);
            st.setShader(null);
            c.drawCircle(head, mid, 4 * e.dp, Draw.fill(p.night ? p.fg : 0xFFFFFFFF));
            c.drawLine(b.left, mid, b.right, mid, Draw.stroke(Palette.alpha(p.fg, 0.05f), 1 * e.dp));
            TextPaint t = tp(e, Fonts.SEMIBOLD, 10, p.fg);
            Draw.fit(t, "00:00", b.width() * 0.42f, b.height() * 0.3f);
            float cap = Draw.capHeight(t);
            c.drawText(e.hh() + ":" + e.mm(), b.left, b.top + cap, t);
            TextPaint d = tp(e, Fonts.TEXT_MEDIUM, Math.max(12 * e.dp, cap * 0.16f), p.fgDim);
            d.setTextAlign(Paint.Align.RIGHT);
            c.drawText(e.dateShort(), b.right, b.top + d.getTextSize(), d);
            d.setTextAlign(Paint.Align.LEFT);
            Status.draw(c, b.right, b.top + d.getTextSize() * 2.6f, d.getTextSize(), Status.BOTH, Status.RIGHT, p.fgDim, e);
        }
    }

    // ------------------------------------------------------------------ columns: hours and minutes as bars

    static final class Columns extends Face {
        Columns() { super("columns", R.string.f_columns); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            int h = e.hour(), m = e.minute();
            float[] vals = {h / 23f, m / 59f, (e.now.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7 / 6f};
            String[] labels = {e.hh(), e.mm(), android.text.format.DateFormat.format("EEE", e.now).toString()};
            int[] cols = {p.a1, p.a2, p.a3};
            float colW = Math.min(b.width() * 0.16f, b.height() * 0.3f);
            float gap = colW * 0.55f;
            float total = colW * 3 + gap * 2;
            float x = b.centerX() - total / 2;
            float top = b.top + b.height() * 0.06f, bottom = b.bottom - b.height() * 0.2f;
            TextPaint t = tp(e, Fonts.SEMIBOLD, colW * 0.42f, p.fg);
            t.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 3; i++) {
                float cx = x + colW / 2;
                Draw.tmp.set(x, top, x + colW, bottom);
                c.drawRoundRect(Draw.tmp, colW * 0.22f, colW * 0.22f, Draw.fill(Palette.alpha(cols[i], 0.08f)));
                float hh = Math.max(colW * 0.44f, (bottom - top) * vals[i]);
                Draw.tmp.set(x, bottom - hh, x + colW, bottom);
                c.drawRoundRect(Draw.tmp, colW * 0.22f, colW * 0.22f, Draw.fill(cols[i]));
                t.setColor(p.night ? p.bg : 0xFF101014);
                c.drawText(labels[i], cx, bottom - colW * 0.16f, t);
                x += colW + gap;
            }
            t.setTextAlign(Paint.Align.LEFT);
            Status.draw(c, b.centerX(), b.bottom - b.height() * 0.04f, colW * 0.24f, Status.BOTH, Status.CENTER, p.fgDim, e);
        }
    }

    // ------------------------------------------------------------------ outline: huge hollow digits

    static final class Outline extends Face {
        Outline() { super("outline", R.string.f_outline); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            String s = e.hh() + e.mm();
            boolean wide = b.width() > b.height();
            TextPaint t = tp(e, Fonts.BLACK, 10, p.fg);
            t.setLetterSpacing(-0.05f);
            if (wide) Draw.fit(t, s, b.width() * 1.02f, b.height() * 0.9f);
            else Draw.fit(t, "00", b.width() * 0.95f, b.height() * 0.44f);
            t.setStyle(Paint.Style.STROKE);
            float cap = Draw.capHeight(t);
            t.setStrokeWidth(Math.max(1.2f * e.dp, cap * 0.008f));
            t.setColor(Palette.alpha(p.fg, p.night ? 0.4f : 0.7f));
            if (wide) {
                float w = t.measureText(s);
                c.drawText(s, b.centerX() - w / 2, b.centerY() + cap / 2, t);
            } else {
                t.setTextAlign(Paint.Align.CENTER);
                c.drawText(e.hh(), b.centerX(), b.centerY() - cap * 0.04f, t);
                c.drawText(e.mm(), b.centerX(), b.centerY() + cap * 1.04f, t);
                t.setTextAlign(Paint.Align.LEFT);
            }
            t.setStyle(Paint.Style.FILL);
            t.setLetterSpacing(0);
            TextPaint d = tp(e, Fonts.TEXT_BOLD, Math.max(13 * e.dp, cap * 0.09f), p.a1);
            d.setLetterSpacing(0.3f);
            d.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.weekday().toUpperCase(), b.centerX(), b.centerY() + d.getTextSize() * 0.35f, d);
            d.setLetterSpacing(0);
            d.setTextAlign(Paint.Align.LEFT);
            Status.corner(c, b, Status.BATTERY, e);
        }
    }

    // ------------------------------------------------------------------ horizon: sun along the day arc

    static final class Horizon extends Face {
        Horizon() { super("horizon", R.string.f_horizon); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            float gy = b.top + b.height() * 0.72f;
            c.drawLine(b.left, gy, b.right, gy, Draw.stroke(Palette.alpha(p.fg, 0.25f), 1.2f * e.dp));
            int[] st = Astro.sunTimes(e.ctx, e.now);
            int rise = st != null ? st[0] : 7 * 60, set = st != null ? st[1] : 19 * 60;
            int m = e.hour() * 60 + e.minute();
            RectF arc = new RectF(b.left + b.width() * 0.05f, gy - b.height() * 0.6f, b.right - b.width() * 0.05f, gy + b.height() * 0.6f);
            Paint dash = Draw.stroke(Palette.alpha(p.fg, 0.2f), 1.2f * e.dp);
            dash.setPathEffect(new android.graphics.DashPathEffect(new float[]{3 * e.dp, 7 * e.dp}, 0));
            c.drawArc(arc, 180, 180, false, dash);
            dash.setPathEffect(null);
            boolean day = m >= rise && m <= set;
            float f = day ? (m - rise) / (float) Math.max(1, set - rise)
                    : ((m - set + 1440) % 1440) / (float) Math.max(1, 1440 - (set - rise));
            float ang = 180 + 180 * f;
            float sx = arc.centerX() + (float) Math.cos(Math.toRadians(ang)) * arc.width() / 2;
            float sy = arc.centerY() + (float) Math.sin(Math.toRadians(ang)) * arc.height() / 2;
            int col = p.night ? p.fg : (day ? 0xFFFFC85A : 0xFFE8E2FF);
            Paint g = Draw.fill(col);
            g.setShader(new RadialGradient(sx, sy, b.height() * 0.2f, Palette.alpha(col, 0.35f), 0x00000000, Shader.TileMode.CLAMP));
            c.drawCircle(sx, sy, b.height() * 0.2f, g);
            g.setShader(null);
            if (day) c.drawCircle(sx, sy, b.height() * 0.035f, Draw.fill(col));
            else Astro.moon(c, sx, sy, b.height() * 0.035f, Astro.moonPhase(System.currentTimeMillis()), col, Palette.alpha(p.fg, 0.1f));
            TextPaint t = tp(e, Fonts.LIGHT, 10, p.fg);
            Draw.fit(t, "00:00", b.width() * 0.34f, (b.bottom - gy) * 0.55f);
            float cap = Draw.capHeight(t);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.hh() + ":" + e.mm(), b.centerX(), gy + cap + (b.bottom - gy - cap) * 0.4f, t);
            t.setTextAlign(Paint.Align.LEFT);
            TextPaint d = tp(e, Fonts.TEXT, Math.max(12 * e.dp, cap * 0.22f), p.fgDim);
            c.drawText(Astro.hm(e, rise), b.left, gy + d.getTextSize() * 1.5f, d);
            d.setTextAlign(Paint.Align.RIGHT);
            c.drawText(Astro.hm(e, set), b.right, gy + d.getTextSize() * 1.5f, d);
            d.setTextAlign(Paint.Align.LEFT);
            Status.draw(c, b.left, b.top + d.getTextSize(), d.getTextSize(), Status.BOTH, Status.LEFT, p.fgDim, e);
        }
    }

    private Clocks3() {}
}
