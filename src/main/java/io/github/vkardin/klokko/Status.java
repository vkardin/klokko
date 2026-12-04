package io.github.vkardin.klokko;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

/** Compact battery and weather readouts that faces place in different spots. */
final class Status {
    static final int BATTERY = 1, WEATHER = 2, BOTH = 3;
    static final int LEFT = 0, CENTER = 1, RIGHT = 2;

    static boolean on(Env e) {
        return Prefs.bool(e.ctx, Prefs.STATUS, true);
    }

    /** Draws the readout with its text baseline at y. Returns the width used. */
    static float draw(Canvas c, float x, float y, float size, int what, int align, int color, Env e) {
        if (!on(e) || e.hub == null) return 0;
        Hub h = e.hub;
        boolean bat = (what & BATTERY) != 0 && h.level >= 0;
        boolean wea = (what & WEATHER) != 0 && h.weather.ready;
        if (!bat && !wea) return 0;
        TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), size, color);
        String bs = bat ? h.level + "%" : "";
        String ws = wea ? Math.round(h.weather.temp) + "°" : "";
        float gap = size * 0.35f, sep = size * 0.9f;
        float batW = bat ? size * 1.75f + gap + t.measureText(bs) : 0;
        float weaW = wea ? size * 1.25f + gap + t.measureText(ws) : 0;
        float total = batW + weaW + (bat && wea ? sep : 0);
        float x0 = align == CENTER ? x - total / 2 : align == RIGHT ? x - total : x;
        float mid = y - Draw.capHeight(t) / 2;
        float cx = x0;
        if (bat) {
            float bh = size * 0.72f;
            int fill = h.level <= 15 && !h.charging && !e.p.night ? 0xFFFF6B6B : Palette.alpha(color, 0.9f);
            Draw.battery(c, cx, mid - bh / 2, bh, h.level / 100f, h.charging, color, fill);
            t.setColor(color);
            c.drawText(bs, cx + size * 1.75f + gap, y, t);
            cx += batW + sep;
        }
        if (wea) {
            Draw.weather(c, WeatherRepo.kind(h.weather.code, h.weather.day), cx + size * 0.6f, mid, size * 1.35f, e.p);
            t.setColor(color);
            c.drawText(ws, cx + size * 1.25f + gap, y, t);
        }
        return total;
    }

    /** Corner placement used by analog faces when there is no info column. */
    static void corner(Canvas c, RectF b, int what, Env e) {
        float size = Math.max(12 * e.dp, Math.min(b.width(), b.height()) * 0.045f);
        draw(c, b.right, b.top + size, size, what, RIGHT, e.p.fgDim, e);
    }
}
