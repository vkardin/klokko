package io.github.vkardin.klokko;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

/**
 * Live activity card: a delivery, a ride or turn-by-turn navigation shown as a big card at the bottom of
 * every page, with its progress. The page above makes room for it. The × folds it into a small pill
 * in the corner; a new order or trip unfolds it again.
 */
final class LiveCard {
    private static final long ANIM = 380;

    final RectF card = new RectF(), close = new RectF(), pill = new RectF();
    private String foldedFor;           // identity of the item the user folded
    private float from, target, k;
    private long at;

    /** The item to show, or null. */
    private static Hub.Delivery item(Env e) {
        if (e.hub == null || e.hub.deliveries.isEmpty()) return null;
        return e.hub.deliveries.get(0);
    }

    static boolean enabled(Env e) {
        return Prefs.bool(e.ctx, Prefs.LIVE_CARD, true);
    }

    private boolean folded(Hub.Delivery d) {
        if (foldedFor == null) return false;
        if (foldedFor.equals(d.identity())) return true;
        foldedFor = null;           // something new came in: show it
        return false;
    }

    float height(Env e, float h) {
        return Math.min(86 * e.dp, h * 0.25f);
    }

    /**
     * Updates the animation for this frame and returns how much room the page has to give up at the
     * bottom. show is false on pages that show the order themselves.
     */
    float reserve(Env e, float h, boolean show) {
        Hub.Delivery d = item(e);
        float want = show && d != null && enabled(e) && !folded(d) ? 1 : 0;
        if (want != target) {
            from = k;
            target = want;
            at = e.uptime;
        }
        float t = Math.min(1, (e.uptime - at) / (float) ANIM);
        t = 1 - (1 - t) * (1 - t) * (1 - t);
        k = from + (target - from) * t;
        return k * (height(e, h) + 12 * e.dp);
    }

    boolean animating(Env e) {
        return e.uptime - at < ANIM + 40;
    }

    /** bottom is where the page content used to end. */
    void draw(Canvas c, float w, float h, RectF area, float bottom, boolean show, Env e) {
        card.setEmpty();
        close.setEmpty();
        pill.setEmpty();
        Hub.Delivery d = item(e);
        if (d == null || !enabled(e)) return;
        if (show && folded(d) && k < 0.01f) {
            drawPill(c, w, d, e);
            return;
        }
        if (k < 0.01f) return;
        Palette p = e.p;
        float dp = e.dp;
        float ch = height(e, h);
        float cw = Math.min(area.width(), 660 * dp);
        float lift = (1 - k) * (ch + 24 * dp);
        card.set(area.centerX() - cw / 2, bottom - ch + lift, area.centerX() + cw / 2, bottom + lift);
        int col = Delivery.accent(d, e);
        int bg = p.night ? 0xFF0E0707 : Palette.mix(0xFF101016, col, 0.12f);
        float rad = Math.min(30 * dp, ch * 0.36f);
        c.drawRoundRect(card, rad, rad, Draw.fill(Palette.alpha(bg, k)));
        c.drawRoundRect(card, rad, rad, Draw.stroke(Palette.alpha(Palette.mix(p.fgFaint, col, 0.35f), k), 1 * dp));

        float pad = ch * 0.16f;
        float is = ch - pad * 2;
        RectF ir = new RectF(card.left + pad, card.top + pad, card.left + pad + is, card.top + pad + is);
        icon(c, ir, d, col, k, e);

        // fold button
        float bs = Math.min(32 * dp, ch * 0.38f);
        close.set(card.right - pad * 0.8f - bs, card.top + pad * 0.8f, card.right - pad * 0.8f, card.top + pad * 0.8f + bs);
        c.drawCircle(close.centerX(), close.centerY(), bs / 2, Draw.fill(Palette.alpha(p.fg, 0.08f * k)));
        float xx = bs * 0.16f;
        Paint st = Draw.stroke(Palette.alpha(p.fgDim, k), 1.8f * dp);
        c.drawLine(close.centerX() - xx, close.centerY() - xx * 0.5f, close.centerX(), close.centerY() + xx * 0.5f, st);
        c.drawLine(close.centerX(), close.centerY() + xx * 0.5f, close.centerX() + xx, close.centerY() - xx * 0.5f, st);

        boolean nav = d.kind == Hub.Delivery.NAVIGATION;
        String big = nav ? d.title : d.eta();
        String line1 = nav ? d.text : d.title;
        String line2 = nav ? (d.sub != null ? d.sub : d.app) : (d.text.isEmpty() ? d.app : d.text);
        float right = close.left - pad * 0.6f;
        float x = ir.right + pad;
        boolean bar = d.max > 0 && d.progress >= 0;
        float barH = Math.max(4 * dp, ch * 0.055f);
        float textBottom = bar ? card.bottom - pad - barH - ch * 0.08f : card.bottom - pad;
        if (big != null && !big.isEmpty()) {
            TextPaint bt = Draw.text(Fonts.get(e.ctx, Fonts.BLACK), ch * 0.34f, Palette.alpha(col, k));
            Draw.fitWidth(bt, big, (right - x) * 0.45f, ch * 0.34f);
            bt.setTextAlign(Paint.Align.RIGHT);
            float cap = Draw.capHeight(bt);
            c.drawText(big, right, (card.top + textBottom) / 2 + cap / 2, bt);
            right -= bt.measureText(big) + pad * 0.8f;
        }
        TextPaint t1 = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), ch * 0.19f, Palette.alpha(p.fg, k));
        TextPaint t2 = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), ch * 0.155f, Palette.alpha(p.fgDim, k));
        float mid = (card.top + pad * 0.6f + textBottom) / 2;
        c.drawText(Draw.ellipsize(t1, line1, right - x), x, mid - ch * 0.03f, t1);
        c.drawText(Draw.ellipsize(t2, line2, right - x), x, mid + ch * 0.19f, t2);
        if (bar) {
            float bw = close.left - pad * 0.6f - x;
            Delivery.bar(c, x, card.bottom - pad - barH, Math.max(bw, close.right - x - barH), barH, d, col, e);
        }
        if (d.near()) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(e.uptime / 300.0);
            c.drawRoundRect(card, rad, rad, Draw.stroke(Palette.alpha(col, k * (0.35f + 0.65f * pulse)), 2.5f * dp));
        }
    }

    private static void icon(Canvas c, RectF ir, Hub.Delivery d, int col, float k, Env e) {
        float rad = ir.width() * 0.26f;
        if (d.kind == Hub.Delivery.NAVIGATION) {
            // the manoeuvre arrow the maps app draws, on the trip colour
            c.drawRoundRect(ir, rad, rad, Draw.fill(Palette.alpha(e.p.night ? Palette.dim(col, 0.5f) : col, k)));
            if (d.picture != null && !d.picture.isRecycled()) {
                RectF in = new RectF(ir);
                in.inset(ir.width() * 0.14f, ir.height() * 0.14f);
                Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                bp.setAlpha(Math.round(255 * k));
                bp.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFF0B0B10, android.graphics.PorterDuff.Mode.SRC_IN));
                c.drawBitmap(d.picture, null, fit(d.picture, in), bp);
            } else {
                arrow(c, ir.centerX(), ir.centerY(), ir.width() * 0.5f, Palette.alpha(0xFF0B0B10, k));
            }
            return;
        }
        if (d.picture != null && !d.picture.isRecycled()) {
            Photos.drawCover(c, d.picture, ir, rad, (e.p.night ? 0.45f : 1f) * k, 1f, 0, 0);
            if (d.icon != null) {
                float bs = ir.width() * 0.4f;
                d.icon.setBounds(Math.round(ir.right - bs * 0.8f), Math.round(ir.bottom - bs * 0.8f),
                        Math.round(ir.right + bs * 0.2f), Math.round(ir.bottom + bs * 0.2f));
                d.icon.setAlpha(Math.round(255 * k * (e.p.night ? 0.5f : 1f)));
                d.icon.draw(c);
                d.icon.setAlpha(255);
            }
        } else if (d.icon != null) {
            d.icon.setBounds(Math.round(ir.left), Math.round(ir.top), Math.round(ir.right), Math.round(ir.bottom));
            d.icon.setAlpha(Math.round(255 * k * (e.p.night ? 0.5f : 1f)));
            d.icon.draw(c);
            d.icon.setAlpha(255);
        }
    }

    /** The bitmap scaled to fit inside r, centred. */
    private static RectF fit(android.graphics.Bitmap b, RectF r) {
        float s = Math.min(r.width() / b.getWidth(), r.height() / b.getHeight());
        float w = b.getWidth() * s, h = b.getHeight() * s;
        return new RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2);
    }

    /** Plain "go ahead" arrow when the maps app gives no picture. */
    static void arrow(Canvas c, float cx, float cy, float s, int color) {
        android.graphics.Path p = Draw.p();
        p.moveTo(cx, cy - s * 0.5f);
        p.lineTo(cx + s * 0.42f, cy);
        p.lineTo(cx + s * 0.14f, cy);
        p.lineTo(cx + s * 0.14f, cy + s * 0.5f);
        p.lineTo(cx - s * 0.14f, cy + s * 0.5f);
        p.lineTo(cx - s * 0.14f, cy);
        p.lineTo(cx - s * 0.42f, cy);
        p.close();
        c.drawPath(p, Draw.fill(color));
    }

    /** Folded: a small pill in the top right corner with the arrival time. */
    private void drawPill(Canvas c, float w, Hub.Delivery d, Env e) {
        float dp = e.dp;
        int col = Delivery.accent(d, e);
        String s = d.kind == Hub.Delivery.NAVIGATION ? d.title : d.eta();
        if (s == null || s.isEmpty()) s = d.app == null ? "" : d.app;
        TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), 13 * dp, e.p.night ? e.p.fg : 0xFF0B0B10);
        s = Draw.ellipsize(t, s, 140 * dp);
        float tw = t.measureText(s);
        float ph = 30 * dp;
        float right = w - 14 * dp - (e.controls ? 52 * dp : 0);
        pill.set(right - tw - ph - 14 * dp, 12 * dp, right, 12 * dp + ph);
        c.drawRoundRect(pill, ph / 2, ph / 2, Draw.fill(e.p.night ? Palette.dim(col, 0.45f) : col));
        float ic = ph * 0.62f;
        float icx = pill.left + ph / 2 + 2 * dp;
        if (d.kind == Hub.Delivery.NAVIGATION) {
            arrow(c, icx, pill.centerY(), ic, t.getColor());
        } else if (d.icon != null) {
            d.icon.setBounds(Math.round(icx - ic / 2), Math.round(pill.centerY() - ic / 2), Math.round(icx + ic / 2), Math.round(pill.centerY() + ic / 2));
            d.icon.draw(c);
        }
        c.drawText(s, pill.left + ph + 6 * dp, pill.centerY() + 4.5f * dp, t);
    }

    /** Returns true if the tap was for the card. */
    boolean tap(float x, float y, Env e) {
        Hub.Delivery d = item(e);
        if (d == null) return false;
        RectF cl = new RectF(close);
        cl.inset(-12 * e.dp, -12 * e.dp);
        if (!close.isEmpty() && cl.contains(x, y)) {
            foldedFor = d.identity();
            return true;
        }
        RectF pl = new RectF(pill);
        pl.inset(-8 * e.dp, -8 * e.dp);
        if (!pill.isEmpty() && pl.contains(x, y)) {
            foldedFor = null;
            return true;
        }
        if (!card.isEmpty() && card.contains(x, y)) {
            Delivery.open(e);
            return true;
        }
        return false;
    }
}
