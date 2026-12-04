package io.github.vkardin.klokko;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/** All clock faces: eight analog and eight digital. */
final class Clocks {

    static List<Face> all() {
        List<Face> l = new ArrayList<>();
        l.add(new Classic());
        l.add(new Minimal());
        l.add(new Bauhaus());
        l.add(new Chrono());
        l.add(new Railway());
        l.add(new Orbit());
        l.add(new Rings());
        l.add(new Radar());
        l.add(new Bold());
        l.add(new Thin());
        l.add(new Flip());
        l.add(new Stack());
        l.add(new Dots());
        l.add(new Serif());
        l.add(new Spelled());
        l.add(new Split());
        Clocks2.addTo(l);
        Clocks3.addTo(l);
        return l;
    }

    // ------------------------------------------------------------------ layout helpers

    /** Dial square and optional info area next to (or under) it. */
    static final class Layout {
        float cx, cy, r;
        final RectF info = new RectF();
        boolean hasInfo;

        void dial(RectF b, Env e, float scale) {
            float w = b.width(), h = b.height();
            hasInfo = e.info;
            if (hasInfo && w / h > 1.45f) {
                float size = Math.min(h * 0.86f * scale, w * 0.48f);
                r = size / 2;
                cx = b.left + w * 0.29f;
                cy = b.centerY();
                info.set(cx + r + w * 0.07f, b.top + h * 0.18f, b.right - w * 0.04f, b.bottom - h * 0.18f);
            } else if (hasInfo && h / w > 1.3f) {
                float size = Math.min(w * 0.82f * scale, h * 0.5f);
                r = size / 2;
                cx = b.centerX();
                cy = b.top + h * 0.36f;
                info.set(b.left + w * 0.12f, cy + r + h * 0.06f, b.right - w * 0.08f, b.bottom - h * 0.06f);
            } else {
                hasInfo = false;
                r = Math.min(w, h) * 0.43f * scale;
                cx = b.centerX();
                cy = b.centerY();
            }
        }
    }

    /** Weekday, date, battery, weather and next event, left-aligned. */
    static void info(Canvas c, RectF r, Env e) {
        Hub hub = e.hub;
        float h = Math.min(r.height(), r.width() * 0.9f);
        float x = r.left;
        float y = r.top;
        float big = h * 0.15f;
        TextPaint p = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), big * 0.55f, e.p.a1);
        y += big * 0.55f;
        c.drawText(Draw.ellipsize(p, e.weekday(), r.width()), x, y, p);
        p = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), big, e.p.fg);
        Draw.fitWidth(p, e.dateLong(), r.width(), big);
        y += p.getTextSize() * 1.05f;
        c.drawText(e.dateLong(), x, y, p);
        y += big * 0.55f;
        float row = h * 0.075f;
        float gap = row * 0.75f;
        if (hub == null) return;
        TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), row, e.p.fgDim);
        // battery
        if (hub.level >= 0) {
            y += row + gap * 0.3f;
            Draw.battery(c, x, y - row * 0.82f, row * 0.78f, hub.level / 100f, hub.charging, e.p.fgDim,
                    hub.level <= 15 && !hub.charging ? 0xFFFF6B6B : e.p.a2);
            String s = hub.level + "%";
            if (hub.charging && hub.watts >= 1) s += " · " + Math.round(hub.watts) + " " + e.str(R.string.unit_watt);
            c.drawText(Draw.ellipsize(t, s, r.right - x - row * 2), x + row * 2f, y, t);
        }
        // weather
        if (hub.weather.ready && y + row + gap < r.bottom + row) {
            y += row + gap;
            Draw.weather(c, WeatherRepo.kind(hub.weather.code, hub.weather.day), x + row * 0.75f, y - row * 0.36f, row * 1.5f, e.p);
            String s = Math.round(hub.weather.temp) + "°  " + e.str(WeatherRepo.describe(hub.weather.code));
            c.drawText(Draw.ellipsize(t, s, r.right - x - row * 2), x + row * 2f, y, t);
        }
        // next event
        EventsRepo.Event ev = hub.events.next();
        if (ev != null && y + row + gap < r.bottom + row) {
            y += row + gap;
            Draw.fill(ev.color);
            Draw.tmp.set(x + row * 0.45f, y - row * 0.85f, x + row * 0.45f + row * 0.22f, y + row * 0.1f);
            c.drawRoundRect(Draw.tmp, row * 0.11f, row * 0.11f, Draw.fill);
            String time = android.text.format.DateFormat.getTimeFormat(e.ctx).format(new java.util.Date(ev.begin));
            String s = time + "  " + ev.title;
            c.drawText(Draw.ellipsize(t, s, r.right - x - row * 2), x + row * 2f, y, t);
        }
    }

    static float hourAngle(Env e) {
        return (e.hour() % 12 + e.minute() / 60f + (e.seconds ? e.second() / 3600f : 0)) * 30f;
    }

    static float minuteAngle(Env e) {
        float sec = e.smooth ? (System.currentTimeMillis() % 60000) / 1000f : e.second();
        return (e.minute() + (e.seconds ? sec / 60f : 0)) * 6f;
    }

    static float secondAngle(Env e) {
        if (e.smooth) return (System.currentTimeMillis() % 60000) / 1000f * 6f;   // sweeping hand
        return e.second() * 6f;
    }

    static Typeface tf(Env e, String name) { return Fonts.get(e.ctx, name); }

    // ------------------------------------------------------------------ analog

    static final class Classic extends Face {
        final Layout L = new Layout();
        Classic() { super("classic", R.string.f_classic); }

        @Override void draw(Canvas c, RectF b, Env e) {
            L.dial(b, e, 1f);
            float cx = L.cx, cy = L.cy, R = L.r;
            Palette p = e.p;
            for (int i = 0; i < 60; i++) {
                boolean hr = i % 5 == 0;
                float a = i * 6;
                float l = hr ? R * 0.07f : R * 0.035f;
                Paint s = Draw.stroke(hr ? p.fgDim : p.fgFaint, hr ? R * 0.016f : R * 0.008f);
                c.drawLine(Draw.px(cx, R, a), Draw.py(cy, R, a), Draw.px(cx, R - l, a), Draw.py(cy, R - l, a), s);
            }
            TextPaint t = Draw.text(tf(e, Fonts.TEXT_MEDIUM), R * 0.15f, p.fg);
            for (int i = 1; i <= 12; i++) {
                float a = i * 30;
                if (i == 3) continue;
                Draw.centered(c, String.valueOf(i), Draw.px(cx, R * 0.76f, a), Draw.py(cy, R * 0.76f, a), t);
            }
            // date window at three o'clock
            float dx = Draw.px(cx, R * 0.74f, 90), dy = cy;
            Draw.tmp.set(dx - R * 0.12f, dy - R * 0.09f, dx + R * 0.12f, dy + R * 0.09f);
            c.drawRoundRect(Draw.tmp, R * 0.05f, R * 0.05f, Draw.fill(Palette.alpha(p.a1, 0.18f)));
            t = Draw.text(tf(e, Fonts.TEXT_BOLD), R * 0.11f, p.a1);
            Draw.centered(c, String.valueOf(e.now.get(java.util.Calendar.DAY_OF_MONTH)), dx, dy, t);

            Draw.hand(c, cx, cy, hourAngle(e), R * 0.5f, R * 0.06f, Draw.stroke(p.fg, R * 0.05f));
            Draw.hand(c, cx, cy, minuteAngle(e), R * 0.8f, R * 0.06f, Draw.stroke(p.fg, R * 0.032f));
            if (e.seconds) Draw.hand(c, cx, cy, secondAngle(e), R * 0.88f, R * 0.16f, Draw.stroke(p.a1, R * 0.012f));
            c.drawCircle(cx, cy, R * 0.04f, Draw.fill(p.a1));
            c.drawCircle(cx, cy, R * 0.016f, Draw.fill(p.bg));
            if (L.hasInfo) info(c, L.info, e);
            else Status.corner(c, b, Status.BOTH, e);
        }
    }

    static final class Minimal extends Face {
        final Layout L = new Layout();
        Minimal() { super("minimal", R.string.f_minimal); }

        @Override void draw(Canvas c, RectF b, Env e) {
            L.dial(b, e, 1f);
            float cx = L.cx, cy = L.cy, R = L.r;
            Palette p = e.p;
            for (int i = 0; i < 12; i++) {
                boolean q = i % 3 == 0;
                c.drawCircle(Draw.px(cx, R * 0.92f, i * 30), Draw.py(cy, R * 0.92f, i * 30),
                        q ? R * 0.034f : R * 0.017f, Draw.fill(q ? p.fg : p.fgDim));
            }
            Draw.hand(c, cx, cy, hourAngle(e), R * 0.5f, 0, Draw.stroke(p.a1, R * 0.085f));
            Draw.hand(c, cx, cy, minuteAngle(e), R * 0.8f, 0, Draw.stroke(p.fg, R * 0.05f));
            if (e.seconds) {
                Draw.hand(c, cx, cy, secondAngle(e), R * 0.86f, R * 0.12f, Draw.stroke(p.a3, R * 0.012f));
            }
            c.drawCircle(cx, cy, R * 0.03f, Draw.fill(p.bg));
            if (L.hasInfo) info(c, L.info, e);
            else Status.corner(c, b, Status.BATTERY, e);
        }
    }

    static final class Bauhaus extends Face {
        final Layout L = new Layout();
        Bauhaus() { super("bauhaus", R.string.f_bauhaus); }

        @Override void draw(Canvas c, RectF b, Env e) {
            L.dial(b, e, 1f);
            float cx = L.cx, cy = L.cy, R = L.r;
            Palette p = e.p;
            c.drawCircle(cx, cy, R, Draw.fill(Palette.alpha(p.fg, p.night ? 0.05f : 0.07f)));
            float m = R * 0.1f;
            // 12: square
            Draw.tmp.set(cx - m, cy - R * 0.86f - m, cx + m, cy - R * 0.86f + m);
            c.drawRoundRect(Draw.tmp, m * 0.25f, m * 0.25f, Draw.fill(p.a1));
            // 3: circle
            c.drawCircle(cx + R * 0.86f, cy, m, Draw.fill(p.a2));
            // 6: triangle
            Path tr = Draw.p();
            tr.moveTo(cx, cy + R * 0.86f - m);
            tr.lineTo(cx + m * 1.1f, cy + R * 0.86f + m * 0.9f);
            tr.lineTo(cx - m * 1.1f, cy + R * 0.86f + m * 0.9f);
            tr.close();
            c.drawPath(tr, Draw.fill(p.a3));
            // 9: bar
            Draw.tmp.set(cx - R * 0.86f - m * 1.2f, cy - m * 0.4f, cx - R * 0.86f + m * 1.2f, cy + m * 0.4f);
            c.drawRoundRect(Draw.tmp, m * 0.4f, m * 0.4f, Draw.fill(p.fg));

            Draw.hand(c, cx, cy, hourAngle(e), R * 0.46f, 0, Draw.stroke(p.a1, R * 0.11f));
            Draw.hand(c, cx, cy, minuteAngle(e), R * 0.74f, 0, Draw.stroke(p.fg, R * 0.055f));
            c.drawCircle(cx, cy, R * 0.07f, Draw.fill(p.a3));
            if (e.seconds) {
                float a = secondAngle(e);
                c.drawCircle(Draw.px(cx, R * 0.64f, a), Draw.py(cy, R * 0.64f, a), R * 0.035f, Draw.fill(p.a2));
            }
            if (L.hasInfo) info(c, L.info, e);
            else Status.corner(c, b, Status.WEATHER, e);
        }
    }

    static final class Chrono extends Face {
        final Layout L = new Layout();
        Chrono() { super("chrono", R.string.f_chrono); }

        @Override void draw(Canvas c, RectF b, Env e) {
            L.dial(b, e, 1f);
            float cx = L.cx, cy = L.cy, R = L.r;
            Palette p = e.p;
            c.drawCircle(cx, cy, R, Draw.stroke(p.fgFaint, R * 0.012f));
            for (int i = 0; i < 120; i++) {
                float a = i * 3;
                boolean five = i % 10 == 0;
                float l = five ? R * 0.06f : (i % 2 == 0 ? R * 0.035f : R * 0.02f);
                c.drawLine(Draw.px(cx, R * 0.97f, a), Draw.py(cy, R * 0.97f, a),
                        Draw.px(cx, R * 0.97f - l, a), Draw.py(cy, R * 0.97f - l, a),
                        Draw.stroke(five ? p.fgDim : p.fgFaint, five ? R * 0.014f : R * 0.007f));
            }
            TextPaint t = Draw.text(tf(e, Fonts.MONO), R * 0.065f, p.fgDim);
            for (int i = 1; i <= 12; i++) {
                float a = i * 30;
                Draw.centered(c, Env.two(i * 5 % 60 == 0 ? 60 : i * 5), Draw.px(cx, R * 0.8f, a), Draw.py(cy, R * 0.8f, a), t);
            }
            float sr = R * 0.2f;
            // seconds sub-dial (left)
            float sx = cx - R * 0.42f;
            sub(c, sx, cy, sr, p);
            if (e.seconds) Draw.hand(c, sx, cy, secondAngle(e), sr * 0.85f, sr * 0.15f, Draw.stroke(p.a1, R * 0.012f));
            else Draw.hand(c, sx, cy, minuteAngle(e), sr * 0.85f, 0, Draw.stroke(p.fgDim, R * 0.012f));
            // battery sub-dial (right)
            float bx = cx + R * 0.42f;
            sub(c, bx, cy, sr, p);
            int lvl = e.hub != null ? Math.max(0, e.hub.level) : 70;
            Draw.tmp.set(bx - sr * 0.78f, cy - sr * 0.78f, bx + sr * 0.78f, cy + sr * 0.78f);
            c.drawArc(Draw.tmp, -90, 360 * lvl / 100f, false, Draw.stroke(p.a2, R * 0.02f));
            t = Draw.text(tf(e, Fonts.SEMIBOLD), sr * 0.42f, p.fg);
            Draw.centered(c, String.valueOf(lvl), bx, cy, t);
            // date sub-dial (bottom)
            float dy = cy + R * 0.42f;
            sub(c, cx, dy, sr, p);
            t = Draw.text(tf(e, Fonts.SEMIBOLD), sr * 0.55f, p.fg);
            Draw.centered(c, String.valueOf(e.now.get(java.util.Calendar.DAY_OF_MONTH)), cx, dy - sr * 0.12f, t);
            t = Draw.text(tf(e, Fonts.TEXT_MEDIUM), sr * 0.26f, p.a1);
            String wd = android.text.format.DateFormat.format("EEE", e.now).toString().toUpperCase();
            Draw.centered(c, wd, cx, dy + sr * 0.42f, t);
            // sword hands
            sword(c, cx, cy, hourAngle(e), R * 0.5f, R * 0.07f, p.fg, p.a1);
            sword(c, cx, cy, minuteAngle(e), R * 0.82f, R * 0.055f, p.fg, p.a1);
            c.drawCircle(cx, cy, R * 0.035f, Draw.fill(p.fg));
            c.drawCircle(cx, cy, R * 0.015f, Draw.fill(p.a1));
            if (L.hasInfo) info(c, L.info, e);
            else Status.corner(c, b, Status.WEATHER, e);
        }

        static void sub(Canvas c, float x, float y, float r, Palette p) {
            c.drawCircle(x, y, r, Draw.fill(Palette.alpha(p.fg, 0.06f)));
            for (int i = 0; i < 12; i++) {
                float a = i * 30;
                c.drawLine(Draw.px(x, r * 0.92f, a), Draw.py(y, r * 0.92f, a), Draw.px(x, r * 0.8f, a), Draw.py(y, r * 0.8f, a),
                        Draw.stroke(p.fgFaint, r * 0.04f));
            }
        }

        static void sword(Canvas c, float cx, float cy, float deg, float len, float w, int color, int tip) {
            c.save();
            c.rotate(deg, cx, cy);
            Path s = Draw.p();
            s.moveTo(cx, cy - len);
            s.lineTo(cx + w / 2, cy - len * 0.82f);
            s.lineTo(cx + w * 0.32f, cy + w * 0.6f);
            s.lineTo(cx - w * 0.32f, cy + w * 0.6f);
            s.lineTo(cx - w / 2, cy - len * 0.82f);
            s.close();
            c.drawPath(s, Draw.fill(color));
            c.drawLine(cx, cy - len * 0.9f, cx, cy - len * 0.45f, Draw.stroke(tip, w * 0.28f));
            c.restore();
        }
    }

    static final class Railway extends Face {
        final Layout L = new Layout();
        Railway() { super("railway", R.string.f_railway); }

        @Override void draw(Canvas c, RectF b, Env e) {
            L.dial(b, e, 1f);
            float cx = L.cx, cy = L.cy, R = L.r;
            Palette p = e.p;
            c.drawCircle(cx, cy, R, Draw.fill(p.night ? 0xFF050505 : 0xFF15151A));
            for (int i = 0; i < 60; i++) {
                float a = i * 6;
                boolean hr = i % 5 == 0;
                float l = hr ? R * 0.22f : R * 0.06f;
                Paint s = Draw.stroke(p.fg, hr ? R * 0.05f : R * 0.018f);
                s.setStrokeCap(Paint.Cap.BUTT);
                c.drawLine(Draw.px(cx, R * 0.94f, a), Draw.py(cy, R * 0.94f, a), Draw.px(cx, R * 0.94f - l, a), Draw.py(cy, R * 0.94f - l, a), s);
            }
            bar(c, cx, cy, hourAngle(e), R * 0.62f, R * 0.18f, R * 0.085f, R * 0.065f, p.fg);
            bar(c, cx, cy, minuteAngle(e), R * 0.92f, R * 0.2f, R * 0.065f, R * 0.045f, p.fg);
            int red = p.night ? p.a1 : 0xFFE53935;
            if (e.seconds) {
                float a = secondAngle(e);
                Paint s = Draw.stroke(red, R * 0.02f);
                s.setStrokeCap(Paint.Cap.BUTT);
                Draw.hand(c, cx, cy, a, R * 0.62f, R * 0.3f, s);
                c.drawCircle(Draw.px(cx, R * 0.62f, a), Draw.py(cy, R * 0.62f, a), R * 0.08f, Draw.fill(red));
            }
            c.drawCircle(cx, cy, R * 0.025f, Draw.fill(e.seconds ? red : p.fg));
            if (L.hasInfo) info(c, L.info, e);
            else Status.corner(c, b, Status.BOTH, e);
        }

        static void bar(Canvas c, float cx, float cy, float deg, float len, float tail, float wBase, float wTip, int color) {
            c.save();
            c.rotate(deg, cx, cy);
            Path s = Draw.p();
            s.moveTo(cx - wTip / 2, cy - len);
            s.lineTo(cx + wTip / 2, cy - len);
            s.lineTo(cx + wBase / 2, cy + tail);
            s.lineTo(cx - wBase / 2, cy + tail);
            s.close();
            c.drawPath(s, Draw.fill(color));
            c.restore();
        }
    }

    static final class Orbit extends Face {
        final Layout L = new Layout();
        final Matrix m = new Matrix();
        Orbit() { super("orbit", R.string.f_orbit); }

        @Override void draw(Canvas c, RectF b, Env e) {
            L.dial(b, e, 1f);
            float cx = L.cx, cy = L.cy, R = L.r;
            Palette p = e.p;
            float[] radii = {R * 0.36f, R * 0.64f, R * 0.92f};
            float[] angles = {hourAngle(e), minuteAngle(e), e.seconds ? secondAngle(e) : -1};
            int[] colors = {p.a1, p.a2, p.a3};
            float[] sizes = {R * 0.075f, R * 0.055f, R * 0.035f};
            for (int i = 0; i < 3; i++) {
                c.drawCircle(cx, cy, radii[i], Draw.stroke(p.fgFaint, R * 0.008f));
                if (angles[i] < 0) continue;
                float a = Math.max(0.5f, angles[i]);
                SweepGradient g = new SweepGradient(cx, cy, new int[]{Palette.alpha(colors[i], 0f), Palette.alpha(colors[i], 0.85f)},
                        new float[]{0f, a / 360f});
                m.setRotate(-90, cx, cy);
                g.setLocalMatrix(m);
                Paint s = Draw.stroke(colors[i], R * 0.022f);
                s.setShader(g);
                s.setStrokeCap(Paint.Cap.BUTT);
                Draw.tmp.set(cx - radii[i], cy - radii[i], cx + radii[i], cy + radii[i]);
                c.drawArc(Draw.tmp, -90, a, false, s);
                s.setShader(null);
                float x = Draw.px(cx, radii[i], angles[i]), y = Draw.py(cy, radii[i], angles[i]);
                c.drawCircle(x, y, sizes[i] * 1.9f, Draw.fill(Palette.alpha(colors[i], 0.14f)));
                c.drawCircle(x, y, sizes[i], Draw.fill(colors[i]));
            }
            c.drawCircle(cx, cy, R * 0.06f, Draw.fill(p.fg));
            if (L.hasInfo) info(c, L.info, e);
            else Status.corner(c, b, Status.BATTERY, e);
        }
    }

    static final class Rings extends Face {
        final Layout L = new Layout();
        Rings() { super("rings", R.string.f_rings); }

        @Override void draw(Canvas c, RectF b, Env e) {
            L.dial(b, e, 1f);
            float cx = L.cx, cy = L.cy, R = L.r;
            Palette p = e.p;
            float w = R * 0.12f, gap = R * 0.045f;
            float[] values = {
                    (e.hour() % 12 + e.minute() / 60f) / 12f,
                    (e.minute() + (e.seconds ? e.second() / 60f : 0)) / 60f,
                    e.second() / 60f};
            int[] colors = {p.a1, p.a2, p.a3};
            int count = e.seconds ? 3 : 2;
            for (int i = 0; i < count; i++) {
                float rr = R - w / 2 - i * (w + gap);
                Draw.tmp.set(cx - rr, cy - rr, cx + rr, cy + rr);
                c.drawCircle(cx, cy, rr, Draw.stroke(Palette.alpha(colors[i], 0.16f), w));
                float sweep = Math.max(0.5f, values[i] * 360f);
                c.drawArc(Draw.tmp, -90, sweep, false, Draw.stroke(colors[i], w));
            }
            float inner = R - count * (w + gap);
            String s = e.hh() + ":" + e.mm();
            TextPaint t = Draw.text(tf(e, Fonts.SEMIBOLD), 10, p.fg);
            Draw.fit(t, s, inner * 1.3f, inner * 0.42f);
            Draw.centered(c, s, cx, cy - inner * 0.08f, t);
            float big = t.getTextSize();
            t = Draw.text(tf(e, Fonts.TEXT_MEDIUM), Math.min(big * 0.32f, inner * 0.2f), p.fgDim);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.dateShort(), cx, cy + inner * 0.42f, t);
            t.setTextAlign(Paint.Align.LEFT);
            Status.draw(c, cx, cy + inner * 0.68f, Math.min(big * 0.28f, inner * 0.16f), Status.WEATHER, Status.CENTER, p.fgDim, e);
            if (L.hasInfo) info(c, L.info, e);
        }
    }

    static final class Radar extends Face {
        final Layout L = new Layout();
        final Matrix m = new Matrix();
        Radar() { super("radar", R.string.f_radar); }

        @Override void draw(Canvas c, RectF b, Env e) {
            L.dial(b, e, 1f);
            float cx = L.cx, cy = L.cy, R = L.r;
            Palette p = e.p;
            for (int i = 1; i <= 3; i++) c.drawCircle(cx, cy, R * i / 3f, Draw.stroke(p.fgFaint, R * 0.007f));
            c.drawLine(cx - R, cy, cx + R, cy, Draw.stroke(p.fgFaint, R * 0.005f));
            c.drawLine(cx, cy - R, cx, cy + R, Draw.stroke(p.fgFaint, R * 0.005f));
            float sweep = e.seconds ? secondAngle(e) : minuteAngle(e);
            SweepGradient g = new SweepGradient(cx, cy,
                    new int[]{0x00000000, 0x00000000, Palette.alpha(p.a1, 0.42f)}, new float[]{0f, 0.75f, 1f});
            m.setRotate(sweep - 90, cx, cy);
            g.setLocalMatrix(m);
            Paint f = Draw.fill(p.a1);
            f.setShader(g);
            c.drawCircle(cx, cy, R, f);
            f.setShader(null);
            Draw.hand(c, cx, cy, sweep, R, 0, Draw.stroke(p.a1, R * 0.012f));
            blip(c, cx, cy, R * 0.45f, hourAngle(e), R * 0.06f, p.a2);
            blip(c, cx, cy, R * 0.78f, minuteAngle(e), R * 0.045f, p.fg);
            TextPaint t = Draw.text(tf(e, Fonts.MONO), R * 0.1f, p.fgDim);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.hh() + ":" + e.mm(), cx, cy + R * 1.0f + t.getTextSize() * 1.2f, t);
            t.setTextAlign(Paint.Align.LEFT);
            if (L.hasInfo) info(c, L.info, e);
            else Status.corner(c, b, Status.BOTH, e);
        }

        static void blip(Canvas c, float cx, float cy, float r, float deg, float s, int color) {
            float x = Draw.px(cx, r, deg), y = Draw.py(cy, r, deg);
            c.drawCircle(x, y, s * 2.4f, Draw.stroke(Palette.alpha(color, 0.35f), s * 0.25f));
            c.drawCircle(x, y, s, Draw.fill(color));
        }
    }

    // ------------------------------------------------------------------ digital

    static final class Bold extends Face {
        Bold() { super("bold", R.string.f_bold); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            String s = e.hh() + ":" + e.mm();
            boolean wide = b.width() > b.height();
            TextPaint t = Draw.text(tf(e, Fonts.BLACK), 10, p.fg);
            t.setLetterSpacing(-0.02f);
            if (wide) Draw.fit(t, s, b.width() * 0.9f, b.height() * 0.58f);
            else Draw.fit(t, s, b.width() * 0.92f, b.height() * 0.3f);
            float tw = t.measureText(s);
            float cap = Draw.capHeight(t);
            float x = b.centerX() - tw / 2, base = b.centerY() + cap / 2 + b.height() * 0.04f;
            t.setShader(new LinearGradient(x, base - cap, x + tw, base, p.a1, p.a2, Shader.TileMode.CLAMP));
            c.drawText(s, x, base, t);
            t.setShader(null);
            TextPaint d = Draw.text(tf(e, Fonts.TEXT_MEDIUM), Math.max(12 * e.dp, cap * 0.13f), p.fgDim);
            String top = e.weekday() + " · " + e.dateLong() + (e.is24 ? "" : " · " + e.ampm());
            float ty = base - cap - d.getTextSize() * 1.2f;
            c.drawText(Draw.ellipsize(d, top, tw * 0.62f), x + cap * 0.04f, ty, d);
            Status.draw(c, x + tw, ty, d.getTextSize(), Status.BOTH, Status.RIGHT, p.fgDim, e);
        }
    }

    static final class Thin extends Face {
        Thin() { super("thin", R.string.f_thin); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            String s = e.hh() + ":" + e.mm();
            boolean wide = b.width() > b.height();
            TextPaint t = Draw.text(tf(e, Fonts.THIN), 10, p.fg);
            if (wide) Draw.fit(t, s, b.width() * 0.82f, b.height() * 0.5f);
            else Draw.fit(t, s, b.width() * 0.9f, b.height() * 0.26f);
            float cap = Draw.capHeight(t);
            float base = b.centerY() + cap / 2;
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(s, b.centerX(), base, t);
            t.setTextAlign(Paint.Align.LEFT);
            float small = Math.max(12 * e.dp, cap * 0.12f);
            TextPaint d = Draw.text(tf(e, Fonts.TEXT_MEDIUM), small, p.a1);
            d.setTextAlign(Paint.Align.CENTER);
            d.setLetterSpacing(0.12f);
            String top = (e.weekday() + "  " + e.dateLong()).toUpperCase();
            c.drawText(top, b.centerX(), base - cap - small * 1.6f, d);
            String bottom = lineBelow(e);
            if (bottom != null) {
                d.setColor(p.fgDim);
                d.setLetterSpacing(0);
                d.setTypeface(tf(e, Fonts.TEXT));
                c.drawText(Draw.ellipsize(d, bottom, b.width() * 0.8f), b.centerX(), base + small * 2.6f, d);
            }
            d.setTextAlign(Paint.Align.LEFT);
            d.setLetterSpacing(0);
            Status.corner(c, b, Status.BATTERY, e);
        }
    }

    /** "Next: 15:30 Meeting" or the weather, whichever is available. */
    static String lineBelow(Env e) {
        if (e.hub == null) return null;
        EventsRepo.Event ev = e.hub.events.next();
        if (ev != null) {
            String time = android.text.format.DateFormat.getTimeFormat(e.ctx).format(new java.util.Date(ev.begin));
            return time + "  ·  " + ev.title;
        }
        if (e.hub.weather.ready) {
            return Math.round(e.hub.weather.temp) + "°  ·  " + e.str(WeatherRepo.describe(e.hub.weather.code));
        }
        return null;
    }

    static final class Flip extends Face {
        String curH, curM, oldH, oldM;
        long flipH, flipM;
        static final long DUR = 640;

        Flip() { super("flip", R.string.f_flip); }

        @Override long tick(Env e) {
            if (e.uptime - flipH < DUR || e.uptime - flipM < DUR) return TICK_FRAME;
            return TICK_MINUTE;
        }

        @Override void draw(Canvas c, RectF b, Env e) {
            String h = e.hh(), m = e.mm();
            if (curH == null || e.preview) { curH = h; curM = m; oldH = h; oldM = m; flipH = flipM = 0; }
            if (!h.equals(curH)) { oldH = curH; curH = h; flipH = e.uptime; }
            if (!m.equals(curM)) { oldM = curM; curM = m; flipM = e.uptime; }
            boolean wide = b.width() > b.height();
            float cw, ch, gap;
            if (wide) {
                gap = b.width() * 0.035f;
                cw = Math.min(b.width() * 0.42f, b.height() * 0.84f / 1.02f);
                ch = cw * 1.02f;
            } else {
                gap = b.height() * 0.03f;
                ch = Math.min(b.height() * 0.4f, b.width() * 0.8f);
                cw = ch / 1.02f;
            }
            RectF r1 = new RectF(), r2 = new RectF();
            if (wide) {
                float total = cw * 2 + gap;
                float x = b.centerX() - total / 2, y = b.centerY() - ch / 2;
                r1.set(x, y, x + cw, y + ch);
                r2.set(x + cw + gap, y, x + total, y + ch);
            } else {
                float total = ch * 2 + gap;
                float x = b.centerX() - cw / 2, y = b.centerY() - total / 2;
                r1.set(x, y, x + cw, y + ch);
                r2.set(x, y + ch + gap, x + cw, y + total);
            }
            card(c, r1, curH, oldH, progress(e, flipH), e);
            card(c, r2, curM, oldM, progress(e, flipM), e);
            if (wide) {
                float ss = Math.max(12 * e.dp, (b.bottom - r1.bottom) * 0.32f);
                Status.draw(c, b.centerX(), Math.min(b.bottom, r1.bottom + ss * 2.2f), ss, Status.BOTH, Status.CENTER, e.p.fgDim, e);
            }
            if (!e.is24) {
                TextPaint t = Draw.text(tf(e, Fonts.TEXT_BOLD), ch * 0.07f, e.p.fgDim);
                c.drawText(e.ampm(), r1.left + ch * 0.07f, r1.top + ch * 0.13f, t);
            }
        }

        static float progress(Env e, long start) {
            if (start == 0) return 1;
            float t = (e.uptime - start) / (float) DUR;
            return Math.max(0, Math.min(1, t));
        }

        void card(Canvas c, RectF r, String now, String old, float t, Env e) {
            Palette p = e.p;
            int cardColor = Palette.mix(p.bg, p.fg, p.night ? 0.06f : 0.1f);
            float rad = r.width() * 0.09f;
            float mid = r.centerY();
            // static halves: new top, old bottom (or new when done)
            half(c, r, now, true, 1f, cardColor, rad, e, 0);
            half(c, r, t >= 1 ? now : old, false, 1f, cardColor, rad, e, 0);
            if (t < 1) {
                if (t < 0.5f) {
                    float s = 1 - t * 2;
                    half(c, r, old, true, s, cardColor, rad, e, (1 - s) * 0.5f);
                } else {
                    float s = (t - 0.5f) * 2;
                    half(c, r, now, false, s, cardColor, rad, e, (1 - s) * 0.5f);
                }
            }
            c.drawLine(r.left, mid, r.right, mid, Draw.stroke(p.bg, r.height() * 0.014f));
        }

        void half(Canvas c, RectF r, String s, boolean top, float scaleY, int color, float rad, Env e, float shade) {
            float mid = r.centerY();
            c.save();
            if (top) c.clipRect(r.left, r.top, r.right, mid);
            else c.clipRect(r.left, mid, r.right, r.bottom);
            c.scale(1, scaleY, r.centerX(), mid);
            c.drawRoundRect(r, rad, rad, Draw.fill(color));
            TextPaint t = Draw.text(tf(e, Fonts.SEMIBOLD), 10, e.p.fg);
            Draw.fit(t, "00", r.width() * 0.8f, r.height() * 0.56f);
            Draw.centered(c, s, r.centerX(), mid, t);
            if (shade > 0) c.drawRoundRect(r, rad, rad, Draw.fill(Palette.alpha(0xFF000000, shade)));
            c.restore();
        }
    }

    static final class Stack extends Face {
        Stack() { super("stack", R.string.f_stack); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            boolean wide = b.width() / b.height() > 1.3f;
            TextPaint t = Draw.text(tf(e, Fonts.BEBAS), 10, p.fg);
            float blockW = wide ? b.width() * 0.44f : b.width() * 0.8f;
            float blockH = wide ? b.height() * 0.82f : b.height() * 0.5f;
            Draw.fit(t, "00", blockW, blockH * 0.44f);
            float cap = Draw.capHeight(t);
            float lineGap = cap * 0.12f;
            float total = cap * 2 + lineGap;
            float x = wide ? b.left + b.width() * 0.08f : b.centerX() - t.measureText(e.hh().length() > 1 ? e.hh() : "00") / 2;
            float y0 = wide ? b.centerY() - total / 2 : b.top + b.height() * 0.1f;
            c.drawText(e.hh(), x, y0 + cap, t);
            t.setColor(p.a1);
            c.drawText(e.mm(), x, y0 + cap * 2 + lineGap, t);
            if (!e.is24) {
                TextPaint a = Draw.text(tf(e, Fonts.TEXT_BOLD), cap * 0.14f, p.fgDim);
                c.drawText(e.ampm(), x + t.measureText(e.mm()) + cap * 0.06f, y0 + cap * 2 + lineGap, a);
            }
            RectF info = new RectF();
            if (wide) info.set(b.left + b.width() * 0.55f, b.top + b.height() * 0.2f, b.right - b.width() * 0.05f, b.bottom - b.height() * 0.2f);
            else info.set(b.left + b.width() * 0.12f, y0 + total + b.height() * 0.06f, b.right - b.width() * 0.08f, b.bottom - b.height() * 0.05f);
            info(c, info, e);
        }
    }

    static final class Dots extends Face {
        static final String[] GLYPHS = {
                "01110100011001110101110011000101110", // 0
                "00100011000010000100001000010001110", // 1
                "01110100010000100010001000100011111", // 2
                "11111000100010000010000011000101110", // 3
                "00010001100101010010111110001000010", // 4
                "11111100001111000001000011000101110", // 5
                "00110010001000011110100011000101110", // 6
                "11111000010001000100010000100001000", // 7
                "01110100011000101110100011000101110", // 8
                "01110100011000101111000010001001100"  // 9
        };

        Dots() { super("dots", R.string.f_dots); }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            String s = e.hh() + ":" + e.mm();
            int cols = 0;
            for (int i = 0; i < s.length(); i++) cols += (s.charAt(i) == ':' ? 1 : 5) + (i > 0 ? 1 : 0);
            boolean wide = b.width() > b.height();
            float pitch = Math.min(b.width() * (wide ? 0.88f : 0.92f) / cols, b.height() * (wide ? 0.55f : 0.3f) / 7f);
            float w = cols * pitch, h = 7 * pitch;
            float x0 = b.centerX() - w / 2 + pitch / 2, y0 = b.centerY() - h / 2 + pitch / 2;
            int col = 0;
            Paint on = new Paint(Paint.ANTI_ALIAS_FLAG);
            on.setColor(p.a1);
            Paint off = Draw.fill(Palette.alpha(p.fg, p.night ? 0.05f : 0.07f));
            for (int i = 0; i < s.length(); i++) {
                if (i > 0) col++;
                char ch = s.charAt(i);
                if (ch == ':') {
                    for (int row = 0; row < 7; row++) {
                        boolean lit = row == 2 || row == 4;
                        c.drawCircle(x0 + col * pitch, y0 + row * pitch, pitch * (lit ? 0.38f : 0.3f), lit ? on : off);
                    }
                    col += 1;
                    continue;
                }
                String g = GLYPHS[ch - '0'];
                for (int row = 0; row < 7; row++) {
                    for (int k = 0; k < 5; k++) {
                        boolean lit = g.charAt(row * 5 + k) == '1';
                        c.drawCircle(x0 + (col + k) * pitch, y0 + row * pitch, pitch * (lit ? 0.38f : 0.3f), lit ? on : off);
                    }
                }
                col += 5;
            }
            float small = Math.max(11 * e.dp, pitch * 0.9f);
            TextPaint t = Draw.text(tf(e, Fonts.MONO), small, p.fgDim);
            t.setLetterSpacing(0.2f);
            c.drawText(e.dateShort().toUpperCase(), b.centerX() - w / 2, y0 - pitch * 1.6f - small * 0.2f, t);
            t.setLetterSpacing(0);
            Status.draw(c, b.centerX() + w / 2, y0 - pitch * 1.6f - small * 0.2f, small, Status.BATTERY, Status.RIGHT, p.fgDim, e);
            if (e.seconds) {
                float y = y0 + h + pitch * 0.6f;
                float sp = w / 60f;
                int sec = e.second();
                for (int i = 0; i < 60; i++) {
                    float x = b.centerX() - w / 2 + sp * (i + 0.5f);
                    c.drawCircle(x, y, sp * 0.22f, Draw.fill(i <= sec ? p.a2 : Palette.alpha(p.fg, 0.08f)));
                }
            }
        }
    }

    static final class Serif extends Face {
        Serif() { super("serif", R.string.f_serif); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            boolean wide = b.width() > b.height();
            TextPaint t = Draw.text(tf(e, Fonts.SERIF), 10, p.fg);
            String s = e.hh() + ":" + e.mm();
            if (wide) Draw.fit(t, s, b.width() * 0.72f, b.height() * 0.48f);
            else Draw.fit(t, s, b.width() * 0.88f, b.height() * 0.22f);
            float size = t.getTextSize();
            float cap = Draw.capHeight(t);
            float wH = t.measureText(e.hh());
            TextPaint col = new TextPaint(t);
            col.setTypeface(tf(e, Fonts.SERIF_ITALIC));
            col.setColor(p.a1);
            float wC = col.measureText(":");
            float wM = t.measureText(e.mm());
            float total = wH + wC + wM;
            float x = b.centerX() - total / 2, base = b.centerY() + cap / 2;
            c.drawText(e.hh(), x, base, t);
            c.drawText(":", x + wH, base, col);
            c.drawText(e.mm(), x + wH + wC, base, t);
            float small = Math.max(11 * e.dp, size * 0.075f);
            TextPaint d = Draw.text(tf(e, Fonts.TEXT_MEDIUM), small, p.fgDim);
            d.setTextAlign(Paint.Align.CENTER);
            d.setLetterSpacing(0.3f);
            String line = (e.weekday() + " · " + e.dateLong()).toUpperCase() + (e.is24 ? "" : "  " + e.ampm());
            c.drawText(Draw.ellipsize(d, line, b.width() * 0.9f), b.centerX(), base + small * 3.2f, d);
            d.setLetterSpacing(0);
            d.setTextAlign(Paint.Align.LEFT);
            Status.draw(c, b.centerX(), base + small * 5.6f, small * 1.1f, Status.WEATHER, Status.CENTER, p.fgDim, e);
        }
    }

    static final class Spelled extends Face {
        Spelled() { super("words", R.string.f_words); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            String[] lines = Words.time(e.locale, e.is24 ? e.hour() : e.displayHour(), e.minute());
            boolean wide = b.width() > b.height();
            float maxW = b.width() * (wide ? 0.84f : 0.88f);
            TextPaint h = Draw.text(tf(e, Fonts.WIDE_BOLD), 10, p.fg);
            TextPaint m = new TextPaint(h);
            m.setTypeface(tf(e, Fonts.WIDE_LIGHT));
            m.setColor(p.a1);
            float sizeLimit = b.height() * (wide ? 0.2f : 0.09f);
            Draw.fitWidth(h, lines[0], maxW, sizeLimit);
            Draw.fitWidth(m, lines[1], maxW, sizeLimit);
            float sz = Math.min(h.getTextSize(), m.getTextSize() * 1.25f);
            h.setTextSize(sz);
            m.setTextSize(Math.min(m.getTextSize(), sz));
            float total = h.getTextSize() + m.getTextSize() * 1.15f;
            float x = b.centerX() - maxW / 2;
            float y = b.centerY() - total / 2 + h.getTextSize() * 0.8f;
            c.drawText(lines[0], x, y, h);
            c.drawText(lines[1], x, y + m.getTextSize() * 1.2f, m);
            TextPaint d = Draw.text(tf(e, Fonts.TEXT_MEDIUM), Math.max(11 * e.dp, sz * 0.2f), p.fgDim);
            c.drawText(e.weekday() + ", " + e.dateLong(), x, y - h.getTextSize() * 1.05f, d);
            Status.draw(c, x, y + m.getTextSize() * 1.2f + d.getTextSize() * 2.6f, d.getTextSize(), Status.BOTH, Status.LEFT, p.fgDim, e);
        }
    }

    static final class Split extends Face {
        Split() { super("split", R.string.f_split); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF b, Env e) {
            Palette p = e.p;
            boolean wide = b.width() > b.height();
            TextPaint t = Draw.text(tf(e, Fonts.BLACK), 10, p.fg);
            String hh = e.hh(), mm = e.mm();
            if (wide) Draw.fit(t, hh + mm, b.width() * 0.9f, b.height() * 0.66f);
            else Draw.fit(t, "00", b.width() * 0.84f, b.height() * 0.34f);
            float cap = Draw.capHeight(t);
            float wH = t.measureText(hh), wM = t.measureText(mm);
            float overlap = cap * 0.04f;
            float xH, yH, xM, yM;
            if (wide) {
                float total = wH + wM - overlap;
                xH = b.centerX() - total / 2;
                xM = xH + wH - overlap;
                yH = yM = b.centerY() + cap / 2;
            } else {
                xH = b.centerX() - wH / 2;
                xM = b.centerX() - wM / 2;
                yH = b.centerY() - cap * 0.04f;
                yM = yH + cap * 1.06f;
            }
            TextPaint o = new TextPaint(t);
            o.setStyle(Paint.Style.STROKE);
            o.setStrokeWidth(Math.max(1.5f * e.dp, cap * 0.018f));
            o.setColor(p.fg);
            c.drawText(hh, xH, yH, o);
            t.setShader(new LinearGradient(xM, yM - cap, xM + wM, yM, p.a1, p.a3, Shader.TileMode.CLAMP));
            c.drawText(mm, xM, yM, t);
            t.setShader(null);
            TextPaint d = Draw.text(tf(e, Fonts.TEXT_MEDIUM), Math.max(11 * e.dp, cap * 0.1f), p.fgDim);
            String line = e.dateShort() + (e.is24 ? "" : " · " + e.ampm());
            float ly = (wide ? yH : yM) + d.getTextSize() * 2.2f;
            c.drawText(line, wide ? xH : b.left + b.width() * 0.08f, ly, d);
            Status.draw(c, wide ? xM + wM : b.right - b.width() * 0.08f, ly, d.getTextSize(), Status.BATTERY, Status.RIGHT, p.fgDim, e);
        }
    }

    private Clocks() {}
}
