package io.github.vkardin.klokko;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/** Kitchen timer and stopwatch page. */
final class Timer {
    // shared state, survives page switches
    static long endAt;          // elapsedRealtime when the timer ends, 0 = idle
    static long pausedLeft;     // ms left while paused
    static long total;
    static boolean ringing;
    static long swStart, swAcc; // stopwatch
    static boolean swRun;
    private static android.media.Ringtone tone;

    static List<Face> faces() {
        List<Face> l = new ArrayList<>();
        l.add(new TimerFace());
        l.add(new Stopwatch());
        return l;
    }

    static long left() {
        if (pausedLeft > 0) return pausedLeft;
        if (endAt == 0) return 0;
        return Math.max(0, endAt - SystemClock.elapsedRealtime());
    }

    static void start(long ms) {
        stopRing();
        total = ms;
        pausedLeft = 0;
        endAt = SystemClock.elapsedRealtime() + ms;
    }

    static void ring(Env e) {
        if (ringing) return;
        ringing = true;
        try {
            android.net.Uri u = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM);
            tone = android.media.RingtoneManager.getRingtone(e.ctx, u);
            if (tone != null) tone.play();
            android.os.Vibrator v = e.ctx.getSystemService(android.os.Vibrator.class);
            if (v != null) v.vibrate(android.os.VibrationEffect.createWaveform(new long[]{0, 400, 300, 400, 300, 400}, -1));
        } catch (RuntimeException ignored) {}
    }

    static void stopRing() {
        ringing = false;
        if (tone != null) try { tone.stop(); } catch (RuntimeException ignored) {}
        tone = null;
    }

    static String fmt(long ms, boolean tenths) {
        long s = (ms + (tenths ? 0 : 999)) / 1000;
        String base = (s >= 3600 ? (s / 3600) + ":" + Env.two((int) (s / 60 % 60)) : String.valueOf(s / 60)) + ":" + Env.two((int) (s % 60));
        if (tenths) base += "." + (ms / 100 % 10);
        return base;
    }

    static final int[] PRESETS = {1, 3, 5, 10, 15, 25, 45};

    static final class TimerFace extends Face {
        final List<RectF> chips = new ArrayList<>();
        final RectF center = new RectF();

        TimerFace() { super("timer", R.string.t_timer); }

        @Override long tick(Env e) {
            if (ringing) return 250;
            if (endAt != 0 && pausedLeft == 0) return e.p.night ? TICK_SECOND : 100;
            return TICK_MINUTE;
        }

        @Override void draw(Canvas c, RectF r, Env e) {
            Palette p = e.p;
            if (endAt != 0 && pausedLeft == 0 && left() == 0) { ring(e); endAt = 0; }
            float s = Math.min(r.width(), r.height());
            boolean wide = r.width() > r.height();
            float RAD = s * (wide ? 0.4f : 0.34f);
            float cx = wide ? r.left + r.width() * 0.32f : r.centerX();
            float cy = wide ? r.centerY() : r.top + RAD * 1.15f;
            center.set(cx - RAD, cy - RAD, cx + RAD, cy + RAD);
            long l = left();
            float frac = total > 0 ? l / (float) total : 0;
            int col = ringing ? (((e.uptime / 400) % 2 == 0) ? p.a1 : p.a3) : p.a1;
            c.drawCircle(cx, cy, RAD, Draw.stroke(Palette.alpha(col, 0.14f), RAD * 0.07f));
            Draw.tmp.set(cx - RAD, cy - RAD, cx + RAD, cy + RAD);
            if (frac > 0) c.drawArc(Draw.tmp, -90, 360 * frac, false, Draw.stroke(col, RAD * 0.07f));
            String txt = ringing ? e.str(R.string.t_done) : endAt == 0 && pausedLeft == 0 ? "0:00" : fmt(l, false);
            TextPaint t = Draw.text(Fonts.get(e.ctx, ringing ? Fonts.WIDE_BOLD : Fonts.LIGHT), 10, p.fg);
            Draw.fit(t, ringing ? txt : "00:00", RAD * 1.45f, RAD * 0.42f);
            Draw.centered(c, txt, cx, cy, t);
            TextPaint h = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), RAD * 0.1f, p.fgDim);
            h.setTextAlign(Paint.Align.CENTER);
            int hint = ringing ? R.string.t_tap_stop : endAt == 0 && pausedLeft == 0 ? R.string.t_pick : pausedLeft > 0 ? R.string.t_tap_resume : R.string.t_tap_pause;
            c.drawText(e.str(hint), cx, cy + RAD * 0.42f, h);
            h.setTextAlign(Paint.Align.LEFT);
            // preset chips
            chips.clear();
            float chipH = Math.max(44 * e.dp, s * 0.1f);
            float gap = chipH * 0.25f;
            RectF area = wide ? new RectF(cx + RAD * 1.35f, r.top, r.right, r.bottom) : new RectF(r.left, cy + RAD * 1.3f, r.right, r.bottom);
            int cols = wide ? 2 : 4;
            float cw = (area.width() - gap * (cols - 1)) / cols;
            int rows = (PRESETS.length + 1 + cols - 1) / cols;
            float y0 = area.centerY() - (rows * chipH + (rows - 1) * gap) / 2;
            TextPaint ct = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), chipH * 0.34f, p.fg);
            ct.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i <= PRESETS.length; i++) {
                int row = i / cols, col2 = i % cols;
                RectF cr = new RectF(area.left + col2 * (cw + gap), y0 + row * (chipH + gap), area.left + col2 * (cw + gap) + cw, y0 + row * (chipH + gap) + chipH);
                boolean reset = i == PRESETS.length;
                c.drawRoundRect(cr, chipH / 2, chipH / 2, Draw.fill(reset ? Palette.alpha(p.fg, 0.08f) : Palette.alpha(p.a1, 0.16f)));
                ct.setColor(reset ? p.fgDim : p.fg);
                c.drawText(reset ? e.str(R.string.t_reset) : PRESETS[i] + " " + e.str(R.string.unit_min), cr.centerX(), cr.centerY() + chipH * 0.12f, ct);
                chips.add(cr);
            }
            ct.setTextAlign(Paint.Align.LEFT);
        }

        @Override boolean tap(float x, float y, RectF r, Env e) {
            if (ringing) { stopRing(); return true; }
            for (int i = 0; i < chips.size(); i++) {
                if (chips.get(i).contains(x, y)) {
                    if (i == PRESETS.length) { endAt = 0; pausedLeft = 0; total = 0; }
                    else start(PRESETS[i] * 60_000L);
                    return true;
                }
            }
            if (center.contains(x, y)) {
                if (pausedLeft > 0) { endAt = SystemClock.elapsedRealtime() + pausedLeft; pausedLeft = 0; }
                else if (endAt != 0) { pausedLeft = left(); }
                return true;
            }
            return false;
        }
    }

    static final class Stopwatch extends Face {
        final RectF start = new RectF(), reset = new RectF();
        Stopwatch() { super("stopwatch", R.string.t_stopwatch); }

        static long elapsed() { return swAcc + (swRun ? SystemClock.elapsedRealtime() - swStart : 0); }

        @Override long tick(Env e) { return swRun ? (e.p.night ? 500 : TICK_FRAME) : TICK_MINUTE; }

        @Override void draw(Canvas c, RectF r, Env e) {
            Palette p = e.p;
            float s = Math.min(r.width(), r.height());
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.LIGHT), 10, p.fg);
            String txt = fmt(elapsed(), true);
            Draw.fit(t, "00:00.0", r.width() * 0.8f, r.height() * 0.36f);
            float cap = Draw.capHeight(t);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(txt, r.centerX(), r.centerY() - s * 0.06f + cap / 2, t);
            t.setTextAlign(Paint.Align.LEFT);
            float bh = Math.max(56 * e.dp, s * 0.14f), bw = bh * 2.4f;
            float by = r.bottom - bh - s * 0.04f;
            start.set(r.centerX() - bw - bh * 0.2f, by, r.centerX() - bh * 0.2f, by + bh);
            reset.set(r.centerX() + bh * 0.2f, by, r.centerX() + bw + bh * 0.2f, by + bh);
            c.drawRoundRect(start, bh / 2, bh / 2, Draw.fill(swRun ? Palette.alpha(p.a3, 0.3f) : p.a1));
            c.drawRoundRect(reset, bh / 2, bh / 2, Draw.fill(Palette.alpha(p.fg, 0.1f)));
            TextPaint b = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), bh * 0.32f, swRun ? p.fg : 0xFF14111F);
            b.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.str(swRun ? R.string.t_stop : R.string.t_start), start.centerX(), start.centerY() + bh * 0.11f, b);
            b.setColor(p.fg);
            c.drawText(e.str(R.string.t_reset), reset.centerX(), reset.centerY() + bh * 0.11f, b);
            b.setTextAlign(Paint.Align.LEFT);
        }

        @Override boolean tap(float x, float y, RectF r, Env e) {
            if (start.contains(x, y)) {
                if (swRun) { swAcc = elapsed(); swRun = false; }
                else { swStart = SystemClock.elapsedRealtime(); swRun = true; }
                return true;
            }
            if (reset.contains(x, y)) { swRun = false; swAcc = 0; return true; }
            return false;
        }
    }

    private Timer() {}
}
