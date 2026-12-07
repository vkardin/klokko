package io.github.vkardin.klokko;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/** Delivery and taxi status pages, read from the apps' own notifications. */
final class Delivery {

    static List<Face> faces() {
        List<Face> l = new ArrayList<>();
        l.add(new Status());
        l.add(new WithClock());
        return l;
    }

    static Hub.Delivery current(Env e) {
        if (e.hub == null || e.hub.deliveries.isEmpty()) return null;
        return e.hub.deliveries.get(0);
    }

    static boolean empty(Canvas c, RectF r, Env e) {
        if (current(e) != null) return false;
        Palette p = e.p;
        float s = Math.min(r.width(), r.height());
        boolean allowed = NoctaListener.isEnabled(e.ctx);
        TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), s * 0.06f, p.fg);
        t.setTextAlign(Paint.Align.CENTER);
        c.drawText(e.str(allowed ? R.string.delivery_none : R.string.music_needs_access), r.centerX(), r.centerY(), t);
        t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.042f, p.fgDim);
        t.setTextAlign(Paint.Align.CENTER);
        c.drawText(e.str(R.string.delivery_none_sub), r.centerX(), r.centerY() + s * 0.1f, t);
        t.setTextAlign(Paint.Align.LEFT);
        return true;
    }

    static void open(Env e) {
        Hub.Delivery d = current(e);
        if (d == null) return;
        if (d.open == null || d.dismissed) {
            launchApp(e, d);
            return;
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
                o.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                d.open.send(e.ctx, 0, null, null, null, null, o.toBundle());
            } else {
                d.open.send();
            }
        } catch (Exception ex) {
            launchApp(e, d);
        }
    }

    static void launchApp(Env e, Hub.Delivery d) {
        try {
            android.content.Intent i = e.ctx.getPackageManager().getLaunchIntentForPackage(d.pkg);
            if (i != null) e.ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException ignored) {}
    }

    static int accent(Hub.Delivery d, Env e) {
        if (e.p.night) return e.p.a1;
        String p = d.pkg.toLowerCase();
        if (d.kind == Hub.Delivery.NAVIGATION) return 0xFF5BD68A;
        if (p.contains("glovo")) return 0xFFFFC244;
        if (p.contains("bolt") || p.contains("mtakso")) return 0xFF34D186;
        if (p.contains("wolt")) return 0xFF39B6E8;
        if (p.contains("uklon")) return 0xFFFFD200;
        return e.p.a1;
    }

    /**
     * Progress bar: real progress if the app gives it, otherwise an animated pulse. Android 16 live
     * updates add coloured segments (legs of a trip), points (stops) and a tracker icon (the car).
     */
    static void bar(Canvas c, float x, float y, float w, float h, Hub.Delivery d, int color, Env e) {
        boolean known = d.max > 0 && d.progress >= 0;
        float f = known ? Math.max(0, Math.min(1, d.progress / (float) d.max)) : 0;
        float fx = x + w * f;
        if (d.segLen != null && known) {
            int total = 0;
            for (int l : d.segLen) total += l;
            float gap = d.segLen.length > 1 ? Math.min(3 * e.dp, w * 0.01f) : 0;
            float sx = x;
            for (int i = 0; i < d.segLen.length; i++) {
                float sw = w * d.segLen[i] / (float) Math.max(1, total);
                float l = sx + (i > 0 ? gap / 2 : 0), r = sx + sw - (i < d.segLen.length - 1 ? gap / 2 : 0);
                int sc = segColor(d.segColor[i], color, e);
                if (r > l) {
                    Draw.tmp.set(l, y, r, y + h);
                    c.drawRoundRect(Draw.tmp, h / 2, h / 2, Draw.fill(Palette.alpha(sc, 0.22f)));
                    if (fx > l) {
                        c.save();
                        c.clipRect(l, y - 1, Math.min(r, fx), y + h + 1);
                        c.drawRoundRect(Draw.tmp, h / 2, h / 2, Draw.fill(sc));
                        c.restore();
                    }
                }
                sx += sw;
            }
        } else if (known) {
            Draw.tmp.set(x, y, x + w, y + h);
            c.drawRoundRect(Draw.tmp, h / 2, h / 2, Draw.fill(Palette.alpha(color, 0.18f)));
            Draw.tmp.set(x, y, x + Math.max(h, w * f), y + h);
            c.drawRoundRect(Draw.tmp, h / 2, h / 2, Draw.fill(color));
        } else {
            Draw.tmp.set(x, y, x + w, y + h);
            c.drawRoundRect(Draw.tmp, h / 2, h / 2, Draw.fill(Palette.alpha(color, 0.18f)));
            float t = (e.uptime % 2400) / 2400f;
            float seg = w * 0.28f;
            float sx = x + (w + seg) * t - seg;
            c.save();
            c.clipRect(x, y, x + w, y + h);
            Draw.tmp.set(sx, y, sx + seg, y + h);
            c.drawRoundRect(Draw.tmp, h / 2, h / 2, Draw.fill(color));
            c.restore();
            return;
        }
        if (d.pointPos != null) {
            for (int i = 0; i < d.pointPos.length; i++) {
                float px = x + w * Math.max(0, Math.min(1, d.pointPos[i] / (float) d.max));
                int pc = segColor(d.pointColor[i], color, e);
                c.drawCircle(px, y + h / 2, h * 1.05f, Draw.fill(e.p.bg));
                c.drawCircle(px, y + h / 2, h * 0.75f, Draw.fill(px <= fx ? pc : Palette.alpha(pc, 0.6f)));
            }
        }
        float tx = Math.max(x + h / 2, fx - h / 2);
        if (d.tracker != null) {
            float ts = Math.max(h * 3.4f, 18 * e.dp);
            c.drawCircle(tx, y + h / 2, ts * 0.62f, Draw.fill(e.p.bg));
            d.tracker.setBounds(Math.round(tx - ts / 2), Math.round(y + h / 2 - ts / 2), Math.round(tx + ts / 2), Math.round(y + h / 2 + ts / 2));
            d.tracker.setAlpha(e.p.night ? 150 : 255);
            d.tracker.draw(c);
            d.tracker.setAlpha(255);
        } else {
            c.drawCircle(tx, y + h / 2, h * 1.1f, Draw.fill(color));
        }
    }

    /** The app's own segment colour, unless it is missing, too dark for the black screen or it is night. */
    static int segColor(int c, int fallback, Env e) {
        if (e.p.night || (c >>> 24) == 0) return fallback;
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(c, hsv);
        if (hsv[2] < 0.35f) return fallback;
        return c | 0xFF000000;
    }

    abstract static class DFace extends Face {
        final RectF close = new RectF();
        DFace(String id, int name) { super(id, name); }

        /** Close button in the top right corner and a note when the notification was swiped away. */
        void chrome(Canvas c, RectF r, Hub.Delivery d, Env e) {
            float bs = 40 * e.dp;
            close.set(r.right - bs, r.top - bs * 0.1f, r.right, r.top + bs * 0.9f);
            c.drawCircle(close.centerX(), close.centerY(), bs / 2, Draw.fill(Palette.alpha(e.p.fg, 0.1f)));
            float x = bs * 0.17f;
            Paint st = Draw.stroke(e.p.fgDim, 2 * e.dp);
            c.drawLine(close.centerX() - x, close.centerY() - x, close.centerX() + x, close.centerY() + x, st);
            c.drawLine(close.centerX() + x, close.centerY() - x, close.centerX() - x, close.centerY() + x, st);
            if (d.dismissed) {
                TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), 12 * e.dp, e.p.fgDim);
                t.setTextAlign(Paint.Align.RIGHT);
                c.drawText(e.str(d.done() ? R.string.d_done : R.string.d_hidden) + " · " + Ua.since(e, d.when), close.left - 10 * e.dp,
                        close.centerY() + 4 * e.dp, t);
                t.setTextAlign(Paint.Align.LEFT);
            }
        }

        @Override long tick(Env e) {
            Hub.Delivery d = current(e);
            if (d != null && !e.p.night && (d.near() || !(d.max > 0))) return TICK_FRAME;
            return e.seconds ? TICK_SECOND : TICK_MINUTE;
        }

        @Override boolean tap(float x, float y, RectF r, Env e) {
            if (current(e) == null) return false;
            RectF cl = new RectF(close);
            cl.inset(-10 * e.dp, -10 * e.dp);
            if (cl.contains(x, y)) { e.hub.clearDelivery(); return true; }
            open(e);
            return true;
        }
    }

    /** Big status card: app, ETA, progress, text and picture. */
    static final class Status extends DFace {
        Status() { super("delivery_status", R.string.d_status); }

        @Override void draw(Canvas c, RectF r, Env e) {
            if (empty(c, r, e)) return;
            Hub.Delivery d = current(e);
            Palette p = e.p;
            int col = accent(d, e);
            boolean wide = r.width() > r.height();
            float s = Math.min(r.width(), r.height());
            // header: icon + app name + time
            float ic = s * 0.11f;
            if (d.icon != null) {
                d.icon.setBounds((int) r.left, (int) r.top, (int) (r.left + ic), (int) (r.top + ic));
                if (p.night) d.icon.setAlpha(120);
                d.icon.draw(c);
                d.icon.setAlpha(255);
            }
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), ic * 0.42f, p.fg);
            String head = d.app == null ? "" : d.app;
            long since = e.hub.deliverySince(d);
            if (since > 0) head += "  ·  " + e.str(R.string.d_elapsed) + " " + Ua.since(e, since);
            c.drawText(head, r.left + ic * 1.3f, r.top + ic * 0.68f, t);
            if (d.near()) {
                float k = 0.5f + 0.5f * (float) Math.sin(e.uptime / 300.0);
                RectF fr = new RectF(r);
                fr.inset(-r.left * 0.6f, -r.top * 0.6f);
                c.drawRoundRect(fr, s * 0.06f, s * 0.06f, Draw.stroke(Palette.alpha(col, 0.4f + 0.6f * k), 4 * e.dp));
            }
            chrome(c, r, d, e);

            RectF body = new RectF(r.left, r.top + ic * 1.7f, r.right, r.bottom);
            float textW = body.width();
            if (d.picture != null && wide) {
                float ps = Math.min(body.height() * 0.8f, body.width() * 0.3f);
                RectF pr = new RectF(body.right - ps, body.top, body.right, body.top + ps);
                Photos.drawCover(c, d.picture, pr, ps * 0.14f, p.night ? 0.35f : 1f, 1f, 0, 0);
                textW = body.width() - ps - s * 0.06f;
            }
            String eta = d.eta();
            float y = body.top;
            if (eta != null) {
                TextPaint big = Draw.text(Fonts.get(e.ctx, Fonts.BLACK), s * 0.22f, col);
                Draw.fitWidth(big, eta, textW, s * 0.22f);
                float cap = Draw.capHeight(big);
                c.drawText(eta, body.left - cap * 0.02f, y + cap, big);
                y += cap + s * 0.07f;
            }
            TextPaint tt = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            tt.setTypeface(Fonts.get(e.ctx, Fonts.TEXT_BOLD));
            tt.setTextSize(s * (eta != null ? 0.07f : 0.1f));
            tt.setColor(p.fg);
            StaticLayout tl = layout(d.title, tt, (int) textW, 2);
            text(c, tl, body.left, y);
            y += tl.getHeight() + s * 0.02f;
            TextPaint bt = new TextPaint(tt);
            bt.setTypeface(Fonts.get(e.ctx, Fonts.TEXT));
            bt.setTextSize(s * 0.05f);
            bt.setColor(p.fgDim);
            String body2 = d.text + (d.sub != null && !d.sub.isEmpty() ? " · " + d.sub : "");
            StaticLayout bl = layout(body2, bt, (int) textW, 3);
            text(c, bl, body.left, y);
            float bh = Math.max(6 * e.dp, s * 0.025f);
            bar(c, body.left, r.bottom - bh - s * 0.08f, textW, bh, d, col, e);
            TextPaint hint = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.038f, p.fgDim);
            c.drawText(e.str(R.string.delivery_tap), body.left, r.bottom - s * 0.005f, hint);
            if (e.hub.deliveries.size() > 1) {
                hint.setTextAlign(Paint.Align.RIGHT);
                c.drawText("+" + (e.hub.deliveries.size() - 1), r.right, r.bottom - s * 0.005f, hint);
                hint.setTextAlign(Paint.Align.LEFT);
            }
        }
    }

    /** Big clock with a delivery strip under it. */
    static final class WithClock extends DFace {
        WithClock() { super("delivery_clock", R.string.d_clock); }

        @Override void draw(Canvas c, RectF r, Env e) {
            Palette p = e.p;
            Hub.Delivery d = current(e);
            float s = Math.min(r.width(), r.height());
            RectF top = new RectF(r.left, r.top, r.right, r.top + r.height() * (d == null ? 1f : 0.6f));
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.LIGHT), 10, p.fg);
            String time = e.hh() + ":" + e.mm();
            Draw.fit(t, time, top.width() * 0.8f, top.height() * 0.62f);
            Draw.centered(c, time, top.centerX(), top.centerY(), t);
            if (d == null) {
                TextPaint h = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.045f, p.fgDim);
                h.setTextAlign(Paint.Align.CENTER);
                c.drawText(e.str(R.string.delivery_none), r.centerX(), r.bottom - s * 0.04f, h);
                h.setTextAlign(Paint.Align.LEFT);
                return;
            }
            int col = accent(d, e);
            chrome(c, r, d, e);
            RectF strip = new RectF(r.left, top.bottom + s * 0.04f, r.right, r.bottom);
            Draw.card(c, strip, e);
            float pad = s * 0.05f;
            float ic = strip.height() * 0.42f;
            if (d.icon != null) {
                d.icon.setBounds((int) (strip.left + pad), (int) (strip.top + pad), (int) (strip.left + pad + ic), (int) (strip.top + pad + ic));
                d.icon.draw(c);
            }
            float x = strip.left + pad * 1.6f + ic;
            String eta = d.eta();
            float right = strip.right - pad;
            if (eta != null) {
                TextPaint et = Draw.text(Fonts.get(e.ctx, Fonts.BLACK), strip.height() * 0.34f, col);
                et.setTextAlign(Paint.Align.RIGHT);
                c.drawText(eta, right, strip.top + pad + ic * 0.8f, et);
                right -= et.measureText(eta) + pad;
                et.setTextAlign(Paint.Align.LEFT);
            }
            TextPaint tt = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), strip.height() * 0.17f, p.fg);
            c.drawText(Draw.ellipsize(tt, d.title, right - x), x, strip.top + pad + ic * 0.45f, tt);
            tt = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), strip.height() * 0.14f, p.fgDim);
            c.drawText(Draw.ellipsize(tt, d.text, right - x), x, strip.top + pad + ic * 0.95f, tt);
            float bh = Math.max(5 * e.dp, strip.height() * 0.06f);
            bar(c, strip.left + pad, strip.bottom - pad - bh, strip.width() - pad * 2, bh, d, col, e);
        }
    }

    static StaticLayout layout(String s, TextPaint p, int w, int max) {
        if (s == null) s = "";
        return StaticLayout.Builder.obtain(s, 0, s.length(), p, Math.max(1, w))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(max)
                .setEllipsize(android.text.TextUtils.TruncateAt.END).build();
    }

    static void text(Canvas c, StaticLayout l, float x, float y) {
        c.save();
        c.translate(x, y);
        l.draw(c);
        c.restore();
    }

    /** Widget version for the smart stack. */
    static final class Widget extends Face {
        Widget() { super("delivery", R.string.page_delivery); }

        @Override long tick(Env e) { return TICK_MINUTE; }

        @Override boolean tap(float x, float y, RectF r, Env e) {
            if (current(e) == null || !r.contains(x, y)) return false;
            open(e);
            return true;
        }

        @Override void draw(Canvas c, RectF r, Env e) {
            RectF in = Widgets.inner(c, r, e);
            Palette p = e.p;
            float y = Widgets.title(c, in, e.str(R.string.page_delivery), p.a1, e);
            Hub.Delivery d = current(e);
            if (d == null) {
                Widgets.hint(c, new RectF(in.left, y, in.right, in.bottom), e.str(R.string.delivery_none), e);
                return;
            }
            int col = accent(d, e);
            float s = Math.min(in.width(), in.height());
            String eta = d.eta();
            if (eta != null) {
                TextPaint big = Draw.text(Fonts.get(e.ctx, Fonts.BLACK), s * 0.26f, col);
                Draw.fitWidth(big, eta, in.width(), s * 0.26f);
                float cap = Draw.capHeight(big);
                c.drawText(eta, in.left, y + cap, big);
                y += cap + s * 0.08f;
            }
            TextPaint tt = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            tt.setTypeface(Fonts.get(e.ctx, Fonts.TEXT_BOLD));
            tt.setTextSize(s * 0.085f);
            tt.setColor(p.fg);
            StaticLayout tl = layout(d.title, tt, (int) in.width(), 2);
            text(c, tl, in.left, y);
            y += tl.getHeight() + s * 0.02f;
            TextPaint bt = new TextPaint(tt);
            bt.setTypeface(Fonts.get(e.ctx, Fonts.TEXT));
            bt.setTextSize(s * 0.065f);
            bt.setColor(p.fgDim);
            text(c, layout(d.text, bt, (int) in.width(), 3), in.left, y);
            float bh = Math.max(5 * e.dp, s * 0.03f);
            bar(c, in.left, in.bottom - bh, in.width(), bh, d, col, e);
        }
    }

    private Delivery() {}
}
