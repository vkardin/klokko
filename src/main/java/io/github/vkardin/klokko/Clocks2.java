package io.github.vkardin.klokko;

import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.text.format.DateFormat;

import java.util.Calendar;
import java.util.List;

/** Second set of faces: Float, Solar, Pixel, Neon, Day progress, Binary, Big date, Moon. */
final class Clocks2 {

    static void addTo(List<Face> l) {
        l.add(new FloatFace());
        l.add(new Solar());
        l.add(new Pixel());
        l.add(new Neon());
        l.add(new Progress());
        l.add(new Binary());
        l.add(new BigDate());
        l.add(new MoonFace());
    }

    static TextPaint tp(Env e, String font, float size, int color) {
        return Draw.text(Fonts.get(e.ctx, font), size, color);
    }

    // ------------------------------------------------------------------ Float: big colourful digits

    static final class FloatFace extends Face {
        FloatFace() { super("float", R.string.f_float); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            String s = e.hh() + e.mm();
            boolean wide = b.width() > b.height();
            TextPaint t = tp(e, Fonts.BLACK, 10, p.fg);
            t.setLetterSpacing(-0.04f);
            int[] colors = {p.a1, p.a2, p.a3, Palette.mix(p.a1, p.a3, 0.5f)};
            if (s.length() == 3) colors = new int[]{p.a2, p.a3, Palette.mix(p.a1, p.a3, 0.5f)};
            if (wide) {
                Draw.fit(t, s, b.width() * 0.94f, b.height() * 0.72f);
                float total = 0;
                float gap = t.getTextSize() * 0.05f;
                for (int i = 0; i < s.length(); i++) total += t.measureText(s.substring(i, i + 1));
                total += gap;
                float x = b.centerX() - total / 2, base = b.centerY() + Draw.capHeight(t) / 2;
                int split = e.hh().length();
                for (int i = 0; i < s.length(); i++) {
                    if (i == split) x += gap;
                    t.setColor(colors[Math.min(i, colors.length - 1)]);
                    String ch = s.substring(i, i + 1);
                    c.drawText(ch, x, base, t);
                    x += t.measureText(ch);
                }
            } else {
                Draw.fit(t, "00", b.width() * 0.86f, b.height() * 0.36f);
                float cap = Draw.capHeight(t);
                String[] rows = {e.hh(), e.mm()};
                int k = 0;
                for (int r = 0; r < 2; r++) {
                    String row = rows[r];
                    float w = t.measureText(row);
                    float x = b.centerX() - w / 2;
                    float base = b.centerY() + (r == 0 ? -cap * 0.08f : cap * 1.08f);
                    for (int i = 0; i < row.length(); i++) {
                        t.setColor(colors[Math.min(k++, colors.length - 1)]);
                        String ch = row.substring(i, i + 1);
                        c.drawText(ch, x, base, t);
                        x += t.measureText(ch);
                    }
                }
            }
            t.setLetterSpacing(0);
            float ss = Math.max(12 * e.dp, Math.min(b.width(), b.height()) * 0.045f);
            Status.draw(c, b.centerX(), b.bottom + ss * 0.2f, ss, Status.WEATHER, Status.CENTER, p.fgDim, e);
        }
    }

    // ------------------------------------------------------------------ Solar: dial lit by the sky colour

    static final class Solar extends Face {
        final Clocks.Layout L = new Clocks.Layout();
        Solar() { super("solar", R.string.f_solar); }

        static int sky(Env e) {
            int[] st = Astro.sunTimes(e.ctx, e.now);
            int m = e.hour() * 60 + e.minute();
            if (st == null) return e.now.get(Calendar.MONTH) >= 3 && e.now.get(Calendar.MONTH) <= 8 ? 0xFFFFC46B : 0xFF3A4BA8;
            int rise = st[0], set = st[1];
            if (m < rise - 50 || m > set + 50) return 0xFF2B3A8F;      // night
            if (m < rise + 40) return Palette.mix(0xFF6A4BB0, 0xFFFF8A5B, (m - rise + 50) / 90f);
            if (m > set - 40) return Palette.mix(0xFFFF8A5B, 0xFF6A4BB0, (m - set + 40) / 90f);
            float noon = (rise + set) / 2f;
            float t = 1 - Math.abs(m - noon) / ((set - rise) / 2f);
            return Palette.mix(0xFFFFB25B, 0xFFFFE08A, t);
        }

        @Override void draw(Canvas c, RectF b, Env e) {
            L.dial(b, e, 1f);
            float cx = L.cx, cy = L.cy, R = L.r;
            Palette p = e.p;
            int col = p.night ? p.a3 : sky(e);
            Paint f = Draw.fill(col);
            f.setShader(new RadialGradient(cx, cy + R * 0.3f, R * 1.25f,
                    new int[]{Palette.alpha(col, p.night ? 0.35f : 0.95f), Palette.alpha(col, p.night ? 0.12f : 0.35f), 0x00000000},
                    new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, R * 1.25f, f);
            f.setShader(null);
            for (int i = 0; i < 12; i++) {
                float a = i * 30;
                c.drawLine(Draw.px(cx, R * 0.94f, a), Draw.py(cy, R * 0.94f, a), Draw.px(cx, R * 0.82f, a), Draw.py(cy, R * 0.82f, a),
                        Draw.stroke(Palette.alpha(0xFFFFFFFF, p.night ? 0.4f : 0.85f), R * (i % 3 == 0 ? 0.035f : 0.018f)));
            }
            int hand = p.night ? p.fg : 0xFFFFFFFF;
            Draw.hand(c, cx, cy, Clocks.hourAngle(e), R * 0.5f, 0, Draw.stroke(hand, R * 0.07f));
            Draw.hand(c, cx, cy, Clocks.minuteAngle(e), R * 0.8f, 0, Draw.stroke(hand, R * 0.045f));
            if (e.seconds) Draw.hand(c, cx, cy, Clocks.secondAngle(e), R * 0.86f, R * 0.1f, Draw.stroke(0xFF1A1A1A, R * 0.012f));
            c.drawCircle(cx, cy, R * 0.035f, Draw.fill(hand));
            if (L.hasInfo) Clocks.info(c, L.info, e);
            else Status.corner(c, b, Status.WEATHER, e);
        }
    }

    // ------------------------------------------------------------------ Pixel: stacked lock-screen digits

    static final class Pixel extends Face {
        Pixel() { super("pixel", R.string.f_pixel); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            boolean wide = b.width() / b.height() > 1.3f;
            TextPaint t = tp(e, Fonts.LIGHT, 10, p.a1);
            float blockH = wide ? b.height() * 0.86f : b.height() * 0.48f;
            Draw.fit(t, "00", wide ? b.width() * 0.4f : b.width() * 0.7f, blockH * 0.46f);
            float cap = Draw.capHeight(t);
            float x = wide ? b.left + b.width() * 0.12f : b.centerX() - t.measureText("00") / 2;
            float top = wide ? b.centerY() - (cap * 2.12f) / 2 : b.top + b.height() * 0.08f;
            c.drawText(e.hh(), x, top + cap, t);
            t.setColor(p.fg);
            c.drawText(e.mm(), x, top + cap * 2.12f, t);
            float sz = Math.max(13 * e.dp, cap * 0.16f);
            TextPaint d = tp(e, Fonts.TEXT_MEDIUM, sz, p.fg);
            float dx = wide ? b.left + b.width() * 0.58f : x;
            float dy = wide ? b.centerY() - sz * 1.2f : top + cap * 2.12f + sz * 2.6f;
            c.drawText(e.weekday(), dx, dy, d);
            d.setColor(p.fgDim);
            d.setTypeface(Fonts.get(e.ctx, Fonts.TEXT));
            c.drawText(e.dateLong(), dx, dy + sz * 1.45f, d);
            String below = Clocks.lineBelow(e);
            if (below != null) {
                d.setTextSize(sz * 0.85f);
                c.drawText(Draw.ellipsize(d, below, b.right - dx), dx, dy + sz * 2.9f, d);
            }
            Status.draw(c, dx, dy + sz * (below != null ? 4.5f : 3.0f), sz * 0.9f, Status.BOTH, Status.LEFT, p.fgDim, e);
        }
    }

    // ------------------------------------------------------------------ Neon

    static final class Neon extends Face {
        final TextPaint glow = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        Neon() { super("neon", R.string.f_neon); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            String s = e.hh() + ":" + e.mm();
            boolean wide = b.width() > b.height();
            TextPaint t = tp(e, Fonts.SEMIBOLD, 10, p.a1);
            if (wide) Draw.fit(t, s, b.width() * 0.82f, b.height() * 0.5f);
            else Draw.fit(t, s, b.width() * 0.9f, b.height() * 0.24f);
            float cap = Draw.capHeight(t);
            float w = t.measureText(s);
            float x = b.centerX() - w / 2, base = b.centerY() + cap / 2;
            glow.set(t);
            glow.setStyle(Paint.Style.STROKE);
            glow.setStrokeWidth(cap * 0.06f);
            glow.setColor(Palette.alpha(p.a1, p.night ? 0.5f : 0.9f));
            glow.setMaskFilter(new BlurMaskFilter(cap * 0.09f, BlurMaskFilter.Blur.NORMAL));
            c.drawText(s, x, base, glow);
            glow.setMaskFilter(null);
            glow.setStrokeWidth(cap * 0.035f);
            glow.setColor(p.a1);
            c.drawText(s, x, base, glow);
            glow.setStrokeWidth(cap * 0.012f);
            glow.setColor(p.night ? p.fg : 0xFFFFFFFF);
            c.drawText(s, x, base, glow);
            TextPaint d = tp(e, Fonts.TEXT_MEDIUM, Math.max(12 * e.dp, cap * 0.12f), Palette.alpha(p.a2, 0.9f));
            d.setLetterSpacing(0.25f);
            d.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.dateShort().toUpperCase(), b.centerX(), base + cap * 0.45f, d);
            d.setTextAlign(Paint.Align.LEFT);
            d.setLetterSpacing(0);
            Status.draw(c, b.centerX(), base + cap * 0.45f + d.getTextSize() * 2.2f, d.getTextSize(), Status.BATTERY, Status.CENTER,
                    Palette.alpha(p.a2, 0.8f), e);
        }
    }

    // ------------------------------------------------------------------ Day progress

    static final class Progress extends Face {
        Progress() { super("progress", R.string.f_progress); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            Calendar n = e.now;
            float day = (n.get(Calendar.HOUR_OF_DAY) * 60 + n.get(Calendar.MINUTE)) / 1440f;
            int dow = (n.get(Calendar.DAY_OF_WEEK) - n.getFirstDayOfWeek() + 7) % 7;
            float week = (dow + day) / 7f;
            float month = (n.get(Calendar.DAY_OF_MONTH) - 1 + day) / n.getActualMaximum(Calendar.DAY_OF_MONTH);
            float year = (n.get(Calendar.DAY_OF_YEAR) - 1 + day) / n.getActualMaximum(Calendar.DAY_OF_YEAR);
            boolean wide = b.width() > b.height();
            RectF left = new RectF(b), right = new RectF(b);
            if (wide) {
                left.right = b.left + b.width() * 0.48f;
                right.left = b.left + b.width() * 0.54f;
            } else {
                left.bottom = b.top + b.height() * 0.42f;
                right.top = b.top + b.height() * 0.48f;
            }
            String pct = Math.round(day * 100) + "%";
            TextPaint t = tp(e, Fonts.BLACK, 10, p.fg);
            Draw.fit(t, "100%", left.width() * 0.92f, left.height() * 0.42f);
            float cap = Draw.capHeight(t);
            float base = left.centerY() + cap * 0.3f;
            c.drawText(pct, left.left, base, t);
            TextPaint l = tp(e, Fonts.TEXT_MEDIUM, Math.max(12 * e.dp, cap * 0.16f), p.a1);
            c.drawText(e.str(R.string.day_passed), left.left, base - cap - l.getTextSize() * 0.8f, l);
            l.setColor(p.fgDim);
            l.setTypeface(Fonts.get(e.ctx, Fonts.TEXT));
            c.drawText(e.hh() + ":" + e.mm() + "  ·  " + e.dateShort(), left.left, base + l.getTextSize() * 2f, l);
            Status.draw(c, left.left, base + l.getTextSize() * 3.8f, l.getTextSize(), Status.BOTH, Status.LEFT, p.fgDim, e);
            float[] vals = {day, week, month, year};
            int[] names = {R.string.prog_day, R.string.prog_week, R.string.prog_month, R.string.prog_year};
            int[] cols = {p.a1, p.a2, p.a3, p.fg};
            float rowH = right.height() / 4f;
            float sz = Math.min(rowH * 0.26f, right.width() * 0.07f);
            for (int i = 0; i < 4; i++) {
                float y = right.top + rowH * i + rowH * 0.42f;
                TextPaint a = tp(e, Fonts.TEXT_MEDIUM, sz, p.fg);
                c.drawText(e.str(names[i]), right.left, y, a);
                a.setTextAlign(Paint.Align.RIGHT);
                a.setColor(p.fgDim);
                c.drawText(Math.round(vals[i] * 100) + "%", right.right, y, a);
                a.setTextAlign(Paint.Align.LEFT);
                float bh = Math.max(6 * e.dp, rowH * 0.16f);
                float by = y + sz * 0.6f;
                Draw.tmp.set(right.left, by, right.right, by + bh);
                c.drawRoundRect(Draw.tmp, bh / 2, bh / 2, Draw.fill(Palette.alpha(cols[i], 0.16f)));
                Draw.tmp.set(right.left, by, right.left + Math.max(bh, right.width() * vals[i]), by + bh);
                c.drawRoundRect(Draw.tmp, bh / 2, bh / 2, Draw.fill(cols[i]));
            }
        }
    }

    // ------------------------------------------------------------------ Binary (BCD)

    static final class Binary extends Face {
        Binary() { super("binary", R.string.f_binary); }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            int h = e.is24 ? e.hour() : e.displayHour();
            int[] digits = {h / 10, h % 10, e.minute() / 10, e.minute() % 10, e.second() / 10, e.second() % 10};
            int cols = e.seconds ? 6 : 4;
            float cell = Math.min(b.width() * 0.8f / (cols + (cols / 2 - 1) * 0.6f), b.height() * 0.7f / 4.6f);
            float total = cell * cols + cell * 0.6f * (cols / 2 - 1);
            float x0 = b.centerX() - total / 2 + cell / 2, y0 = b.centerY() - cell * 1.9f;
            int[] colors = {p.a1, p.a1, p.a2, p.a2, p.a3, p.a3};
            TextPaint t = tp(e, Fonts.MONO, cell * 0.32f, p.fgDim);
            t.setTextAlign(Paint.Align.CENTER);
            for (int ci = 0; ci < cols; ci++) {
                float x = x0 + ci * cell + (ci / 2) * cell * 0.6f;
                for (int bit = 0; bit < 4; bit++) {
                    boolean on = ((digits[ci] >> (3 - bit)) & 1) == 1;
                    float y = y0 + bit * cell;
                    c.drawCircle(x, y, cell * 0.34f, Draw.fill(on ? colors[ci] : Palette.alpha(p.fg, 0.08f)));
                }
                c.drawText(String.valueOf(digits[ci]), x, y0 + 4 * cell + t.getTextSize() * 0.2f, t);
            }
            t.setTextAlign(Paint.Align.LEFT);
            Status.draw(c, b.centerX(), y0 + 4 * cell + cell * 1.1f, cell * 0.3f, Status.BOTH, Status.CENTER, p.fgDim, e);
        }
    }

    // ------------------------------------------------------------------ Big date

    static final class BigDate extends Face {
        BigDate() { super("bigdate", R.string.f_bigdate); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            boolean wide = b.width() > b.height();
            String day = String.valueOf(e.now.get(Calendar.DAY_OF_MONTH));
            TextPaint t = tp(e, Fonts.BLACK, 10, p.a1);
            if (wide) Draw.fit(t, "00", b.width() * 0.4f, b.height() * 0.62f);
            else Draw.fit(t, "00", b.width() * 0.7f, b.height() * 0.3f);
            float cap = Draw.capHeight(t);
            float x = wide ? b.left + b.width() * 0.08f : b.centerX() - t.measureText(day) / 2;
            float base = wide ? b.centerY() + cap / 2 : b.top + b.height() * 0.12f + cap;
            c.drawText(day, x, base, t);
            float sz = Math.max(14 * e.dp, cap * 0.17f);
            float tx = wide ? b.left + b.width() * 0.55f : b.left + b.width() * 0.12f;
            float ty = wide ? b.centerY() - sz * 1.6f : base + sz * 2.6f;
            TextPaint a = tp(e, Fonts.WIDE_BOLD, sz * 1.15f, p.fg);
            Draw.fitWidth(a, e.weekday(), b.right - tx, sz * 1.15f);
            c.drawText(e.weekday(), tx, ty, a);
            String month = Env.cap(DateFormat.format("LLLL yyyy", e.now).toString());
            a = tp(e, Fonts.TEXT_MEDIUM, sz * 0.8f, p.fgDim);
            c.drawText(month, tx, ty + sz * 1.5f, a);
            a = tp(e, Fonts.SEMIBOLD, sz * 1.3f, p.fg);
            c.drawText(e.hh() + ":" + e.mm() + (e.is24 ? "" : " " + e.ampm()), tx, ty + sz * 3.5f, a);
            String below = Clocks.lineBelow(e);
            if (below != null) {
                a = tp(e, Fonts.TEXT, sz * 0.7f, p.fgDim);
                c.drawText(Draw.ellipsize(a, below, b.right - tx), tx, ty + sz * 4.9f, a);
            }
            Status.draw(c, tx, ty + sz * (below != null ? 6.2f : 4.9f), sz * 0.7f, Status.BOTH, Status.LEFT, p.fgDim, e);
        }
    }

    // ------------------------------------------------------------------ Moon and sun

    static final class MoonFace extends Face {
        MoonFace() { super("moon", R.string.f_moon); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            boolean wide = b.width() > b.height();
            double phase = Astro.moonPhase(System.currentTimeMillis());
            float rad = wide ? Math.min(b.height() * 0.38f, b.width() * 0.22f) : b.width() * 0.3f;
            float cx = wide ? b.left + b.width() * 0.27f : b.centerX();
            float cy = wide ? b.centerY() : b.top + b.height() * 0.26f;
            int lit = p.night ? p.fg : 0xFFF2EEE4;
            c.drawCircle(cx, cy, rad * 1.18f, Draw.fill(Palette.alpha(lit, 0.05f)));
            Astro.moon(c, cx, cy, rad, phase, lit, Palette.alpha(p.fg, 0.08f));
            float tx = wide ? b.left + b.width() * 0.55f : b.left + b.width() * 0.12f;
            float sz = Math.min(b.height(), b.width()) * 0.06f;
            float ty = wide ? b.top + b.height() * 0.22f : cy + rad + sz * 2.4f;
            TextPaint t = tp(e, Fonts.SEMIBOLD, sz * 2.4f, p.fg);
            c.drawText(e.hh() + ":" + e.mm(), tx, ty + sz * 1.4f, t);
            t = tp(e, Fonts.TEXT_MEDIUM, sz, p.a1);
            int illum = (int) Math.round((1 - Math.cos(phase * 2 * Math.PI)) / 2 * 100);
            c.drawText(e.str(Astro.moonName(phase)) + " · " + illum + "%", tx, ty + sz * 3.1f, t);
            Status.corner(c, b, Status.BATTERY, e);
            int[] st = Astro.sunTimes(e.ctx, e.now);
            t = tp(e, Fonts.TEXT, sz * 0.9f, p.fgDim);
            if (st != null) {
                float y = ty + sz * 4.8f;
                Draw.sunIcon(c, tx + sz * 0.45f, y - sz * 0.32f, sz * 1.1f, p.night ? p.fg : 0xFFFFC85A);
                c.drawText(e.str(R.string.sunrise) + " " + Astro.hm(e, st[0]), tx + sz * 1.4f, y, t);
                Draw.moonIcon(c, tx + sz * 0.45f, y + sz * 1.3f, sz * 1.2f, p.fg);
                c.drawText(e.str(R.string.sunset) + " " + Astro.hm(e, st[1]), tx + sz * 1.4f, y + sz * 1.6f, t);
                int len = st[1] - st[0];
                c.drawText(e.str(R.string.daylight) + " " + len / 60 + " " + e.str(R.string.unit_hour) + " " + len % 60 + " " + e.str(R.string.unit_min),
                        tx + sz * 1.4f, y + sz * 3.2f, t);
            }
        }
    }

    private Clocks2() {}
}
