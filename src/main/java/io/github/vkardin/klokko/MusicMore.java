package io.github.vkardin.klokko;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/** Player faces added in 3.0: the cover over the whole screen, and the queue. */
final class MusicMore {

    // ------------------------------------------------------------------ cover

    /**
     * The album cover over the whole screen, slowly drifting, with the current line of the lyrics and
     * the title over a dark fade at the bottom. The buttons come up with a tap.
     */
    static final class Cover extends Music.MusicFace {
        private int shown = -2;
        private long changedAt;
        private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final android.graphics.Matrix mtx = new android.graphics.Matrix();

        Cover() { super("cover", R.string.m_cover); }

        @Override boolean smoothAtNight() { return false; }

        @Override long tick(Env e) {
            if (e.uptime - changedAt < 450) return TICK_FRAME;
            if (e.hub != null && e.hub.media.playing) return e.smooth && !e.p.night ? TICK_FRAME : TICK_FAST;
            return e.seconds ? TICK_SECOND : TICK_MINUTE;
        }

        @Override void draw(Canvas c, RectF r, Env e) {
            if (Music.empty(c, r, e)) return;
            MediaHub m = e.hub.media;
            Palette p = e.p;
            float ov = 14 * e.dp;   // a little past the edges, so the burn-in shift never shows a seam
            float sw = e.viewW > 0 ? e.viewW : r.right + r.left, sh0 = e.viewH > 0 ? e.viewH : r.bottom + r.top;
            RectF s = new RectF(-ov, -ov, sw + ov, sh0 + ov);
            Bitmap b = m.art;
            if (b != null && !b.isRecycled()) {
                try {
                    Bitmap src = b;
                    // the drift follows the song, so it stands still while paused
                    float t = (m.position() % 48_000L) / 48_000f;
                    float zoom = 1.04f + 0.03f * (float) Math.sin(t * Math.PI * 2);
                    float scale = Math.max(s.width() / src.getWidth(), s.height() / src.getHeight()) * zoom;
                    float dx = (float) Math.cos(t * Math.PI * 2) * s.width() * 0.012f;
                    mtx.setScale(scale, scale);
                    mtx.postTranslate(s.centerX() - src.getWidth() * scale / 2 + dx, s.centerY() - src.getHeight() * scale / 2);
                    BitmapShader sh = new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    sh.setLocalMatrix(mtx);
                    bmp.setShader(sh);
                    bmp.setAlpha(p.night ? 70 : 255);
                    c.drawRect(s, bmp);
                    bmp.setShader(null);
                    bmp.setAlpha(255);
                } catch (RuntimeException ignored) {
                }
            } else {
                Music.backdrop(c, r, m, 0.8f, e);
                Music.note(c, s.centerX(), s.centerY() - s.height() * 0.1f, Math.min(s.width(), s.height()) * 0.3f, p.fgFaint);
            }
            // fades: a light one at the top for the pills, a deep one at the bottom for the text
            Paint f = Draw.fill(0xFF000000);
            f.setShader(new LinearGradient(0, s.top, 0, s.top + s.height() * 0.22f, 0x8C000000, 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(s.left, s.top, s.right, s.top + s.height() * 0.22f, f);
            float fadeTop = s.top + s.height() * 0.38f;
            f.setShader(new LinearGradient(0, fadeTop, 0, s.bottom, 0x00000000, 0xF0000000, Shader.TileMode.CLAMP));
            c.drawRect(s.left, fadeTop, s.right, s.bottom, f);
            f.setShader(null);

            float m0 = Math.min(r.width(), r.height());
            boolean wide = r.width() > r.height();
            float tx = r.left + r.width() * 0.04f;
            float tw = r.width() * (wide ? 0.62f : 0.92f);
            float ts = Math.max(15 * e.dp, m0 * 0.06f);
            float bottom = r.bottom - r.height() * 0.03f;
            // progress, then artist and title, from the bottom up
            float bh = Math.max(3 * e.dp, ts * 0.1f);
            int accent = p.night ? p.a1 : 0xFFFFFFFF;
            if (e.controls) {
                seekBar(c, tx, bottom - bh, r.width() * 0.92f, bh, m, accent, e);
            } else {
                seekRect.setEmpty();
                progress(c, tx, bottom - bh, r.width() * 0.92f, bh, m, Palette.alpha(accent, 0.8f), e);
            }
            float y = bottom - bh - ts * 0.9f;
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), ts * 0.72f, Palette.alpha(p.night ? p.fg : 0xFFFFFFFF, 0.75f));
            c.drawText(Draw.ellipsize(t, m.artist == null ? "" : m.artist, tw), tx, y, t);
            y -= ts * 1.1f;
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), ts, p.night ? p.fg : 0xFFFFFFFF);
            c.drawText(Draw.ellipsize(t, m.title, tw), tx, y, t);
            y -= ts * 1.35f;
            lyrics(c, tx, y, tw, r, m, e);

            if (e.controls) {
                float cs = Math.max(ts * 0.95f, 54 * e.dp);
                float ccx = wide ? r.right - r.width() * 0.03f - cs * 2.4f : r.centerX();
                float ccy = wide ? bottom - bh - Music.MusicFace.controlsBelow(cs) - ts * 0.6f : r.top + r.height() * 0.42f;
                controls(c, ccx, ccy, cs, e);
            } else {
                bPrev.setEmpty();
                bPlay.setEmpty();
                bNext.setEmpty();
                actionRects.clear();
                actionRuns.clear();
            }
        }

        /** The line being sung, large, with the previous one fading above it. Drawn upwards from y. */
        private void lyrics(Canvas c, float x, float y, float w, RectF r, MediaHub m, Env e) {
            Lyrics L = m.lyrics;
            if (L.state != Lyrics.SYNCED || L.lines.isEmpty()) return;
            int idx = L.index(m.position() + 250);
            if (idx != shown) {
                if (shown != -2) changedAt = e.uptime;
                shown = idx;
            }
            if (idx < 0 || idx >= L.lines.size()) return;
            String line = L.lines.get(idx);
            if (line.isEmpty()) line = "♪";
            float big = Math.min(Math.min(r.width(), r.height()) * 0.085f, w * 0.08f);
            float anim = Math.min(1, (e.uptime - changedAt) / 420f);
            anim = 1 - (1 - anim) * (1 - anim) * (1 - anim);
            TextPaint cur = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            cur.setTypeface(Fonts.get(e.ctx, Fonts.TEXT_BOLD));
            cur.setTextSize(big);
            cur.setColor(e.p.night ? e.p.fg : 0xFFFFFFFF);
            cur.setAlpha(Math.round(120 + 135 * anim));
            StaticLayout cl = Music.LyricsFace.layout(line, cur, (int) w, 2);
            float top = y - cl.getHeight() + (1 - anim) * big * 0.8f;
            if (top < r.top + r.height() * 0.12f) return;
            Music.LyricsFace.draw(c, cl, x, top);
            if (idx > 0 && !L.lines.get(idx - 1).isEmpty()) {
                TextPaint prev = new TextPaint(cur);
                prev.setTypeface(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM));
                prev.setTextSize(big * 0.58f);
                prev.setAlpha(Math.round(110 * anim));
                StaticLayout pl = Music.LyricsFace.layout(L.lines.get(idx - 1), prev, (int) w, 1);
                float py = top - pl.getHeight() - big * 0.3f;
                if (py > r.top + r.height() * 0.1f) Music.LyricsFace.draw(c, pl, x, py);
            }
        }

        @Override boolean tap(float x, float y, RectF r, Env e) {
            if (!e.controls) return false;   // the first tap only brings up the buttons
            return super.tap(x, y, r, e);
        }
    }

    // ------------------------------------------------------------------ queue

    /** Now playing on one side, the coming tracks on the other; tap a track to play it. */
    static final class Queue extends Music.MusicFace {
        private final List<RectF> rows = new ArrayList<>();
        private final List<Long> ids = new ArrayList<>();
        private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        Queue() { super("queue", R.string.m_queue); }

        @Override long tick(Env e) {
            if (e.hub != null && e.hub.media.playing) return TICK_SECOND;
            return TICK_MINUTE;
        }

        @Override void draw(Canvas c, RectF r, Env e) {
            rows.clear();
            ids.clear();
            if (Music.empty(c, r, e)) return;
            MediaHub m = e.hub.media;
            Palette p = e.p;
            Music.backdrop(c, r, m, 0.45f, e);
            boolean wide = r.width() > r.height() * 1.1f;
            float s = Math.min(r.width(), r.height());
            RectF now = new RectF(), list = new RectF();
            if (wide) {
                now.set(r.left, r.top, r.left + r.width() * 0.4f, r.bottom);
                list.set(now.right + r.width() * 0.05f, r.top + s * 0.02f, r.right, r.bottom);
            } else {
                now.set(r.left, r.top, r.right, r.top + r.height() * 0.5f);
                list.set(r.left, now.bottom + s * 0.04f, r.right, r.bottom);
            }
            // now playing
            float ts = Math.max(13 * e.dp, s * 0.048f);
            float cs = Math.max(s * 0.1f, 52 * e.dp);
            float art = Math.min(now.width() * (wide ? 0.62f : 0.4f), now.height() - ts * 4.2f - cs * 1.1f - Music.MusicFace.controlsBelow(cs));
            art = Math.max(art, s * 0.15f);
            RectF ar = new RectF(now.centerX() - art / 2, now.top, now.centerX() + art / 2, now.top + art);
            Music.art(c, ar, m, art * 0.08f, e);
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), ts, p.fg);
            t.setTextAlign(Paint.Align.CENTER);
            float ty = ar.bottom + ts * 1.5f;
            c.drawText(Draw.ellipsize(t, m.title, now.width()), now.centerX(), ty, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), ts * 0.85f, p.fgDim);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(Draw.ellipsize(t, m.artist == null ? "" : m.artist, now.width()), now.centerX(), ty + ts * 1.25f, t);
            float bw = Math.min(now.width(), art * 1.25f);
            seekBar(c, now.centerX() - bw / 2, ty + ts * 2.0f, bw, Math.max(4 * e.dp, ts * 0.2f), m, p.night ? p.a1 : m.c1, e);
            controls(c, now.centerX(), ty + ts * 2.4f + cs * 0.75f, cs, e);

            // queue
            TextPaint h = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), ts * 0.62f, p.night ? p.a1 : m.c1);
            h.setLetterSpacing(0.12f);
            float y = list.top + h.getTextSize();
            c.drawText(e.str(R.string.up_next).toUpperCase(), list.left, y, h);
            y += ts * 0.9f;
            if (m.queue.isEmpty()) {
                TextPaint q = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), ts * 0.8f, p.fgDim);
                StaticLayout sl = Music.LyricsFace.layout(e.str(m.hasQueue ? R.string.queue_empty : R.string.queue_none), q,
                        (int) list.width(), 4);
                Music.LyricsFace.draw(c, sl, list.left, y);
                return;
            }
            float rh = Math.max(46 * e.dp, ts * 2.6f);
            float th = rh * 0.78f;
            TextPaint qt = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), ts * 0.82f, p.fg);
            TextPaint qs = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), ts * 0.66f, p.fgDim);
            for (int i = 0; i < m.queue.size(); i++) {
                if (y + rh > list.bottom + rh * 0.1f) {
                    int more = m.queue.size() - i;
                    if (more > 0) c.drawText("+" + more, list.left, Math.min(list.bottom, y + qs.getTextSize()), qs);
                    break;
                }
                MediaHub.QItem it = m.queue.get(i);
                RectF tr = new RectF(list.left, y + (rh - th) / 2, list.left + th, y + (rh + th) / 2);
                if (it.icon != null && !it.icon.isRecycled()) {
                    try {
                        BitmapShader sh = new BitmapShader(it.icon, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        float sc = Math.max(tr.width() / it.icon.getWidth(), tr.height() / it.icon.getHeight());
                        android.graphics.Matrix mx = new android.graphics.Matrix();
                        mx.setScale(sc, sc);
                        mx.postTranslate(tr.centerX() - it.icon.getWidth() * sc / 2, tr.centerY() - it.icon.getHeight() * sc / 2);
                        sh.setLocalMatrix(mx);
                        bmp.setShader(sh);
                        bmp.setAlpha(p.night ? 90 : 255);
                        c.drawRoundRect(tr, th * 0.16f, th * 0.16f, bmp);
                        bmp.setShader(null);
                    } catch (RuntimeException ignored) {}
                } else {
                    c.drawRoundRect(tr, th * 0.16f, th * 0.16f, Draw.fill(Palette.alpha(p.fg, 0.08f)));
                    Music.note(c, tr.centerX(), tr.centerY(), th * 0.5f, p.fgDim);
                }
                float x = tr.right + th * 0.35f, w = list.right - x;
                c.drawText(Draw.ellipsize(qt, it.title, w), x, y + rh / 2 - ts * 0.08f, qt);
                c.drawText(Draw.ellipsize(qs, it.sub, w), x, y + rh / 2 + ts * 0.78f, qs);
                rows.add(new RectF(list.left, y, list.right, y + rh));
                ids.add(it.id);
                y += rh;
            }
        }

        @Override boolean tap(float x, float y, RectF r, Env e) {
            if (super.tap(x, y, r, e)) return true;
            if (e.hub == null) return false;
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).contains(x, y)) {
                    e.hub.media.skipTo(ids.get(i));
                    return true;
                }
            }
            return false;
        }
    }

    private MusicMore() {}
}
