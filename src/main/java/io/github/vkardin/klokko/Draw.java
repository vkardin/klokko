package io.github.vkardin.klokko;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;

/** Small drawing helpers shared by all faces. Paints are reused to avoid allocations per frame. */
final class Draw {
    static final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    static final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final Path path = new Path();
    static final RectF tmp = new RectF();
    static final RectF tmp2 = new RectF();
    static final Rect bounds = new Rect();

    static {
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    /** The shared path, emptied and back on the normal fill rule. */
    static Path p() {
        path.reset();
        path.setFillType(Path.FillType.WINDING);
        return path;
    }

    static Paint fill(int color) {
        fill.setShader(null);
        fill.setColor(color);
        return fill;
    }

    static Paint stroke(int color, float width) {
        stroke.setShader(null);
        stroke.setColor(color);
        stroke.setStrokeWidth(width);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setPathEffect(null);
        return stroke;
    }

    /** A fresh paint each call, so two texts on one face never share size or colour by accident. */
    static TextPaint text(Typeface tf, float size, int color) {
        TextPaint t = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        t.setTypeface(tf);
        t.setTextSize(size);
        t.setColor(color);
        return t;
    }

    /** Sets the paint size so that s fits in w x h (h measured on cap height of digits). */
    static float fit(Paint p, String s, float w, float h) {
        p.setTextSize(100);
        float tw = p.measureText(s);
        p.getTextBounds("0", 0, 1, bounds);
        float th = bounds.height();
        if (tw <= 0 || th <= 0) return 0;
        float size = Math.min(100 * w / tw, 100 * h / th);
        p.setTextSize(size);
        return size;
    }

    static float fitWidth(Paint p, String s, float w, float maxSize) {
        p.setTextSize(100);
        float tw = p.measureText(s);
        float size = tw <= 0 ? maxSize : Math.min(maxSize, 100 * w / tw);
        p.setTextSize(size);
        return size;
    }

    /** Height of digit glyphs for the current paint, used to center numbers optically. */
    static float capHeight(Paint p) {
        p.getTextBounds("0", 0, 1, bounds);
        return bounds.height();
    }

    static void centered(Canvas c, String s, float cx, float cy, Paint p) {
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(s, cx, cy + capHeight(p) / 2f, p);
        p.setTextAlign(Paint.Align.LEFT);
    }

    static String ellipsize(TextPaint p, String s, float w) {
        if (s == null) return "";
        return TextUtils.ellipsize(s, p, Math.max(0, w), TextUtils.TruncateAt.END).toString();
    }

    static void hand(Canvas c, float cx, float cy, float deg, float len, float tail, Paint p) {
        double a = Math.toRadians(deg - 90);
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
        c.drawLine(cx - cos * tail, cy - sin * tail, cx + cos * len, cy + sin * len, p);
    }

    static float px(float cx, float r, float deg) {
        return cx + (float) Math.cos(Math.toRadians(deg - 90)) * r;
    }

    static float py(float cy, float r, float deg) {
        return cy + (float) Math.sin(Math.toRadians(deg - 90)) * r;
    }

    static void card(Canvas c, RectF r, Env e) {
        if (!e.cards || e.p.night) return;
        float rad = Math.min(28 * e.dp, Math.min(r.width(), r.height()) * 0.12f);
        c.drawRoundRect(r, rad, rad, fill(e.p.card));
    }

    static RectF square(RectF r, float scale) {
        float s = Math.min(r.width(), r.height()) * scale;
        tmp.set(r.centerX() - s / 2, r.centerY() - s / 2, r.centerX() + s / 2, r.centerY() + s / 2);
        return tmp;
    }

    // ---------- tiny vector icons ----------

    static void battery(Canvas c, float x, float y, float h, float level, boolean charging, int color, int fillColor) {
        float w = h * 1.9f;
        float sw = h * 0.12f;
        tmp.set(x, y, x + w, y + h);
        c.drawRoundRect(tmp, h * 0.28f, h * 0.28f, stroke(color, sw));
        tmp.set(x + w + sw, y + h * 0.32f, x + w + sw * 2.4f, y + h * 0.68f);
        c.drawRoundRect(tmp, sw, sw, fill(color));
        float inset = sw * 1.8f;
        float lw = (w - inset * 2) * Math.max(0.04f, Math.min(1, level));
        tmp.set(x + inset, y + inset, x + inset + lw, y + h - inset);
        c.drawRoundRect(tmp, h * 0.12f, h * 0.12f, fill(fillColor));
        if (charging) bolt(c, x + w / 2, y + h / 2, h * 0.75f, level >= 0.45f ? 0xFF000000 : color);
    }

    static void bolt(Canvas c, float cx, float cy, float h, int color) {
        p();
        path.moveTo(cx + h * 0.08f, cy - h * 0.5f);
        path.lineTo(cx - h * 0.28f, cy + h * 0.08f);
        path.lineTo(cx - h * 0.02f, cy + h * 0.08f);
        path.lineTo(cx - h * 0.1f, cy + h * 0.5f);
        path.lineTo(cx + h * 0.28f, cy - h * 0.1f);
        path.lineTo(cx + h * 0.02f, cy - h * 0.1f);
        path.close();
        c.drawPath(path, fill(color));
    }

    /** kind: 0 sun, 1 partly, 2 cloud, 3 fog, 4 rain, 5 snow, 6 storm, 7 moon */
    static void weather(Canvas c, int kind, float cx, float cy, float s, Palette p) {
        int sun = p.night ? p.fg : 0xFFFFC85A;
        int cloud = p.fg;
        switch (kind) {
            case 0: sunIcon(c, cx, cy, s, sun); break;
            case 7: moonIcon(c, cx, cy, s, p.night ? p.fg : 0xFFE8E2FF); break;
            case 1:
                sunIcon(c, cx - s * 0.18f, cy - s * 0.16f, s * 0.75f, sun);
                cloudIcon(c, cx + s * 0.08f, cy + s * 0.1f, s * 0.8f, cloud, p.bg);
                break;
            case 3:
                cloudIcon(c, cx, cy - s * 0.12f, s * 0.85f, cloud, p.bg);
                for (int i = 0; i < 2; i++) {
                    float yy = cy + s * (0.28f + i * 0.14f);
                    c.drawLine(cx - s * 0.36f + i * s * 0.1f, yy, cx + s * 0.3f + i * s * 0.08f, yy, stroke(p.fgDim, s * 0.07f));
                }
                break;
            case 4:
            case 6:
                cloudIcon(c, cx, cy - s * 0.14f, s * 0.85f, cloud, p.bg);
                if (kind == 6) {
                    bolt(c, cx, cy + s * 0.3f, s * 0.36f, sun);
                } else {
                    for (int i = -1; i <= 1; i++) {
                        float xx = cx + i * s * 0.2f;
                        c.drawLine(xx, cy + s * 0.2f, xx - s * 0.06f, cy + s * 0.36f, stroke(p.a1, s * 0.07f));
                    }
                }
                break;
            case 5:
                cloudIcon(c, cx, cy - s * 0.14f, s * 0.85f, cloud, p.bg);
                for (int i = -1; i <= 1; i++) {
                    c.drawCircle(cx + i * s * 0.2f, cy + s * 0.3f + (i == 0 ? s * 0.06f : 0), s * 0.05f, fill(p.fg));
                }
                break;
            default:
                cloudIcon(c, cx, cy, s, cloud, p.bg);
        }
    }

    static void sunIcon(Canvas c, float cx, float cy, float s, int color) {
        c.drawCircle(cx, cy, s * 0.2f, fill(color));
        Paint st = stroke(color, s * 0.07f);
        for (int i = 0; i < 8; i++) {
            float a = i * 45;
            c.drawLine(px(cx, s * 0.31f, a), py(cy, s * 0.31f, a), px(cx, s * 0.42f, a), py(cy, s * 0.42f, a), st);
        }
    }

    static void moonIcon(Canvas c, float cx, float cy, float s, int color) {
        Path moon = new Path();
        moon.addCircle(cx, cy, s * 0.32f, Path.Direction.CW);
        Path cut = new Path();
        cut.addCircle(cx + s * 0.16f, cy - s * 0.12f, s * 0.27f, Path.Direction.CW);
        moon.op(cut, Path.Op.DIFFERENCE);
        c.drawPath(moon, fill(color));
    }

    static void cloudIcon(Canvas c, float cx, float cy, float s, int color, int bg) {
        p();
        path.addCircle(cx - s * 0.2f, cy + s * 0.05f, s * 0.17f, Path.Direction.CW);
        path.addCircle(cx + 0.02f * s, cy - s * 0.08f, s * 0.23f, Path.Direction.CW);
        path.addCircle(cx + s * 0.24f, cy + s * 0.06f, s * 0.16f, Path.Direction.CW);
        tmp2.set(cx - s * 0.37f, cy + s * 0.02f, cx + s * 0.4f, cy + s * 0.22f);
        path.addRoundRect(tmp2, s * 0.1f, s * 0.1f, Path.Direction.CW);
        c.drawPath(path, fill(color));
    }

    static void play(Canvas c, float cx, float cy, float s, int color) {
        p();
        path.moveTo(cx - s * 0.32f, cy - s * 0.42f);
        path.lineTo(cx + s * 0.44f, cy);
        path.lineTo(cx - s * 0.32f, cy + s * 0.42f);
        path.close();
        c.drawPath(path, fill(color));
    }

    static void pause(Canvas c, float cx, float cy, float s, int color) {
        float w = s * 0.22f;
        tmp.set(cx - s * 0.36f, cy - s * 0.4f, cx - s * 0.36f + w, cy + s * 0.4f);
        c.drawRoundRect(tmp, w * 0.3f, w * 0.3f, fill(color));
        tmp.set(cx + s * 0.36f - w, cy - s * 0.4f, cx + s * 0.36f, cy + s * 0.4f);
        c.drawRoundRect(tmp, w * 0.3f, w * 0.3f, fill(color));
    }

    static void skip(Canvas c, float cx, float cy, float s, boolean next, int color) {
        float d = next ? 1 : -1;
        p();
        path.moveTo(cx - d * s * 0.36f, cy - s * 0.34f);
        path.lineTo(cx + d * s * 0.18f, cy);
        path.lineTo(cx - d * s * 0.36f, cy + s * 0.34f);
        path.close();
        c.drawPath(path, fill(color));
        float x = cx + d * s * 0.26f;
        c.drawLine(x, cy - s * 0.32f, x, cy + s * 0.32f, stroke(color, s * 0.12f));
    }

    static void gear(Canvas c, float cx, float cy, float s, int color) {
        Paint st = stroke(color, s * 0.17f);
        st.setStrokeCap(Paint.Cap.BUTT);
        for (int i = 0; i < 8; i++) {
            float a = i * 45 + 22.5f;
            c.drawLine(px(cx, s * 0.26f, a), py(cy, s * 0.26f, a), px(cx, s * 0.44f, a), py(cy, s * 0.44f, a), st);
        }
        c.drawCircle(cx, cy, s * 0.3f, fill(color));
        c.drawCircle(cx, cy, s * 0.13f, fill(0xFF000000));
    }

    private Draw() {}
}
