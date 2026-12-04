package io.github.vkardin.klokko;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.net.Uri;
import android.os.SystemClock;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/** Photo frame: the user's own pictures with a clock on top. */
final class Photos {
    private static Photos instance;

    static synchronized Photos get(Context c) {
        if (instance == null) instance = new Photos(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private Bitmap cur, prev;
    private String curUri, loading;
    long changedAt;

    private Photos(Context c) { ctx = c; }

    static List<String> uris(Context c) {
        String v = Prefs.str(c, Prefs.PHOTOS, "");
        List<String> out = new ArrayList<>();
        for (String s : v.split("\n")) if (!s.trim().isEmpty()) out.add(s.trim());
        return out;
    }

    static void save(Context c, List<String> l) {
        Prefs.get(c).edit().putString(Prefs.PHOTOS, android.text.TextUtils.join("\n", l)).apply();
    }

    String wantedUri() {
        List<String> l = uris(ctx);
        if (l.isEmpty()) return null;
        int sec = Math.max(10, Prefs.integer(ctx, Prefs.PHOTO_INTERVAL, 60));
        long slot = System.currentTimeMillis() / (sec * 1000L);
        return l.get((int) (slot % l.size()));
    }

    /** Current bitmap; kicks off loading of the next one when the slot changes. */
    Bitmap current(Env e) {
        final String want = wantedUri();
        if (want == null) { cur = prev = null; curUri = null; return null; }
        if (!want.equals(curUri) && !want.equals(loading)) {
            loading = want;
            final int max = Math.max(e.ctx.getResources().getDisplayMetrics().widthPixels,
                    e.ctx.getResources().getDisplayMetrics().heightPixels);
            final Hub hub = Hub.get(ctx);
            hub.io.execute(() -> {
                Bitmap b = decode(Uri.parse(want), max);
                hub.main.post(() -> {
                    if (!want.equals(loading)) return;
                    loading = null;
                    prev = cur;
                    cur = b;
                    curUri = want;
                    changedAt = SystemClock.uptimeMillis();
                    hub.changed();
                });
            });
        }
        return cur;
    }

    Bitmap previous() { return prev; }

    float fade(Env e) {
        return Math.min(1f, (e.uptime - changedAt) / 900f);
    }

    private Bitmap decode(Uri u, final int max) {
        if (android.os.Build.VERSION.SDK_INT < 28) {
            try (java.io.InputStream in = ctx.getContentResolver().openInputStream(u)) {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inSampleSize = 2;
                return android.graphics.BitmapFactory.decodeStream(in, null, o);
            } catch (Exception | OutOfMemoryError e) {
                return null;
            }
        }
        try {
            ImageDecoder.Source src = ImageDecoder.createSource(ctx.getContentResolver(), u);
            return ImageDecoder.decodeBitmap(src, (dec, info, s) -> {
                int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                int sample = 1;
                while (Math.max(w, h) / (sample * 2) >= max) sample *= 2;
                dec.setTargetSampleSize(sample);
                dec.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    static final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    static final Matrix m = new Matrix();

    /** Draws b to cover r (center crop), with zoom and pan for slow motion. */
    static void drawCover(Canvas c, Bitmap b, RectF r, float radius, float alpha, float zoom, float panX, float panY) {
        if (b == null || b.isRecycled()) return;
        float scale = Math.max(r.width() / b.getWidth(), r.height() / b.getHeight()) * zoom;
        float dx = r.centerX() - b.getWidth() * scale / 2 + panX * (b.getWidth() * scale - r.width()) / 2;
        float dy = r.centerY() - b.getHeight() * scale / 2 + panY * (b.getHeight() * scale - r.height()) / 2;
        m.setScale(scale, scale);
        m.postTranslate(dx, dy);
        BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        s.setLocalMatrix(m);
        bmp.setShader(s);
        bmp.setAlpha(Math.round(255 * Math.max(0, Math.min(1, alpha))));
        c.drawRoundRect(r, radius, radius, bmp);
        bmp.setShader(null);
        bmp.setAlpha(255);
    }

    static List<Face> faces() {
        List<Face> l = new ArrayList<>();
        l.add(new Full());
        l.add(new Split());
        l.add(new Polaroid());
        return l;
    }

    abstract static class PhotoFace extends Face {
        PhotoFace(String id, int name) { super(id, name); }

        @Override long tick(Env e) {
            Photos ph = Photos.get(e.ctx);
            if (e.uptime - ph.changedAt < 1000) return TICK_FRAME;
            if (Prefs.bool(e.ctx, Prefs.PHOTO_MOTION, false) && !e.p.night) return 66;
            int sec = Math.max(10, Prefs.integer(e.ctx, Prefs.PHOTO_INTERVAL, 60));
            return Math.min(e.seconds ? TICK_SECOND : TICK_MINUTE, sec * 1000L);
        }

        /** Photo with crossfade and optional slow zoom. */
        void photo(Canvas c, RectF r, float radius, Env e) {
            Photos ph = Photos.get(e.ctx);
            Bitmap b = ph.current(e);
            float dim = e.p.night ? 0.3f : 1f;
            float t = ph.fade(e);
            float zoom = 1f, px = 0, py = 0;
            if (Prefs.bool(e.ctx, Prefs.PHOTO_MOTION, false) && !e.p.night) {
                double k = ((e.uptime - ph.changedAt) / 1000.0) / Math.max(10, Prefs.integer(e.ctx, Prefs.PHOTO_INTERVAL, 60));
                zoom = 1.02f + 0.08f * (float) Math.min(1, k);
                px = (float) Math.sin(ph.changedAt % 7 + k * 1.2) * 0.6f;
                py = (float) Math.cos(ph.changedAt % 5 + k) * 0.4f;
            }
            if (t < 1 && ph.previous() != null) drawCover(c, ph.previous(), r, radius, dim, zoom, px, py);
            drawCover(c, b, r, radius, dim * t, zoom, px, py);
        }

        boolean empty(Canvas c, RectF r, Env e) {
            if (Photos.get(e.ctx).current(e) != null || !uris(e.ctx).isEmpty()) return false;
            Palette p = e.p;
            float s = Math.min(r.width(), r.height());
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), s * 0.06f, p.fg);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.str(R.string.photos_empty), r.centerX(), r.centerY(), t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.045f, p.fgDim);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.str(R.string.hint_photos), r.centerX(), r.centerY() + s * 0.1f, t);
            t.setTextAlign(Paint.Align.LEFT);
            return true;
        }
    }

    /** Full-bleed photo, time in the corner like StandBy. */
    static final class Full extends PhotoFace {
        Full() { super("photo_full", R.string.p_full); }

        @Override void draw(Canvas c, RectF r, Env e) {
            if (empty(c, r, e)) return;
            RectF full = new RectF(r);
            full.inset(-r.left, -r.top);
            photo(c, full, 0, e);
            if (!Prefs.bool(e.ctx, Prefs.PHOTO_CLOCK, true)) return;
            Paint f = Draw.fill(0xFF000000);
            f.setShader(new LinearGradient(0, full.top, 0, full.top + full.height() * 0.45f, 0x99000000, 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(full, f);
            f.setShader(null);
            float sz = Math.min(r.width(), r.height()) * 0.2f;
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.SEMIBOLD), sz, 0xFFFFFFFF);
            if (e.p.night) t.setColor(e.p.fg);
            t.setShadowLayer(sz * 0.08f, 0, 0, 0x66000000);
            float cap = Draw.capHeight(t);
            c.drawText(e.hh() + ":" + e.mm(), r.left, r.top + cap, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), sz * 0.2f, e.p.night ? e.p.fgDim : 0xE6FFFFFF);
            t.setShadowLayer(sz * 0.05f, 0, 0, 0x66000000);
            c.drawText(e.weekday() + ", " + e.dateLong(), r.left + sz * 0.03f, r.top + cap + sz * 0.38f, t);
            t.clearShadowLayer();
            Status.draw(c, r.right, r.top + sz * 0.22f, sz * 0.2f, Status.BOTH, Status.RIGHT, e.p.night ? e.p.fgDim : 0xE6FFFFFF, e);
        }
    }

    /** Photo on one side, big clock on the other. */
    static final class Split extends PhotoFace {
        Split() { super("photo_split", R.string.p_split); }

        @Override void draw(Canvas c, RectF r, Env e) {
            if (empty(c, r, e)) return;
            boolean wide = r.width() > r.height();
            RectF pr = new RectF(r), cr = new RectF(r);
            if (wide) { pr.right = r.left + r.width() * 0.5f; cr.left = r.left + r.width() * 0.56f; }
            else { pr.bottom = r.top + r.height() * 0.5f; cr.top = r.top + r.height() * 0.56f; }
            photo(c, pr, Math.min(32 * e.dp, pr.width() * 0.08f), e);
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.LIGHT), 10, e.p.fg);
            Draw.fit(t, "00:00", cr.width() * 0.95f, cr.height() * 0.32f);
            float cap = Draw.capHeight(t);
            c.drawText(e.hh() + ":" + e.mm(), cr.left, cr.centerY() + cap / 2, t);
            TextPaint d = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), Math.max(13 * e.dp, cap * 0.18f), e.p.a1);
            c.drawText(e.weekday(), cr.left, cr.centerY() - cap / 2 - d.getTextSize() * 1.6f, d);
            d.setColor(e.p.fgDim);
            c.drawText(e.dateLong(), cr.left, cr.centerY() - cap / 2 - d.getTextSize() * 0.35f, d);
            String below = Clocks.lineBelow(e);
            if (below != null) {
                d.setTypeface(Fonts.get(e.ctx, Fonts.TEXT));
                c.drawText(Draw.ellipsize(d, below, cr.width()), cr.left, cr.centerY() + cap / 2 + d.getTextSize() * 2f, d);
            }
        }
    }

    /** Instant-film frame, slightly tilted, with handwritten-style date. */
    static final class Polaroid extends PhotoFace {
        Polaroid() { super("photo_polaroid", R.string.p_polaroid); }

        @Override void draw(Canvas c, RectF r, Env e) {
            if (empty(c, r, e)) return;
            boolean wide = r.width() > r.height();
            float h = wide ? r.height() * 0.92f : r.width() * 1.05f;
            float w = h * 0.84f;
            float cx = wide ? r.left + r.width() * 0.3f : r.centerX();
            float cy = wide ? r.centerY() : r.top + r.height() * 0.38f;
            RectF frame = new RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
            c.save();
            c.rotate(-3.5f, cx, cy);
            c.drawRoundRect(frame, w * 0.02f, w * 0.02f, Draw.fill(e.p.night ? 0xFF2A1010 : 0xFFF4F1EA));
            float pad = w * 0.06f;
            RectF pr = new RectF(frame.left + pad, frame.top + pad, frame.right - pad, frame.top + pad + (w - pad * 2));
            photo(c, pr, w * 0.01f, e);
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.SERIF_ITALIC), (frame.bottom - pr.bottom) * 0.38f, e.p.night ? 0xFF6A2A22 : 0xFF3A3632);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.dateLong(), frame.centerX(), pr.bottom + (frame.bottom - pr.bottom) * 0.62f, t);
            t.setTextAlign(Paint.Align.LEFT);
            c.restore();
            RectF cr = wide ? new RectF(r.left + r.width() * 0.6f, r.top, r.right, r.bottom)
                    : new RectF(r.left, frame.bottom + r.height() * 0.06f, r.right, r.bottom);
            TextPaint tt = Draw.text(Fonts.get(e.ctx, Fonts.SERIF), 10, e.p.fg);
            Draw.fit(tt, "00:00", cr.width() * 0.9f, cr.height() * 0.28f);
            float cap = Draw.capHeight(tt);
            tt.setTextAlign(wide ? Paint.Align.LEFT : Paint.Align.CENTER);
            c.drawText(e.hh() + ":" + e.mm(), wide ? cr.left : cr.centerX(), cr.centerY() + cap / 2, tt);
            tt.setTextAlign(Paint.Align.LEFT);
        }
    }
}
