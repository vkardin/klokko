package io.github.vkardin.klokko;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/** Air raid alert and power outage screens and widgets. */
final class Ua {
    static final int RED = 0xFFFF3B30, GREEN = 0xFF34C77B, AMBER = 0xFFFFB020, YELLOW = 0xFFFFD54A;

    static List<Face> faces() {
        List<Face> l = new ArrayList<>();
        l.add(new Overview());
        l.add(new AlertFace());
        l.add(new OutageFace());
        return l;
    }

    static String since(Env e, long epoch) {
        if (epoch <= 0) return "";
        long min = Math.max(0, (System.currentTimeMillis() - epoch) / 60000);
        if (min < 60) return min + " " + e.str(R.string.unit_min);
        return (min / 60) + " " + e.str(R.string.unit_hour) + " " + (min % 60) + " " + e.str(R.string.unit_min);
    }

    static String dur(Env e, int min) {
        if (min < 60) return min + " " + e.str(R.string.unit_min);
        return (min / 60) + " " + e.str(R.string.unit_hour) + (min % 60 > 0 ? " " + (min % 60) + " " + e.str(R.string.unit_min) : "");
    }

    static String regionShort(Env e) {
        String r = Prefs.str(e.ctx, Prefs.ALERT_REGION, "Дніпропетровська область");
        return r.replace(" область", " обл.");
    }

    /** One line under the overview: the threat type, places, or which regions are under alert. */
    static String reason(Env e) {
        UaRepo ua = e.hub.ua;
        if (ua.alert && !ua.types.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String t : ua.types) { if (sb.length() > 0) sb.append(", "); sb.append(e.str(UaRepo.typeName(t))); }
            if (!ua.places.isEmpty()) {
                sb.append(" · ");
                for (int i = 0; i < Math.min(3, ua.places.size()); i++) { if (i > 0) sb.append(", "); sb.append(ua.places.get(i)); }
                if (ua.places.size() > 3) sb.append(" +").append(ua.places.size() - 3);
            }
            return sb.toString();
        }
        List<String> regs = ua.alertRegions();
        if (!ua.alertReady) return e.str(R.string.loading);
        if (!ua.alert && !ua.places.isEmpty()) {
            // only parts of my region: name them, the region itself stays calm
            StringBuilder sb = new StringBuilder(e.str(R.string.alert_in)).append(' ');
            for (int i = 0; i < Math.min(3, ua.places.size()); i++) { if (i > 0) sb.append(", "); sb.append(ua.places.get(i)); }
            if (ua.places.size() > 3) sb.append(" +").append(ua.places.size() - 3);
            return sb.toString();
        }
        if (regs.isEmpty()) return e.str(R.string.all_calm);
        StringBuilder sb = new StringBuilder(e.str(R.string.alert_in) + " " + regs.size() + " " + e.str(R.string.regions_word) + ": ");
        for (int i = 0; i < Math.min(5, regs.size()); i++) { if (i > 0) sb.append(", "); sb.append(regs.get(i)); }
        if (regs.size() > 5) sb.append(" +").append(regs.size() - 5);
        return sb.toString();
    }

    // ------------------------------------------------------------------ overview: map, alert and power together

    static final class Overview extends Face {
        Overview() { super("ua_overview", R.string.u_overview); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            Palette p = e.p;
            UaRepo ua = e.hub.ua;
            boolean wide = r.width() > r.height() * 1.15f;
            float s = Math.min(r.width(), r.height());
            float foot = Math.max(13 * e.dp, s * 0.038f);
            RectF body = new RectF(r.left, r.top, r.right, r.bottom - foot * 2.2f);
            RectF map, info;
            if (wide) {
                map = new RectF(body.left, body.top, body.left + body.width() * 0.52f, body.bottom);
                info = new RectF(map.right + body.width() * 0.05f, body.top, body.right, body.bottom);
            } else {
                map = new RectF(body.left, body.top, body.right, body.top + body.width() / UaMap.aspect());
                info = new RectF(body.left, map.bottom + s * 0.06f, body.right, body.bottom);
            }
            UaMap.draw(c, map, e);
            // alert block
            boolean on = ua.alert;
            int col = p.night ? (on ? 0xFFD0302A : p.fgDim) : on ? RED : GREEN;
            float h1 = Math.min(info.height() * 0.085f, info.width() * 0.085f);
            float y = info.top + h1 * 1.2f;
            c.drawCircle(info.left + h1 * 0.4f, y - h1 * 0.36f, h1 * 0.36f, Draw.fill(col));
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), h1, p.fg);
            String title = e.str(!ua.alertReady ? R.string.loading : on ? R.string.alert_on : R.string.alert_off);
            Draw.fitWidth(t, title, info.width() - h1 * 1.2f, h1);
            c.drawText(title, info.left + h1 * 1.2f, y, t);
            TextPaint sub = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), h1 * 0.6f, p.fgDim);
            String line = regionShort(e) + (ua.alertSince > 0 ? "  ·  " + e.str(on ? R.string.alert_for : R.string.alert_calm_for) + " " + since(e, ua.alertSince) : "");
            c.drawText(Draw.ellipsize(sub, line, info.width()), info.left, y + h1 * 1.05f, sub);
            // power block
            float py = y + h1 * 2.6f;
            c.drawLine(info.left, py - h1 * 0.8f, info.right, py - h1 * 0.8f, Draw.stroke(p.fgFaint, 1 * e.dp));
            if (Prefs.bool(e.ctx, Prefs.OUTAGES, true)) {
                if (!ua.outageReady) {
                    c.drawText(e.str(ua.outageError != null ? R.string.network_error : R.string.loading), info.left, py + h1 * 0.6f, sub);
                } else {
                    int st = ua.state();
                    int sc = stateColor(st, e);
                    TextPaint pw = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), h1, sc);
                    String head = e.str(st == 0 ? R.string.power_on : st == 1 ? R.string.power_off : R.string.power_maybe);
                    Draw.fitWidth(pw, head, info.width() * 0.62f, h1);
                    c.drawText(head, info.left, py + h1 * 0.6f, pw);
                    TextPaint g = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), h1 * 0.55f, p.fgDim);
                    g.setTextAlign(Paint.Align.RIGHT);
                    c.drawText(e.str(R.string.group) + " " + Prefs.str(e.ctx, Prefs.OUTAGE_GROUP, "4.1"), info.right, py + h1 * 0.5f, g);
                    g.setTextAlign(Paint.Align.LEFT);
                    int left = ua.minutesToChange();
                    TextPaint cd = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), h1 * 1.9f, p.fg);
                    String cnt = left < 0 ? "—" : dur(e, left);
                    Draw.fitWidth(cd, cnt, info.width(), h1 * 1.9f);
                    float cy = py + h1 * 0.6f + Draw.capHeight(cd) + h1 * 0.5f;
                    c.drawText(cnt, info.left, cy, cd);
                    sub.setColor(p.fgDim);
                    c.drawText(left < 0 ? e.str(R.string.no_outages_today) : e.str(st == 0 ? R.string.until_off : R.string.until_on),
                            info.left, cy + h1 * 0.85f, sub);
                    float sh = Math.max(10 * e.dp, h1 * 0.55f);
                    float sy = Math.min(info.bottom - sh * 1.6f, cy + h1 * 1.5f);
                    strip(c, info.left, sy, info.width(), sh, ua.today, UaRepo.nowMin(), e);
                    TextPaint hh = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), sh * 0.75f, p.fgDim);
                    for (int i = 0; i <= 24; i += 6) {
                        float lx = info.left + info.width() * i / 24f;
                        hh.setTextAlign(i == 0 ? Paint.Align.LEFT : i == 24 ? Paint.Align.RIGHT : Paint.Align.CENTER);
                        c.drawText(Env.two(i % 24 == 0 && i > 0 ? 24 : i), lx, sy + sh * 2.3f, hh);
                    }
                    hh.setTextAlign(Paint.Align.LEFT);
                }
            }
            // footer: reason
            TextPaint f = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), foot, on ? Palette.alpha(col, 0.95f) : p.fgDim);
            c.drawText(Draw.ellipsize(f, reason(e), r.width() * 0.8f), r.left, r.bottom - foot * 0.3f, f);
            TextPaint tm = Draw.text(Fonts.get(e.ctx, Fonts.SEMIBOLD), foot * 1.2f, p.fgDim);
            tm.setTextAlign(Paint.Align.RIGHT);
            c.drawText(e.hh() + ":" + e.mm(), r.right, r.bottom - foot * 0.3f, tm);
            tm.setTextAlign(Paint.Align.LEFT);
        }
    }

    // ------------------------------------------------------------------ alert page

    static final class AlertFace extends Face {
        AlertFace() { super("ua_alert", R.string.u_alert); }

        @Override long tick(Env e) {
            if (e.hub != null && e.hub.ua.alert && (!e.p.night || e.smooth)) return TICK_FRAME;
            return e.seconds ? TICK_SECOND : TICK_MINUTE;
        }

        @Override void draw(Canvas c, RectF r, Env e) {
            Palette p = e.p;
            UaRepo ua = e.hub.ua;
            float s = Math.min(r.width(), r.height());
            boolean on = ua.alert;
            int col = on ? RED : GREEN;
            if (p.night) col = on ? 0xFFD0302A : 0xFF2A8A55;
            float pulse = on ? 0.5f + 0.5f * (float) Math.sin(e.uptime / 1000.0 * Math.PI) : 0.4f;
            Paint f = Draw.fill(col);
            float RAD = Math.max(r.width(), r.height()) * 0.7f;
            f.setShader(new RadialGradient(r.centerX(), r.centerY(), RAD,
                    Palette.alpha(col, (on ? 0.25f + 0.2f * pulse : 0.12f) * (p.night ? 0.5f : 1f)), 0x00000000, Shader.TileMode.CLAMP));
            c.drawCircle(r.centerX(), r.centerY(), RAD, f);
            f.setShader(null);
            float cy = r.centerY() - s * 0.08f;
            // symbol: siren rings or shield check
            float ic = s * 0.11f;
            float ix = r.centerX();
            float iy = r.top + s * 0.16f;
            if (on) {
                for (int i = 1; i <= 3; i++) {
                    c.drawCircle(ix, iy, ic * (0.4f + i * 0.35f + pulse * 0.15f),
                            Draw.stroke(Palette.alpha(col, 0.7f / i), s * 0.008f));
                }
                c.drawCircle(ix, iy, ic * 0.38f, Draw.fill(col));
            } else {
                c.drawCircle(ix, iy, ic * 0.7f, Draw.stroke(col, s * 0.012f));
                android.graphics.Path ck = Draw.p();
                ck.moveTo(ix - ic * 0.3f, iy);
                ck.lineTo(ix - ic * 0.06f, iy + ic * 0.24f);
                ck.lineTo(ix + ic * 0.34f, iy - ic * 0.22f);
                c.drawPath(ck, Draw.stroke(col, s * 0.014f));
            }
            String title = e.str(!ua.alertReady ? R.string.loading : on ? R.string.alert_on : R.string.alert_off);
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.WIDE_BOLD), s * 0.1f, on ? (p.night ? p.fg : 0xFFFFFFFF) : p.fg);
            Draw.fitWidth(t, title.toUpperCase(), r.width() * 0.92f, s * 0.1f);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(title.toUpperCase(), r.centerX(), cy + s * 0.08f, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), s * 0.05f, Palette.alpha(col, 0.95f));
            t.setTextAlign(Paint.Align.CENTER);
            String sub = regionShort(e);
            if (ua.alertSince > 0) sub += "  ·  " + e.str(on ? R.string.alert_for : R.string.alert_calm_for) + " " + since(e, ua.alertSince);
            c.drawText(sub, r.centerX(), cy + s * 0.2f, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.SEMIBOLD), s * 0.12f, p.fgDim);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.hh() + ":" + e.mm(), r.centerX(), r.bottom - s * 0.06f, t);
            t.setTextAlign(Paint.Align.LEFT);
            if (on) {
                TextPaint h = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.04f, p.fgDim);
                h.setTextAlign(Paint.Align.CENTER);
                c.drawText(e.str(R.string.alert_hint), r.centerX(), cy + s * 0.3f, h);
                h.setTextAlign(Paint.Align.LEFT);
            }
        }
    }

    // ------------------------------------------------------------------ outage page

    /** 24-hour strip with off/maybe slots and a now marker. */
    static void strip(Canvas c, float x, float y, float w, float h, List<UaRepo.Slot> slots, int nowMin, Env e) {
        Palette p = e.p;
        Draw.tmp.set(x, y, x + w, y + h);
        c.drawRoundRect(Draw.tmp, h / 2, h / 2, Draw.fill(Palette.alpha(p.night ? p.fg : YELLOW, p.night ? 0.25f : 0.85f)));
        c.save();
        c.clipRect(x, y, x + w, y + h);
        for (UaRepo.Slot s : slots) {
            float a = x + w * s.from / 1440f, b = x + w * Math.min(1440, s.to) / 1440f;
            Draw.tmp.set(a, y, b, y + h);
            c.drawRect(Draw.tmp, Draw.fill(s.maybe ? Palette.alpha(0xFF8A8A8A, 0.75f) : 0xFF2A2A30));
        }
        c.restore();
        for (int hr = 6; hr < 24; hr += 6) {
            float lx = x + w * hr / 24f;
            c.drawLine(lx, y + h, lx, y + h * 1.35f, Draw.stroke(p.fgFaint, 1 * e.dp));
        }
        if (nowMin >= 0) {
            float nx = x + w * nowMin / 1440f;
            c.drawLine(nx, y - h * 0.35f, nx, y + h * 1.35f, Draw.stroke(p.fg, 2 * e.dp));
        }
    }

    static int stateColor(int st, Env e) {
        if (e.p.night) return st == 0 ? e.p.fg : e.p.a1;
        return st == 0 ? YELLOW : st == 1 ? 0xFF8C8CA0 : AMBER;
    }

    static final class OutageFace extends Face {
        OutageFace() { super("ua_outage", R.string.u_outage); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            Palette p = e.p;
            UaRepo ua = e.hub.ua;
            float s = Math.min(r.width(), r.height());
            String group = Prefs.str(e.ctx, Prefs.OUTAGE_GROUP, "4.1");
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), s * 0.045f, p.a1);
            t.setLetterSpacing(0.1f);
            c.drawText((e.str(R.string.u_outage) + " · " + e.str(R.string.group) + " " + group).toUpperCase(), r.left, r.top + s * 0.05f, t);
            t.setLetterSpacing(0);
            t = Draw.text(Fonts.get(e.ctx, Fonts.SEMIBOLD), s * 0.07f, p.fgDim);
            t.setTextAlign(Paint.Align.RIGHT);
            c.drawText(e.hh() + ":" + e.mm(), r.right, r.top + s * 0.06f, t);
            t.setTextAlign(Paint.Align.LEFT);
            if (!ua.outageReady) {
                Widgets.hint(c, new RectF(r.left, r.top + s * 0.2f, r.right, r.bottom),
                        e.str(ua.outageError != null ? R.string.network_error : R.string.loading), e);
                return;
            }
            int st = ua.state();
            int col = stateColor(st, e);
            String head = e.str(st == 0 ? R.string.power_on : st == 1 ? R.string.power_off : R.string.power_maybe);
            TextPaint big = Draw.text(Fonts.get(e.ctx, Fonts.WIDE_BOLD), s * 0.13f, col);
            Draw.fitWidth(big, head, r.width() * 0.95f, s * 0.13f);
            float y = r.top + s * 0.27f;
            c.drawText(head, r.left, y, big);
            int left = ua.minutesToChange();
            TextPaint sub = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), s * 0.055f, p.fg);
            String next = left < 0 ? e.str(R.string.no_outages_today)
                    : e.str(st == 0 ? R.string.off_in : R.string.on_in) + " " + dur(e, left);
            c.drawText(next, r.left, y + s * 0.1f, sub);
            if (ua.emergency) {
                sub.setColor(RED);
                c.drawText(e.str(R.string.emergency), r.left, y + s * 0.18f, sub);
            }
            float sh = Math.max(14 * e.dp, s * 0.06f);
            float sy = r.bottom - sh * 4.4f;
            TextPaint lab = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.04f, p.fgDim);
            c.drawText(e.str(R.string.today), r.left, sy - sh * 0.5f, lab);
            strip(c, r.left, sy, r.width(), sh, ua.today, UaRepo.nowMin(), e);
            c.drawText(e.str(R.string.tomorrow_cap) + (ua.tomorrow.isEmpty() ? " · " + e.str(R.string.not_published) : ""), r.left, sy + sh * 2.6f, lab);
            strip(c, r.left, sy + sh * 3.0f, r.width(), sh, ua.tomorrow, -1, e);
        }
    }

    // ------------------------------------------------------------------ widgets

    static final class AlertWidget extends Face {
        AlertWidget() { super("alert", R.string.u_alert); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = Widgets.inner(c, r, e);
            UaRepo ua = e.hub.ua;
            boolean on = ua.alert;
            int col = e.p.night ? e.p.a1 : on ? RED : GREEN;
            float y = Widgets.title(c, in, e.str(R.string.u_alert), col, e);
            float s = Math.min(in.width(), in.height());
            c.drawCircle(in.left + s * 0.08f, y + s * 0.12f, s * 0.06f, Draw.fill(col));
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), s * 0.13f, e.p.fg);
            String title = e.str(!ua.alertReady ? R.string.loading : on ? R.string.alert_on : R.string.alert_off);
            Draw.fitWidth(t, title, in.width() - s * 0.22f, s * 0.13f);
            c.drawText(title, in.left + s * 0.2f, y + s * 0.17f, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.08f, e.p.fgDim);
            c.drawText(Draw.ellipsize(t, regionShort(e), in.width()), in.left, y + s * 0.38f, t);
            if (ua.alertSince > 0)
                c.drawText(e.str(on ? R.string.alert_for : R.string.alert_calm_for) + " " + since(e, ua.alertSince), in.left, y + s * 0.52f, t);
        }
    }

    static final class OutageWidget extends Face {
        OutageWidget() { super("outage", R.string.u_outage); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = Widgets.inner(c, r, e);
            UaRepo ua = e.hub.ua;
            float y = Widgets.title(c, in, e.str(R.string.u_outage) + " · " + Prefs.str(e.ctx, Prefs.OUTAGE_GROUP, "4.1"), e.p.a1, e);
            if (!ua.outageReady) { Widgets.hint(c, new RectF(in.left, y, in.right, in.bottom), e.str(R.string.loading), e); return; }
            float s = Math.min(in.width(), in.height());
            int st = ua.state();
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), s * 0.14f, stateColor(st, e));
            String head = e.str(st == 0 ? R.string.power_on : st == 1 ? R.string.power_off : R.string.power_maybe);
            Draw.fitWidth(t, head, in.width(), s * 0.14f);
            c.drawText(head, in.left, y + s * 0.14f, t);
            int left = ua.minutesToChange();
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), s * 0.08f, e.p.fg);
            c.drawText(left < 0 ? e.str(R.string.no_outages_today) : e.str(st == 0 ? R.string.off_in : R.string.on_in) + " " + dur(e, left),
                    in.left, y + s * 0.3f, t);
            float sh = Math.max(10 * e.dp, s * 0.07f);
            strip(c, in.left, in.bottom - sh * 1.6f, in.width(), sh, ua.today, UaRepo.nowMin(), e);
        }
    }

    static final class RatesWidget extends Face {
        RatesWidget() { super("rates", R.string.w_rates); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = Widgets.inner(c, r, e);
            UaRepo ua = e.hub.ua;
            float y = Widgets.title(c, in, e.str(R.string.w_rates), e.p.a1, e);
            if (!ua.ratesReady) { Widgets.hint(c, new RectF(in.left, y, in.right, in.bottom), e.str(R.string.loading), e); return; }
            float rowH = (in.bottom - y) / 2.4f;
            row(c, in, y, rowH, "$", "USD", ua.usd, e);
            row(c, in, y + rowH, rowH, "€", "EUR", ua.eur, e);
            TextPaint n = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), rowH * 0.2f, e.p.fgDim);
            c.drawText(e.str(R.string.rates_source), in.left, in.bottom, n);
        }

        static void row(Canvas c, RectF in, float y, float h, String sym, String code, float v, Env e) {
            float cs = h * 0.6f;
            c.drawCircle(in.left + cs / 2, y + h / 2, cs / 2, Draw.fill(Palette.alpha(e.p.a2, 0.18f)));
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), cs * 0.5f, e.p.a2);
            Draw.centered(c, sym, in.left + cs / 2, y + h / 2, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), h * 0.28f, e.p.fgDim);
            c.drawText(code, in.left + cs * 1.4f, y + h * 0.6f, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.SEMIBOLD), h * 0.45f, e.p.fg);
            t.setTextAlign(Paint.Align.RIGHT);
            c.drawText(String.format(e.locale, "%.2f ₴", v), in.right, y + h * 0.66f, t);
            t.setTextAlign(Paint.Align.LEFT);
        }
    }

    static final class AirWidget extends Face {
        AirWidget() { super("air", R.string.w_air); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = Widgets.inner(c, r, e);
            UaRepo ua = e.hub.ua;
            float y = Widgets.title(c, in, e.str(R.string.w_air), e.p.a1, e);
            if (!e.hub.weather.configured()) { Widgets.hint(c, new RectF(in.left, y, in.right, in.bottom), e.str(R.string.hint_weather), e); return; }
            if (ua.aqi < 0) { Widgets.hint(c, new RectF(in.left, y, in.right, in.bottom), e.str(R.string.loading), e); return; }
            float s = Math.min(in.width(), in.bottom - y);
            int col = e.p.night ? e.p.a1 : UaRepo.aqiColor(ua.aqi);
            float RAD = s * 0.36f, cx = in.left + RAD + s * 0.02f, cy = y + RAD + s * 0.05f;
            c.drawCircle(cx, cy, RAD, Draw.stroke(Palette.alpha(col, 0.2f), RAD * 0.16f));
            Draw.tmp.set(cx - RAD, cy - RAD, cx + RAD, cy + RAD);
            c.drawArc(Draw.tmp, 135, 270 * Math.min(1, ua.aqi / 100f), false, Draw.stroke(col, RAD * 0.16f));
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.SEMIBOLD), RAD * 0.6f, e.p.fg);
            Draw.centered(c, String.valueOf(ua.aqi), cx, cy, t);
            float tx = cx + RAD * 1.4f;
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), s * 0.12f, col);
            c.drawText(Draw.ellipsize(t, e.str(UaRepo.aqiName(ua.aqi)), in.right - tx), tx, cy - s * 0.02f, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.09f, e.p.fgDim);
            c.drawText(String.format(e.locale, "PM2.5 %.0f µg/m³", ua.pm25), tx, cy + s * 0.13f, t);
        }
    }

    private Ua() {}
}
