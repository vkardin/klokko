package io.github.vkardin.klokko;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.format.DateFormat;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

/** Widgets for the two-panel smart stack page. */
final class Widgets {

    static List<Face> all() {
        List<Face> l = new ArrayList<>();
        l.add(new MiniClock());
        l.add(new Month());
        l.add(new Agenda());
        l.add(new Battery());
        l.add(new Sys());
        l.add(new Weather());
        l.add(new Notifs());
        l.add(new World());
        l.add(new MiniMedia());
        l.add(new Alarm());
        l.add(new SunMoon());
        l.add(new DayBar());
        l.add(new Photo());
        l.add(new Delivery.Widget());
        l.add(new Ua.AlertWidget());
        l.add(new Ua.OutageWidget());
        l.add(new Ua.RatesWidget());
        l.add(new Ua.AirWidget());
        return l;
    }

    /** Inner content area of a card. */
    static RectF inner(Canvas c, RectF r, Env e) {
        Draw.card(c, r, e);
        float pad = Math.min(r.width(), r.height()) * 0.09f;
        RectF in = new RectF(r.left + pad, r.top + pad, r.right - pad, r.bottom - pad);
        return in;
    }

    static float title(Canvas c, RectF in, String s, int color, Env e) {
        float size = Math.min(in.height() * 0.085f, in.width() * 0.09f);
        TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), size, color);
        t.setLetterSpacing(0.08f);
        c.drawText(Draw.ellipsize(t, s.toUpperCase(), in.width()), in.left, in.top + size, t);
        t.setLetterSpacing(0);
        return in.top + size * 1.9f;
    }

    static void hint(Canvas c, RectF in, String s, Env e) {
        float size = Math.min(in.height() * 0.075f, in.width() * 0.07f);
        TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), size, e.p.fgDim);
        android.text.StaticLayout sl = android.text.StaticLayout.Builder
                .obtain(s, 0, s.length(), t, (int) in.width()).setMaxLines(5).build();
        c.save();
        c.translate(in.left, in.centerY() - sl.getHeight() / 2f);
        sl.draw(c);
        c.restore();
    }

    // ------------------------------------------------------------------ clock

    static final class MiniClock extends Face {
        final Clocks.Minimal minimal = new Clocks.Minimal();
        MiniClock() { super("clock", R.string.w_clock); }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = inner(c, r, e);
            boolean info = e.info;
            e.info = false;
            minimal.draw(c, in, e);
            e.info = info;
        }
    }

    // ------------------------------------------------------------------ calendar month

    static final class Month extends Face {
        Month() { super("calendar", R.string.w_calendar); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = inner(c, r, e);
            Palette p = e.p;
            String month = DateFormat.format("LLLL", e.now).toString();
            float y = title(c, in, month, p.a1, e);
            Calendar cal = (Calendar) e.now.clone();
            int today = cal.get(Calendar.DAY_OF_MONTH);
            cal.set(Calendar.DAY_OF_MONTH, 1);
            int first = cal.getFirstDayOfWeek();
            int offset = (cal.get(Calendar.DAY_OF_WEEK) - first + 7) % 7;
            int days = cal.getActualMaximum(Calendar.DAY_OF_MONTH);
            int rows = (offset + days + 6) / 7;
            float cw = in.width() / 7f;
            float ch = (in.bottom - y) / (rows + 1);
            float size = Math.min(cw, ch) * 0.46f;
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), size, p.fgDim);
            t.setTextAlign(Paint.Align.CENTER);
            Calendar wd = (Calendar) cal.clone();
            for (int i = 0; i < 7; i++) {
                wd.set(Calendar.DAY_OF_WEEK, (first - 1 + i) % 7 + 1);
                String n = DateFormat.format("EEEEE", wd).toString().toUpperCase();
                c.drawText(n, in.left + cw * (i + 0.5f), y + ch * 0.5f + size * 0.35f, t);
            }
            t.setTypeface(Fonts.get(e.ctx, Fonts.TEXT));
            for (int d = 1; d <= days; d++) {
                int idx = offset + d - 1;
                int row = idx / 7, colI = idx % 7;
                float cx = in.left + cw * (colI + 0.5f);
                float cy = y + ch * (row + 1.5f);
                if (d == today) {
                    c.drawCircle(cx, cy, Math.min(cw, ch) * 0.46f, Draw.fill(p.a1));
                    t.setColor(p.bg);
                    t.setTypeface(Fonts.get(e.ctx, Fonts.TEXT_BOLD));
                } else {
                    boolean weekend = isWeekend(first, colI);
                    t.setColor(weekend ? p.fgDim : p.fg);
                    t.setTypeface(Fonts.get(e.ctx, Fonts.TEXT));
                }
                c.drawText(String.valueOf(d), cx, cy + size * 0.36f, t);
            }
            t.setTextAlign(Paint.Align.LEFT);
        }

        static boolean isWeekend(int firstDay, int col) {
            int dow = (firstDay - 1 + col) % 7 + 1;
            return dow == Calendar.SATURDAY || dow == Calendar.SUNDAY;
        }
    }

    // ------------------------------------------------------------------ agenda

    static final class Agenda extends Face {
        Agenda() { super("events", R.string.w_events); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = inner(c, r, e);
            Palette p = e.p;
            float y = title(c, in, e.str(R.string.w_events), p.a1, e);
            if (e.hub == null || !e.hub.events.allowed()) {
                hint(c, new RectF(in.left, y, in.right, in.bottom), e.str(R.string.hint_calendar), e);
                return;
            }
            List<EventsRepo.Event> list = e.hub.events.items;
            if (list.isEmpty()) {
                float size = Math.min(in.height() * 0.1f, in.width() * 0.1f);
                TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), size, p.fgDim);
                c.drawText(e.str(R.string.no_events), in.left, y + size * 1.2f, t);
                return;
            }
            float rowH = Math.max((in.bottom - y) / 4f, 0);
            float size = Math.min(rowH * 0.3f, in.width() * 0.075f);
            TextPaint title = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), size, p.fg);
            TextPaint time = new TextPaint(title);
            time.setTypeface(Fonts.get(e.ctx, Fonts.TEXT));
            time.setTextSize(size * 0.82f);
            time.setColor(p.fgDim);
            java.text.DateFormat tf = DateFormat.getTimeFormat(e.ctx);
            Calendar today = Calendar.getInstance();
            int n = 0;
            for (EventsRepo.Event ev : list) {
                if (n >= 4 || y + rowH > in.bottom + 1) break;
                Draw.tmp.set(in.left, y + rowH * 0.14f, in.left + size * 0.28f, y + rowH * 0.86f);
                c.drawRoundRect(Draw.tmp, size * 0.14f, size * 0.14f, Draw.fill(p.night ? p.fgDim : ev.color));
                float x = in.left + size * 0.9f;
                c.drawText(Draw.ellipsize(title, ev.title, in.right - x), x, y + rowH * 0.45f, title);
                String when;
                Calendar bc = Calendar.getInstance();
                bc.setTimeInMillis(ev.begin);
                boolean isToday = bc.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR);
                if (ev.allDay) when = e.str(R.string.all_day);
                else when = tf.format(new Date(ev.begin)) + " – " + tf.format(new Date(ev.end));
                if (!isToday && !ev.allDay) when = e.str(R.string.tomorrow) + ", " + when;
                c.drawText(Draw.ellipsize(time, when, in.right - x), x, y + rowH * 0.82f, time);
                y += rowH;
                n++;
            }
        }
    }

    // ------------------------------------------------------------------ battery

    static final class Battery extends Face {
        Battery() { super("battery", R.string.w_battery); }

        @Override long tick(Env e) { return 5000; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = inner(c, r, e);
            Palette p = e.p;
            Hub h = e.hub;
            int lvl = h != null && h.level >= 0 ? h.level : 0;
            boolean ch = h != null && h.charging;
            if (h != null && !e.preview) h.refreshSystem();
            float size = Math.min(in.width(), in.height() * 0.72f);
            float rad = size / 2;
            float cx = in.centerX(), cy = in.top + rad;
            float w = rad * 0.16f;
            int col = lvl <= 15 && !ch ? 0xFFFF6B6B : (ch ? p.a2 : p.a1);
            if (p.night) col = p.a1;
            c.drawCircle(cx, cy, rad - w / 2, Draw.stroke(Palette.alpha(col, 0.18f), w));
            Draw.tmp.set(cx - rad + w / 2, cy - rad + w / 2, cx + rad - w / 2, cy + rad - w / 2);
            c.drawArc(Draw.tmp, -90, Math.max(1, 3.6f * lvl), false, Draw.stroke(col, w));
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.SEMIBOLD), 10, p.fg);
            Draw.fit(t, "100", rad * 1.05f, rad * 0.5f);
            String s = String.valueOf(lvl);
            float cap = Draw.capHeight(t);
            float tw = t.measureText(s);
            TextPaint pct = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), cap * 0.4f, p.fgDim);
            float pw = pct.measureText("%");
            float x = cx - (tw + pw) / 2;
            t = Draw.text(Fonts.get(e.ctx, Fonts.SEMIBOLD), 10, p.fg);
            Draw.fit(t, "100", rad * 1.05f, rad * 0.5f);
            c.drawText(s, x, cy + cap / 2, t);
            pct = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), cap * 0.4f, p.fgDim);
            c.drawText("%", x + tw, cy + cap / 2, pct);
            if (ch) Draw.bolt(c, cx, cy - rad * 0.55f, rad * 0.24f, col);
            // status line
            float small = Math.min(in.height() * 0.075f, in.width() * 0.08f);
            TextPaint st = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), small, p.fg);
            st.setTextAlign(Paint.Align.CENTER);
            String line1, line2 = null;
            if (ch) {
                line1 = e.str(h.wireless ? R.string.charging_wireless : R.string.charging);
                if (h.watts >= 1) line1 += " · " + Math.round(h.watts) + " " + e.str(R.string.unit_watt);
                if (h.fullInMs > 0) line2 = e.str(R.string.full_in) + " " + duration(e, h.fullInMs);
                long plug = Prefs.get(e.ctx).getLong(Prefs.PLUG_AT, 0);
                if (plug > 0 && line2 == null) line2 = e.str(R.string.on_charger) + " " + duration(e, System.currentTimeMillis() - plug);
            } else {
                line1 = e.str(R.string.on_battery);
            }
            if (h != null && h.temperature > 0) {
                String temp = String.format(e.locale, "%.1f°", h.temperature / 10f);
                line2 = line2 == null ? temp : line2 + " · " + temp;
            }
            float ly = cy + rad + small * 1.9f;
            c.drawText(Draw.ellipsize(st, line1, in.width()), cx, ly, st);
            if (line2 != null) {
                st.setColor(p.fgDim);
                st.setTypeface(Fonts.get(e.ctx, Fonts.TEXT));
                c.drawText(Draw.ellipsize(st, line2, in.width()), cx, ly + small * 1.4f, st);
            }
            st.setTextAlign(Paint.Align.LEFT);
        }
    }

    static String duration(Env e, long ms) {
        long min = Math.max(1, ms / 60000);
        if (min < 60) return min + " " + e.str(R.string.unit_min);
        return (min / 60) + " " + e.str(R.string.unit_hour) + " " + (min % 60) + " " + e.str(R.string.unit_min);
    }

    // ------------------------------------------------------------------ system

    static final class Sys extends Face {
        Sys() { super("system", R.string.w_system); }

        @Override long tick(Env e) { return 5000; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = inner(c, r, e);
            Palette p = e.p;
            Hub h = e.hub;
            if (h != null && !e.preview) h.refreshSystem();
            float y = title(c, in, e.str(R.string.w_system), p.a1, e);
            float rowH = (in.bottom - y) / 4f;
            float size = Math.min(rowH * 0.3f, in.width() * 0.075f);
            long ramU = h != null ? h.ramUsed : 0, ramT = h != null ? h.ramTotal : 1;
            long dU = h != null ? h.diskUsed : 0, dT = h != null ? h.diskTotal : 1;
            row(c, in, y, rowH, size, e.str(R.string.sys_ram), gb(ramU) + " / " + gb(ramT) + " " + e.str(R.string.unit_gb),
                    ramT > 0 ? ramU / (float) ramT : 0, p.a1, e);
            y += rowH;
            row(c, in, y, rowH, size, e.str(R.string.sys_storage), gb(dU) + " / " + gb(dT) + " " + e.str(R.string.unit_gb),
                    dT > 0 ? dU / (float) dT : 0, p.a2, e);
            y += rowH;
            if (h != null && h.cpuMhz > 0) {
                row(c, in, y, rowH, size, e.str(R.string.sys_cpu), h.cpuMhz + " " + e.str(R.string.unit_mhz),
                        Math.min(1, h.cpuMhz / 3200f), p.a3, e);
                y += rowH;
            }
            long up = android.os.SystemClock.elapsedRealtime();
            long days = up / 86_400_000L, hours = (up / 3_600_000L) % 24;
            String upS = days > 0 ? days + " " + e.str(R.string.unit_day) + " " + hours + " " + e.str(R.string.unit_hour)
                    : hours + " " + e.str(R.string.unit_hour) + " " + (up / 60000) % 60 + " " + e.str(R.string.unit_min);
            row(c, in, y, rowH, size, e.str(R.string.sys_uptime), upS, -1, p.fg, e);
        }

        static String gb(long bytes) {
            double g = bytes / 1_073_741_824.0;
            return g >= 100 ? String.valueOf(Math.round(g)) : String.format(java.util.Locale.US, "%.1f", g);
        }

        static void row(Canvas c, RectF in, float y, float rowH, float size, String label, String value, float frac, int color, Env e) {
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), size, e.p.fgDim);
            c.drawText(label, in.left, y + rowH * 0.4f, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), size, e.p.fg);
            t.setTextAlign(Paint.Align.RIGHT);
            c.drawText(value, in.right, y + rowH * 0.4f, t);
            t.setTextAlign(Paint.Align.LEFT);
            if (frac >= 0) {
                float by = y + rowH * 0.66f, bh = Math.max(3 * e.dp, rowH * 0.1f);
                Draw.tmp.set(in.left, by, in.right, by + bh);
                c.drawRoundRect(Draw.tmp, bh / 2, bh / 2, Draw.fill(Palette.alpha(color, 0.16f)));
                Draw.tmp.set(in.left, by, in.left + Math.max(bh, in.width() * frac), by + bh);
                c.drawRoundRect(Draw.tmp, bh / 2, bh / 2, Draw.fill(color));
            }
        }
    }

    // ------------------------------------------------------------------ weather

    static final class Weather extends Face {
        Weather() { super("weather", R.string.w_weather); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = inner(c, r, e);
            Palette p = e.p;
            WeatherRepo w = e.hub != null ? e.hub.weather : null;
            if (w == null || !w.configured()) {
                float y = title(c, in, e.str(R.string.w_weather), p.a1, e);
                hint(c, new RectF(in.left, y, in.right, in.bottom), e.str(R.string.hint_weather), e);
                return;
            }
            if (!e.preview) w.refresh(false);
            String city = Prefs.str(e.ctx, Prefs.CITY, "");
            float y = title(c, in, city, p.a1, e);
            if (!w.ready) {
                hint(c, new RectF(in.left, y, in.right, in.bottom), e.str(R.string.loading), e);
                return;
            }
            float big = Math.min(in.height() * 0.3f, in.width() * 0.3f);
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.LIGHT), big, p.fg);
            String temp = Math.round(w.temp) + "°";
            float cap = Draw.capHeight(t);
            c.drawText(temp, in.left - big * 0.04f, y + cap, t);
            Draw.weather(c, WeatherRepo.kind(w.code, w.day), in.right - big * 0.45f, y + cap * 0.45f, big * 0.95f, p);
            float small = Math.min(in.height() * 0.07f, in.width() * 0.075f);
            TextPaint d = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), small, p.fg);
            float ly = y + cap + small * 2f;
            c.drawText(Draw.ellipsize(d, e.str(WeatherRepo.describe(w.code)), in.width()), in.left, ly, d);
            d.setColor(p.fgDim);
            d.setTypeface(Fonts.get(e.ctx, Fonts.TEXT));
            String hl = "↑" + Math.round(w.high) + "°  ↓" + Math.round(w.low) + "°  · " + e.str(R.string.feels) + " " + Math.round(w.feels) + "°"
                    + (e.hub.ua.aqi >= 0 ? "  · AQI " + e.hub.ua.aqi : "");
            c.drawText(Draw.ellipsize(d, hl, in.width()), in.left, ly + small * 1.45f, d);
            // hourly strip
            float top = ly + small * 2.4f;
            float avail = in.bottom - top;
            if (avail > small * 3 && !w.hourly.isEmpty()) {
                int n = Math.min(w.hourly.size(), in.width() / in.height() > 1.2f ? 6 : 4);
                float cw = in.width() / n;
                TextPaint hp = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), small * 0.9f, p.fgDim);
                hp.setTextAlign(Paint.Align.CENTER);
                for (int i = 0; i < n; i++) {
                    float[] hr = w.hourly.get(i);
                    float cx = in.left + cw * (i + 0.5f);
                    c.drawText(hourLabel(e, (int) hr[0]), cx, top + small, hp);
                    int hh = (int) hr[0];
                    Draw.weather(c, WeatherRepo.kind((int) hr[2], hh >= 7 && hh < 20), cx, top + avail * 0.5f, Math.min(cw * 0.55f, avail * 0.36f), p);
                    hp.setColor(p.fg);
                    c.drawText(Math.round(hr[1]) + "°", cx, in.bottom - small * 0.1f, hp);
                    hp.setColor(p.fgDim);
                }
                hp.setTextAlign(Paint.Align.LEFT);
            }
        }

        static String hourLabel(Env e, int h) {
            if (e.is24) return Env.two(h);
            int d = h % 12 == 0 ? 12 : h % 12;
            return d + (h < 12 ? "a" : "p");
        }
    }

    // ------------------------------------------------------------------ notifications

    static final class Notifs extends Face {
        Notifs() { super("notifications", R.string.w_notifications); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = inner(c, r, e);
            Palette p = e.p;
            Hub h = e.hub;
            int count = h != null ? h.notifs.size() : 0;
            float y = title(c, in, e.str(R.string.w_notifications) + (count > 0 ? " · " + count : ""), p.a1, e);
            if (h == null || !NoctaListener.isEnabled(e.ctx)) {
                hint(c, new RectF(in.left, y, in.right, in.bottom), e.str(R.string.hint_notifications), e);
                return;
            }
            if (count == 0) {
                float size = Math.min(in.height() * 0.1f, in.width() * 0.1f);
                TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), size, p.fgDim);
                c.drawText(e.str(R.string.no_notifications), in.left, y + size * 1.2f, t);
                return;
            }
            boolean priv = Prefs.bool(e.ctx, Prefs.NOTIF_PRIVATE, false);
            float rowH = (in.bottom - y) / 4f;
            float size = Math.min(rowH * 0.3f, in.width() * 0.07f);
            float icon = rowH * 0.62f;
            TextPaint tt = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), size, p.fg);
            TextPaint tx = new TextPaint(tt);
            tx.setTypeface(Fonts.get(e.ctx, Fonts.TEXT));
            tx.setColor(p.fgDim);
            tx.setTextSize(size * 0.88f);
            for (int i = 0; i < Math.min(4, count); i++) {
                Hub.NotifItem it = h.notifs.get(i);
                float top = y + rowH * i;
                float iy = top + (rowH - icon) / 2;
                Drawable d = it.icon;
                if (d != null) {
                    d.setBounds((int) in.left, (int) iy, (int) (in.left + icon), (int) (iy + icon));
                    if (p.night) d.setAlpha(110);
                    d.draw(c);
                    d.setAlpha(255);
                } else {
                    c.drawCircle(in.left + icon / 2, iy + icon / 2, icon / 2, Draw.fill(p.fgFaint));
                }
                float x = in.left + icon + size * 0.8f;
                String t1 = priv ? it.app : (it.title.isEmpty() ? it.app : it.title);
                String t2 = priv ? e.str(R.string.hidden_content) : it.text;
                c.drawText(Draw.ellipsize(tt, t1, in.right - x), x, top + rowH * 0.45f, tt);
                c.drawText(Draw.ellipsize(tx, t2, in.right - x), x, top + rowH * 0.8f, tx);
            }
        }
    }

    // ------------------------------------------------------------------ world clock

    static final class World extends Face {
        World() { super("world", R.string.w_world); }

        private static TimeZone zone(String id) { return "Europe/Kyiv".equals(id) ? UaRepo.KYIV : TimeZone.getTimeZone(id); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = inner(c, r, e);
            Palette p = e.p;
            float y = title(c, in, e.str(R.string.w_world), p.a1, e);
            List<String> zones = Prefs.list(e.ctx, Prefs.WORLD, Prefs.DEFAULT_WORLD);
            if (zones.isEmpty()) return;
            int n = Math.min(4, zones.size());
            float rowH = (in.bottom - y) / n;
            float size = Math.min(rowH * 0.36f, in.width() * 0.075f);
            int myOffset = TimeZone.getDefault().getOffset(System.currentTimeMillis());
            Calendar here = Calendar.getInstance();
            for (int i = 0; i < n; i++) {
                TimeZone tz = zone(zones.get(i));
                Calendar cal = Calendar.getInstance(tz);
                float top = y + rowH * i;
                float cy = top + rowH / 2;
                // tiny analog
                float rr = Math.min(rowH * 0.34f, size * 1.2f);
                float cx = in.left + rr;
                boolean day = cal.get(Calendar.HOUR_OF_DAY) >= 7 && cal.get(Calendar.HOUR_OF_DAY) < 20;
                c.drawCircle(cx, cy, rr, Draw.fill(day ? Palette.alpha(p.fg, 0.9f) : Palette.alpha(p.fg, 0.12f)));
                int hand = day ? p.bg : p.fg;
                float ha = (cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f) * 30;
                float ma = cal.get(Calendar.MINUTE) * 6;
                Draw.hand(c, cx, cy, ha, rr * 0.5f, 0, Draw.stroke(hand, rr * 0.14f));
                Draw.hand(c, cx, cy, ma, rr * 0.75f, 0, Draw.stroke(hand, rr * 0.1f));
                float x = cx + rr + size * 0.8f;
                TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), size, p.fg);
                String city = city(zones.get(i));
                int diffH = (tz.getOffset(System.currentTimeMillis()) - myOffset) / 3_600_000;
                int dayDiff = cal.get(Calendar.DAY_OF_YEAR) - here.get(Calendar.DAY_OF_YEAR);
                if (Math.abs(dayDiff) > 1) dayDiff = -Integer.signum(dayDiff);
                String sub = (diffH >= 0 ? "+" : "") + diffH + " " + e.str(R.string.unit_hour)
                        + (dayDiff > 0 ? " · " + e.str(R.string.tomorrow) : dayDiff < 0 ? " · " + e.str(R.string.yesterday) : "");
                String time = timeIn(e, cal);
                TextPaint tp = Draw.text(Fonts.get(e.ctx, Fonts.SEMIBOLD), size * 1.45f, p.fg);
                tp.setTextAlign(Paint.Align.RIGHT);
                float tw = tp.measureText(time);
                c.drawText(time, in.right, cy + Draw.capHeight(tp) / 2, tp);
                tp.setTextAlign(Paint.Align.LEFT);
                t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), size, p.fg);
                c.drawText(Draw.ellipsize(t, city, in.right - x - tw - size), x, cy - size * 0.1f, t);
                t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), size * 0.82f, p.fgDim);
                c.drawText(Draw.ellipsize(t, sub, in.right - x - tw - size), x, cy + size * 0.95f, t);
            }
        }

        static String timeIn(Env e, Calendar cal) {
            int h = cal.get(Calendar.HOUR_OF_DAY), m = cal.get(Calendar.MINUTE);
            if (e.is24) return Env.two(h) + ":" + Env.two(m);
            int d = h % 12 == 0 ? 12 : h % 12;
            return d + ":" + Env.two(m);
        }

        static String city(String zone) {
            int i = zone.lastIndexOf('/');
            return (i >= 0 ? zone.substring(i + 1) : zone).replace('_', ' ');
        }
    }

    // ------------------------------------------------------------------ mini media

    static final class MiniMedia extends Face {
        final RectF play = new RectF();
        MiniMedia() { super("media", R.string.w_media); }

        @Override long tick(Env e) {
            return e.hub != null && e.hub.media.playing ? TICK_SECOND : TICK_MINUTE;
        }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = inner(c, r, e);
            Palette p = e.p;
            MediaHub m = e.hub != null ? e.hub.media : null;
            if (m == null || !m.allowed()) {
                float y = title(c, in, e.str(R.string.w_media), p.a1, e);
                hint(c, new RectF(in.left, y, in.right, in.bottom), e.str(R.string.hint_notifications), e);
                return;
            }
            if (!m.has()) {
                float y = title(c, in, e.str(R.string.w_media), p.a1, e);
                hint(c, new RectF(in.left, y, in.right, in.bottom), e.str(R.string.nothing_playing), e);
                return;
            }
            float art = Math.min(in.width(), in.height() * 0.56f);
            RectF ar = new RectF(in.left, in.top, in.left + art, in.top + art);
            Music.art(c, ar, m, art * 0.12f, e);
            float size = Math.min(in.height() * 0.08f, in.width() * 0.085f);
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), size, p.fg);
            float y = in.top + art + size * 1.6f;
            c.drawText(Draw.ellipsize(t, m.title, in.width()), in.left, y, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), size * 0.9f, p.fgDim);
            c.drawText(Draw.ellipsize(t, m.artist == null ? "" : m.artist, in.width()), in.left, y + size * 1.35f, t);
            float by = y + size * 2.3f;
            float bh = Math.max(3 * e.dp, size * 0.22f);
            float frac = m.duration > 0 ? Math.min(1, m.position() / (float) m.duration) : 0;
            Draw.tmp.set(in.left, by, in.right, by + bh);
            c.drawRoundRect(Draw.tmp, bh / 2, bh / 2, Draw.fill(p.fgFaint));
            Draw.tmp.set(in.left, by, in.left + Math.max(bh, in.width() * frac), by + bh);
            c.drawRoundRect(Draw.tmp, bh / 2, bh / 2, Draw.fill(p.night ? p.a1 : m.c1));
            // play/pause button on the art
            float bs = art * 0.24f;
            play.set(ar.right - bs * 1.15f, ar.bottom - bs * 1.15f, ar.right - bs * 0.15f, ar.bottom - bs * 0.15f);
            c.drawCircle(play.centerX(), play.centerY(), bs / 2, Draw.fill(Palette.alpha(0xFF000000, 0.55f)));
            if (m.playing) Draw.pause(c, play.centerX(), play.centerY(), bs * 0.42f, 0xFFFFFFFF);
            else Draw.play(c, play.centerX() + bs * 0.04f, play.centerY(), bs * 0.42f, 0xFFFFFFFF);
        }

        @Override boolean tap(float x, float y, RectF r, Env e) {
            if (e.hub == null || !e.hub.media.has()) return false;
            RectF hit = new RectF(play);
            hit.inset(-play.width() * 0.4f, -play.height() * 0.4f);
            if (hit.contains(x, y)) {
                e.hub.media.playPause();
                return true;
            }
            return false;
        }
    }

    // ------------------------------------------------------------------ next alarm

    static final class Alarm extends Face {
        Alarm() { super("alarm", R.string.w_alarm); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = inner(c, r, e);
            Palette p = e.p;
            float y = title(c, in, e.str(R.string.w_alarm), p.a1, e);
            android.app.AlarmManager am = (android.app.AlarmManager) e.ctx.getSystemService(android.content.Context.ALARM_SERVICE);
            android.app.AlarmManager.AlarmClockInfo next = am != null ? am.getNextAlarmClock() : null;
            float big = Math.min((in.bottom - y) * 0.42f, in.width() * 0.3f);
            if (next == null) {
                TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), big * 0.32f, p.fgDim);
                c.drawText(e.str(R.string.no_alarm), in.left, y + big * 0.5f, t);
                return;
            }
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(next.getTriggerTime());
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.LIGHT), big, p.fg);
            float cap = Draw.capHeight(t);
            c.drawText(World.timeIn(e, cal), in.left - big * 0.03f, y + cap, t);
            long left = next.getTriggerTime() - System.currentTimeMillis();
            TextPaint s = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), big * 0.24f, p.a2);
            String when = DateFormat.format("EEEE", cal).toString();
            c.drawText(Env.cap(when), in.left, y + cap + big * 0.5f, s);
            s.setColor(p.fgDim);
            s.setTypeface(Fonts.get(e.ctx, Fonts.TEXT));
            c.drawText(e.str(R.string.in_time) + " " + duration(e, left), in.left, y + cap + big * 0.85f, s);
        }
    }

    // ------------------------------------------------------------------ sun and moon

    static final class SunMoon extends Face {
        SunMoon() { super("sun", R.string.w_sun); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = inner(c, r, e);
            Palette p = e.p;
            float y = title(c, in, e.str(R.string.w_sun), p.a1, e);
            int[] st = Astro.sunTimes(e.ctx, e.now);
            float arcH = (in.bottom - y) * 0.55f;
            float w = in.width();
            RectF arc = new RectF(in.left + w * 0.06f, y + arcH * 0.1f, in.right - w * 0.06f, y + arcH * 2f);
            c.drawLine(in.left, y + arcH * 1.05f, in.right, y + arcH * 1.05f, Draw.stroke(p.fgFaint, 1.5f * e.dp));
            android.graphics.Paint dash = Draw.stroke(p.fgDim, 2 * e.dp);
            dash.setPathEffect(new android.graphics.DashPathEffect(new float[]{4 * e.dp, 6 * e.dp}, 0));
            c.drawArc(arc, 180, 180, false, dash);
            dash.setPathEffect(null);
            float sz = Math.min((in.bottom - y) * 0.11f, in.width() * 0.075f);
            if (st != null) {
                int m = e.hour() * 60 + e.minute();
                float f = (m - st[0]) / (float) Math.max(1, st[1] - st[0]);
                if (f >= 0 && f <= 1) {
                    float ang = 180 + 180 * f;
                    float rx = arc.width() / 2, ry = arc.height() / 2;
                    float sx = arc.centerX() + (float) Math.cos(Math.toRadians(ang)) * rx;
                    float sy = arc.centerY() + (float) Math.sin(Math.toRadians(ang)) * ry;
                    Draw.sunIcon(c, sx, sy, sz * 2.4f, p.night ? p.fg : 0xFFFFC85A);
                } else {
                    double ph = Astro.moonPhase(System.currentTimeMillis());
                    Astro.moon(c, arc.centerX(), y + arcH * 0.55f, sz * 1.1f, ph, p.fg, Palette.alpha(p.fg, 0.1f));
                }
                TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), sz, p.fg);
                float ly = y + arcH * 1.05f + sz * 1.8f;
                c.drawText(Astro.hm(e, st[0]), in.left, ly, t);
                t.setTextAlign(Paint.Align.RIGHT);
                c.drawText(Astro.hm(e, st[1]), in.right, ly, t);
                t.setTextAlign(Paint.Align.LEFT);
                t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), sz * 0.85f, p.fgDim);
                c.drawText(e.str(R.string.sunrise), in.left, ly + sz * 1.3f, t);
                t.setTextAlign(Paint.Align.RIGHT);
                c.drawText(e.str(R.string.sunset), in.right, ly + sz * 1.3f, t);
                t.setTextAlign(Paint.Align.LEFT);
            }
            double ph = Astro.moonPhase(System.currentTimeMillis());
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), sz * 0.85f, p.fgDim);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.str(Astro.moonName(ph)), in.centerX(), in.bottom - sz * 0.2f, t);
            t.setTextAlign(Paint.Align.LEFT);
        }
    }

    // ------------------------------------------------------------------ day progress

    static final class DayBar extends Face {
        DayBar() { super("day", R.string.w_day); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = inner(c, r, e);
            Palette p = e.p;
            float y = title(c, in, e.str(R.string.w_day), p.a1, e);
            float day = (e.hour() * 60 + e.minute()) / 1440f;
            float year = (e.now.get(Calendar.DAY_OF_YEAR) - 1 + day) / e.now.getActualMaximum(Calendar.DAY_OF_YEAR);
            float size = Math.min(in.width() * 0.42f, (in.bottom - y) * 0.6f);
            float cx = in.centerX(), cy = y + size / 2 + (in.bottom - y - size) * 0.3f;
            float w = size * 0.11f;
            Draw.tmp.set(cx - size / 2 + w / 2, cy - size / 2 + w / 2, cx + size / 2 - w / 2, cy + size / 2 - w / 2);
            c.drawCircle(cx, cy, size / 2 - w / 2, Draw.stroke(Palette.alpha(p.a2, 0.16f), w));
            c.drawArc(Draw.tmp, -90, Math.max(1, day * 360), false, Draw.stroke(p.a2, w));
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.SEMIBOLD), size * 0.24f, p.fg);
            Draw.centered(c, Math.round(day * 100) + "%", cx, cy, t);
            TextPaint s = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), Math.min(size * 0.12f, in.width() * 0.07f), p.fgDim);
            s.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.str(R.string.prog_year) + " " + Math.round(year * 100) + "% · " + e.str(R.string.week_n) + " "
                    + e.now.get(Calendar.WEEK_OF_YEAR), cx, in.bottom - s.getTextSize() * 0.3f, s);
            s.setTextAlign(Paint.Align.LEFT);
        }
    }

    // ------------------------------------------------------------------ photo

    static final class Photo extends Face {
        Photo() { super("photo", R.string.w_photo); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            Photos ph = Photos.get(e.ctx);
            android.graphics.Bitmap b = ph.current(e);
            if (b == null) {
                RectF in = inner(c, r, e);
                float y = title(c, in, e.str(R.string.w_photo), e.p.a1, e);
                hint(c, new RectF(in.left, y, in.right, in.bottom), e.str(R.string.hint_photos), e);
                return;
            }
            float rad = Math.min(28 * e.dp, Math.min(r.width(), r.height()) * 0.12f);
            Photos.drawCover(c, b, r, rad, e.p.night ? 0.35f : 1f, 1f, 0, 0);
        }
    }

    private Widgets() {}
}
