package io.github.vkardin.klokko;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/** Now-playing faces: lyrics, vinyl, spectrum and glow. */
final class Music {

    static List<Face> all() {
        List<Face> l = new ArrayList<>();
        l.add(new LyricsFace());
        l.add(new MusicMore.Cover());
        l.add(new MusicMore.Queue());
        l.add(new Vinyl());
        l.add(new Bars());
        l.add(new Glow());
        return l;
    }

    static final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    static final Matrix mtx = new Matrix();

    /** Album art with rounded corners, or a placeholder note. */
    static void art(Canvas c, RectF r, MediaHub m, float radius, Env e) {
        Bitmap b = m.art;
        if (b != null && !b.isRecycled()) {
            try {
                BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                float scale = Math.max(r.width() / b.getWidth(), r.height() / b.getHeight());
                mtx.setScale(scale, scale);
                mtx.postTranslate(r.centerX() - b.getWidth() * scale / 2, r.centerY() - b.getHeight() * scale / 2);
                s.setLocalMatrix(mtx);
                bmp.setShader(s);
                bmp.setAlpha(e.p.night ? 90 : 255);
                c.drawRoundRect(r, radius, radius, bmp);
                bmp.setShader(null);
                bmp.setAlpha(255);
                return;
            } catch (RuntimeException ignored) {
            }
        }
        c.drawRoundRect(r, radius, radius, Draw.fill(Palette.alpha(e.p.night ? e.p.fg : m.c1, 0.25f)));
        note(c, r.centerX(), r.centerY(), Math.min(r.width(), r.height()) * 0.4f, e.p.fg);
    }

    static void note(Canvas c, float cx, float cy, float s, int color) {
        c.drawCircle(cx - s * 0.18f, cy + s * 0.28f, s * 0.16f, Draw.fill(color));
        c.drawLine(cx - s * 0.04f, cy + s * 0.28f, cx - s * 0.04f, cy - s * 0.38f, Draw.stroke(color, s * 0.08f));
        c.drawLine(cx - s * 0.04f, cy - s * 0.38f, cx + s * 0.26f, cy - s * 0.22f, Draw.stroke(color, s * 0.08f));
    }

    /** Soft full-screen backdrop from the album art. */
    static void backdrop(Canvas c, RectF r0, MediaHub m, float alpha, Env e) {
        if (e.p.night || m.artBlur == null) return;
        // the whole screen, not just the padded content area
        RectF r = new RectF(0, 0, r0.right + r0.left, r0.bottom + r0.top);
        try {
            Bitmap b = m.artBlur;
            float scale = Math.max(r.width() / b.getWidth(), r.height() / b.getHeight()) * 1.15f;
            mtx.setScale(scale, scale);
            mtx.postTranslate(r.centerX() - b.getWidth() * scale / 2, r.centerY() - b.getHeight() * scale / 2);
            bmp.setAlpha(Math.round(255 * alpha));
            c.save();
            c.clipRect(r);
            c.drawBitmap(b, mtx, bmp);
            c.restore();
            bmp.setAlpha(255);
            Paint f = Draw.fill(0xFF000000);
            f.setShader(new LinearGradient(r.left, r.top, r.left, r.bottom, 0x66000000, 0xCC000000, Shader.TileMode.CLAMP));
            c.drawRect(r, f);
            f.setShader(null);
        } catch (RuntimeException ignored) {
        }
    }

    /** Placeholder when nothing is playing or the permission is missing. Returns true if drawn. */
    static boolean empty(Canvas c, RectF r, Env e) {
        MediaHub m = e.hub != null ? e.hub.media : null;
        boolean allowed = m != null && m.allowed();
        if (allowed && m.has()) return false;
        Palette p = e.p;
        float s = Math.min(r.width(), r.height());
        note(c, r.centerX(), r.centerY() - s * 0.16f, s * 0.24f, p.fgDim);
        TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), s * 0.055f, p.fg);
        t.setTextAlign(Paint.Align.CENTER);
        c.drawText(e.str(allowed ? R.string.nothing_playing : R.string.music_needs_access), r.centerX(), r.centerY() + s * 0.12f, t);
        t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), s * 0.042f, p.fgDim);
        t.setTextAlign(Paint.Align.CENTER);
        String sub = allowed ? e.hh() + ":" + e.mm() : e.str(R.string.music_needs_access_sub);
        c.drawText(Draw.ellipsize(t, sub, r.width() * 0.8f), r.centerX(), r.centerY() + s * 0.21f, t);
        t.setTextAlign(Paint.Align.LEFT);
        return true;
    }

    // ------------------------------------------------------------------ shared controls

    abstract static class MusicFace extends Face {
        final RectF bPrev = new RectF(), bPlay = new RectF(), bNext = new RectF();

        MusicFace(String id, int name) { super(id, name); }

        boolean smoothAtNight() { return false; }

        @Override long tick(Env e) {
            if (e.hub != null && e.hub.media.playing) return e.p.night && !smoothAtNight() && !e.smooth ? TICK_FAST : TICK_FRAME;
            return e.seconds ? TICK_SECOND : TICK_MINUTE;
        }

        final java.util.List<RectF> actionRects = new java.util.ArrayList<>();
        final java.util.List<Runnable> actionRuns = new java.util.ArrayList<>();
        final RectF seekRect = new RectF();

        @Override void visible(Env e, boolean on) {
            if (e.hub == null || e.preview) return;
            if (on && (usesSpectrum() || Prefs.bool(e.ctx, Prefs.MUSIC_GLOW, true))) e.hub.media.spectrum.start();
            else e.hub.media.spectrum.stop();
        }

        boolean usesSpectrum() { return false; }

        /** Soft light behind the music that breathes with the beat. */
        void reactiveGlow(Canvas c, RectF r, MediaHub m, Env e) {
            if (!Prefs.bool(e.ctx, Prefs.MUSIC_GLOW, true) || !m.playing) return;
            Spectrum sp = m.spectrum;
            sp.step(true);
            float w = r.width() + r.left * 2, h = r.height() + r.top * 2;
            int[] cols = e.p.night ? new int[]{e.p.a1, e.p.a2, e.p.a3} : new int[]{m.c1, m.c2, m.c3};
            float[][] pos = {{0f, 1f}, {1f, 1f}, {0.5f, -0.1f}};
            float k = e.p.night ? 0.35f : 1f;
            Paint f = Draw.fill(0xFFFFFFFF);
            c.save();
            c.translate(-r.left, -r.top);
            for (int i = 0; i < 3; i++) {
                float lvl = i == 2 ? sp.energy : sp.bass;
                float rad = Math.max(w, h) * (0.32f + 0.3f * lvl);
                int a = Math.round(255 * k * Math.min(0.75f, 0.12f + 0.6f * lvl));
                f.setShader(new android.graphics.RadialGradient(w * pos[i][0], h * pos[i][1], rad,
                        (cols[i] & 0x00FFFFFF) | (a << 24), cols[i] & 0x00FFFFFF, Shader.TileMode.CLAMP));
                c.drawCircle(w * pos[i][0], h * pos[i][1], rad, f);
            }
            f.setShader(null);
            c.restore();
        }

        /** Main row (prev, play, next) and a second row: -15 s, the player's own buttons, +15 s. */
        void controls(Canvas c, float cx, float cy, float size, Env e) {
            actionRects.clear();
            actionRuns.clear();
            if (e.hub == null || e.preview) {
                bPrev.setEmpty(); bPlay.setEmpty(); bNext.setEmpty();
                return;
            }
            final MediaHub m = e.hub.media;
            int n2 = m.actions.size() + 2;
            float need = Math.max(size * 4.8f, size * 0.64f * (1.4f * (n2 - 1) + 1));
            float cw = e.viewW > 0 ? e.viewW : cx * 2;
            float avail = Math.max(size, 2 * Math.min(cx, cw - cx) - 12 * e.dp);
            if (need > avail) size *= avail / need;
            float gap = size * 1.7f;
            bPrev.set(cx - gap - size / 2, cy - size / 2, cx - gap + size / 2, cy + size / 2);
            bPlay.set(cx - size * 0.7f, cy - size * 0.7f, cx + size * 0.7f, cy + size * 0.7f);
            bNext.set(cx + gap - size / 2, cy - size / 2, cx + gap + size / 2, cy + size / 2);
            int fg = e.controls ? e.p.fg : Palette.alpha(e.p.fg, 0.85f);
            c.drawCircle(cx, cy, size * 0.7f, Draw.fill(fg));
            if (m.playing) Draw.pause(c, cx, cy, size * 0.56f, e.p.bg);
            else Draw.play(c, cx + size * 0.06f, cy, size * 0.56f, e.p.bg);
            c.drawCircle(bPrev.centerX(), cy, size * 0.5f, Draw.fill(Palette.alpha(e.p.fg, 0.1f)));
            c.drawCircle(bNext.centerX(), cy, size * 0.5f, Draw.fill(Palette.alpha(e.p.fg, 0.1f)));
            Draw.skip(c, bPrev.centerX(), cy, size * 0.48f, false, fg);
            Draw.skip(c, bNext.centerX(), cy, size * 0.48f, true, fg);
            float s2 = size * 0.64f;
            float y2 = cy + size * 0.7f + s2 * 0.95f;
            List<Object> items = new ArrayList<>();
            items.add(-15000L);
            items.addAll(m.actions);
            items.add(15000L);
            float step = s2 * 1.4f;
            float x = cx - step * (items.size() - 1) / 2f;
            int dim = Palette.alpha(e.p.fg, 0.85f);
            for (final Object it : items) {
                c.drawCircle(x, y2, s2 / 2, Draw.fill(Palette.alpha(e.p.fg, 0.08f)));
                if (it instanceof Long) {
                    final long ms = (Long) it;
                    seekIcon(c, x, y2, s2, ms > 0, dim, e);
                    actionRuns.add(() -> m.seekBy(ms));
                } else {
                    final MediaHub.Action a = (MediaHub.Action) it;
                    if (a.icon != null) {
                        int is = Math.round(s2 * 0.56f);
                        a.icon.setBounds((int) (x - is / 2f), (int) (y2 - is / 2f), (int) (x + is / 2f), (int) (y2 + is / 2f));
                        a.icon.setTint(dim);
                        a.icon.draw(c);
                    } else {
                        CharSequence nm = a.action.getName();
                        TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), s2 * 0.3f, dim);
                        Draw.centered(c, nm == null || nm.length() == 0 ? "•" : nm.subSequence(0, 1).toString(), x, y2, t);
                    }
                    actionRuns.add(() -> m.custom(a));
                }
                actionRects.add(new RectF(x - s2 / 2, y2 - s2 / 2, x + s2 / 2, y2 + s2 / 2));
                x += step;
            }
        }

        /** Height the two control rows need below their center line. */
        static float controlsBelow(float size) { return size * 0.7f + size * 0.64f * 1.5f; }

        static void seekIcon(Canvas c, float cx, float cy, float s, boolean fwd, int color, Env e) {
            float r = s * 0.3f;
            RectF o = new RectF(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(o, fwd ? -50 : -130, fwd ? 280 : -280, false, Draw.stroke(color, s * 0.06f));
            float ax = Draw.px(cx, r, fwd ? 40 : -40), ay = Draw.py(cy, r, fwd ? 40 : -40);
            Path p = Draw.p();
            float d = s * 0.1f;
            p.moveTo(ax + (fwd ? d : -d), ay);
            p.lineTo(ax - (fwd ? d * 0.6f : -d * 0.6f), ay - d);
            p.lineTo(ax - (fwd ? d * 0.6f : -d * 0.6f), ay + d);
            p.close();
            c.drawPath(p, Draw.fill(color));
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), s * 0.22f, color);
            Draw.centered(c, "15", cx, cy, t);
        }

        /** Progress bar that can be tapped to seek. */
        void seekBar(Canvas c, float x, float y, float w, float h, MediaHub m, int color, Env e) {
            progress(c, x, y, w, h, m, color, e);
            float frac = m.duration > 0 ? Math.min(1, m.position() / (float) m.duration) : 0;
            c.drawCircle(x + Math.max(h / 2, w * frac), y + h / 2, h * 1.4f, Draw.fill(color));
            seekRect.set(x, y - 18 * e.dp, x + w, y + h + 18 * e.dp);
        }

        @Override boolean tap(float x, float y, RectF r, Env e) {
            if (e.hub == null) return false;
            MediaHub m = e.hub.media;
            float pad = bPlay.width() * 0.25f;
            if (grow(bPlay, pad).contains(x, y)) { m.playPause(); return true; }
            if (grow(bPrev, pad).contains(x, y)) { m.prev(); return true; }
            if (grow(bNext, pad).contains(x, y)) { m.next(); return true; }
            for (int i = 0; i < actionRects.size(); i++) {
                RectF a = actionRects.get(i);
                if (grow(a, a.width() * 0.2f).contains(x, y)) { actionRuns.get(i).run(); return true; }
            }
            if (!seekRect.isEmpty() && seekRect.contains(x, y) && m.canSeek()) {
                m.seekTo((long) ((x - seekRect.left) / seekRect.width() * m.duration));
                return true;
            }
            return false;
        }

        static RectF grow(RectF r, float d) {
            RectF o = new RectF(r);
            if (!o.isEmpty()) o.inset(-d, -d);
            return o;
        }

        static void progress(Canvas c, float x, float y, float w, float h, MediaHub m, int color, Env e) {
            float frac = m.duration > 0 ? Math.min(1, m.position() / (float) m.duration) : 0;
            Draw.tmp.set(x, y, x + w, y + h);
            c.drawRoundRect(Draw.tmp, h / 2, h / 2, Draw.fill(Palette.alpha(e.p.fg, 0.16f)));
            Draw.tmp.set(x, y, x + Math.max(h, w * frac), y + h);
            c.drawRoundRect(Draw.tmp, h / 2, h / 2, Draw.fill(color));
        }

        static String time(long ms) {
            long s = Math.max(0, ms / 1000);
            return (s / 60) + ":" + Env.two((int) (s % 60));
        }
    }

    // ------------------------------------------------------------------ lyrics

    static final class LyricsFace extends MusicFace {
        int shown = -2;
        long changedAt;
        LyricsFace() { super("lyrics", R.string.m_lyrics); }

        @Override long tick(Env e) {
            if (e.uptime - changedAt < 450 || (e.smooth && e.hub != null && e.hub.media.playing)) return TICK_FRAME;
            if (e.hub != null && e.hub.media.playing) return TICK_FAST;
            return TICK_MINUTE;
        }

        @Override void draw(Canvas c, RectF r, Env e) {
            if (empty(c, r, e)) return;
            MediaHub m = e.hub.media;
            Palette p = e.p;
            backdrop(c, r, m, 0.55f, e);
            reactiveGlow(c, r, m, e);
            boolean wide = r.width() > r.height() * 1.2f;
            RectF info = new RectF(), lyr = new RectF();
            float s = Math.min(r.width(), r.height());
            float cs = Math.max(s * 0.11f, 58 * e.dp);
            if (wide) {
                float colW = Math.max(r.width() * 0.3f, cs * 4.6f);
                float art = Math.min(r.height() * 0.4f, colW);
                info.set(r.left, r.top, r.left + colW, r.bottom);
                lyr.set(info.right + r.width() * 0.05f, r.top + r.height() * 0.08f, r.right - r.width() * 0.03f, r.bottom - r.height() * 0.08f);
                info.right = info.left + colW;
                info.bottom = info.top + art;
            } else {
                // portrait: cover on top, then title, progress, buttons, and the lyrics below
                float art = Math.min(r.width() * 0.5f, r.height() * 0.24f);
                info.set(r.left + r.width() * 0.08f, r.top + r.height() * 0.02f, r.right - r.width() * 0.08f, r.top + r.height() * 0.02f + art);
            }
            float artS = info.height();
            RectF ar = new RectF(info.centerX() - artS / 2, info.top, info.centerX() + artS / 2, info.top + artS);
            float colW = info.width();
            float colX = info.left;
            art(c, ar, m, artS * 0.08f, e);
            float ts = Math.max(13 * e.dp, s * 0.045f);
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), ts, p.fg);
            float ty = ar.bottom + ts * 1.5f;
            if (!wide) t.setTextAlign(Paint.Align.CENTER);
            float tx0 = wide ? colX : colX + colW / 2;
            c.drawText(Draw.ellipsize(t, m.title, colW), tx0, ty, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), ts * 0.88f, p.fgDim);
            if (!wide) t.setTextAlign(Paint.Align.CENTER);
            c.drawText(Draw.ellipsize(t, m.artist == null ? "" : m.artist, colW), tx0, ty + ts * 1.3f, t);
            seekBar(c, colX, ty + ts * 2.1f, colW, Math.max(4 * e.dp, ts * 0.22f), m, p.night ? p.a1 : m.c1, e);
            float ccy = ty + ts * 2.6f + cs * 0.75f;
            controls(c, colX + colW / 2, ccy, cs, e);
            if (!wide) lyr.set(r.left + r.width() * 0.06f, ccy + MusicFace.controlsBelow(cs) + s * 0.06f,
                    r.right - r.width() * 0.06f, r.bottom - r.height() * 0.02f);

            // lyrics
            Lyrics L = m.lyrics;
            float big = Math.min(s * 0.085f, lyr.width() * 0.075f);
            if (L.state == Lyrics.LOADING || L.state == Lyrics.NONE || L.state == Lyrics.MISSING || L.lines.isEmpty()) {
                TextPaint q = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), big * 0.6f, p.fgDim);
                int res = L.state == Lyrics.LOADING ? R.string.lyrics_loading
                        : Prefs.bool(e.ctx, Prefs.LYRICS, true) ? R.string.lyrics_missing : R.string.lyrics_off;
                c.drawText(e.str(res), lyr.left, lyr.centerY(), q);
                return;
            }
            long pos = m.position() + 250;
            int idx = L.state == Lyrics.SYNCED ? L.index(pos)
                    : (m.duration > 0 ? (int) (L.lines.size() * Math.min(0.999, pos / (double) m.duration)) : 0);
            if (idx != shown) {
                if (shown != -2 && !e.preview) changedAt = e.uptime;
                shown = idx;
            }
            float anim = Math.min(1, (e.uptime - changedAt) / 420f);
            anim = 1 - (1 - anim) * (1 - anim) * (1 - anim);
            TextPaint cur = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            cur.setTypeface(Fonts.get(e.ctx, Fonts.TEXT_BOLD));
            cur.setTextSize(big);
            cur.setColor(p.fg);
            TextPaint dim = new TextPaint(cur);
            dim.setTypeface(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM));
            dim.setTextSize(big * 0.62f);
            dim.setColor(p.fgDim);
            int w = (int) lyr.width();
            String now = idx >= 0 && idx < L.lines.size() ? L.lines.get(idx) : "♪";
            if (now.isEmpty()) now = "♪";
            StaticLayout curL = layout(now, cur, w, 3);
            float y = lyr.centerY() - curL.getHeight() / 2f;
            float slide = (1 - anim) * big * 1.2f;
            // previous line above
            if (idx - 1 >= 0) {
                StaticLayout prev = layout(L.lines.get(idx - 1), dim, w, 2);
                dim.setAlpha(Math.round(120 * anim));
                draw(c, prev, lyr.left, y - prev.getHeight() - big * 0.5f + slide);
                dim.setColor(p.fgDim);
            }
            cur.setAlpha(Math.round(155 + 100 * anim));
            if (!p.night) cur.setShader(new LinearGradient(lyr.left, 0, lyr.left + w, 0, p.fg, Palette.mix(p.fg, m.c1, 0.55f), Shader.TileMode.CLAMP));
            draw(c, curL, lyr.left, y + slide);
            cur.setShader(null);
            float ny = y + curL.getHeight() + big * 0.6f + slide;
            for (int k = 1; k <= 2 && idx + k < L.lines.size(); k++) {
                String line = L.lines.get(idx + k);
                if (line.isEmpty()) line = "♪";
                StaticLayout nl = layout(line, dim, w, 2);
                if (ny + nl.getHeight() > lyr.bottom + big) break;
                dim.setAlpha(k == 1 ? 150 : 80);
                draw(c, nl, lyr.left, ny);
                ny += nl.getHeight() + big * 0.35f;
            }
        }

        static StaticLayout layout(String s, TextPaint p, int w, int max) {
            return StaticLayout.Builder.obtain(s, 0, s.length(), p, Math.max(1, w))
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setMaxLines(max)
                    .setEllipsize(android.text.TextUtils.TruncateAt.END)
                    .setLineSpacing(0, 1.05f)
                    .build();
        }

        static void draw(Canvas c, StaticLayout l, float x, float y) {
            c.save();
            c.translate(x, y);
            l.draw(c);
            c.restore();
        }
    }

    // ------------------------------------------------------------------ vinyl

    static final class Vinyl extends MusicFace {
        Vinyl() { super("vinyl", R.string.m_vinyl); }

        @Override boolean smoothAtNight() { return true; }

        @Override void draw(Canvas c, RectF r, Env e) {
            if (empty(c, r, e)) return;
            MediaHub m = e.hub.media;
            Palette p = e.p;
            backdrop(c, r, m, 0.35f, e);
            reactiveGlow(c, r, m, e);
            boolean wide = r.width() > r.height() * 1.2f;
            float RAD = wide ? Math.min(r.height() * 0.42f, r.width() * 0.25f) : r.width() * 0.36f;
            float cx = wide ? r.left + r.width() * 0.3f : r.centerX();
            float cy = wide ? r.centerY() : r.top + r.height() * 0.32f;
            // disc
            c.drawCircle(cx, cy, RAD, Draw.fill(p.night ? 0xFF0A0A0A : 0xFF111114));
            for (int i = 0; i < 14; i++) {
                float rr = RAD * (0.42f + i * 0.04f);
                c.drawCircle(cx, cy, rr, Draw.stroke(Palette.alpha(p.fg, 0.04f + (i % 3 == 0 ? 0.03f : 0)), RAD * 0.004f));
            }
            // light reflection
            if (!p.night) {
                Paint f = Draw.fill(0xFFFFFFFF);
                f.setShader(new android.graphics.SweepGradient(cx, cy,
                        new int[]{0x00FFFFFF, 0x14FFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x14FFFFFF, 0x00FFFFFF},
                        new float[]{0.05f, 0.12f, 0.2f, 0.55f, 0.62f, 0.7f}));
                c.drawCircle(cx, cy, RAD, f);
                f.setShader(null);
            }
            float angle = (m.position() / 1000f) * 198f % 360f;
            float lr = RAD * 0.36f;
            c.save();
            c.rotate(angle, cx, cy);
            RectF lab = new RectF(cx - lr, cy - lr, cx + lr, cy + lr);
            art(c, lab, m, lr, e);
            c.restore();
            c.drawCircle(cx, cy, RAD * 0.03f, Draw.fill(p.bg));
            // tonearm
            float px = cx + RAD * 1.02f, py = cy - RAD * 0.92f;
            float arm = m.playing ? 17f : 4f;
            c.save();
            c.rotate(arm, px, py);
            c.drawCircle(px, py, RAD * 0.08f, Draw.fill(Palette.alpha(p.fg, 0.5f)));
            Paint st = Draw.stroke(Palette.alpha(p.fg, 0.75f), RAD * 0.025f);
            c.drawLine(px, py, px, py + RAD * 1.05f, st);
            c.drawLine(px, py + RAD * 1.05f, px - RAD * 0.14f, py + RAD * 1.3f, st);
            Draw.tmp.set(px - RAD * 0.21f, py + RAD * 1.26f, px - RAD * 0.07f, py + RAD * 1.42f);
            c.save();
            c.rotate(30, Draw.tmp.centerX(), Draw.tmp.centerY());
            c.drawRoundRect(Draw.tmp, RAD * 0.02f, RAD * 0.02f, Draw.fill(p.fg));
            c.restore();
            c.restore();
            // text
            float tx, ty, tw;
            float ts = Math.min(r.height(), r.width()) * 0.07f;
            if (wide) {
                tx = cx + RAD * 1.45f;
                tw = r.right - tx - r.width() * 0.05f;
                ty = r.top + r.height() * 0.16f;
            } else {
                tx = r.left + r.width() * 0.1f;
                tw = r.width() * 0.8f;
                ty = cy + RAD + r.height() * 0.12f;
            }
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), ts, p.fg);
            Draw.fitWidth(t, m.title, tw, ts);
            c.drawText(Draw.ellipsize(t, m.title, tw), tx, ty, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), ts * 0.62f, p.fgDim);
            c.drawText(Draw.ellipsize(t, m.artist == null ? "" : m.artist, tw), tx, ty + ts * 1.05f, t);
            float bh = Math.max(3 * e.dp, ts * 0.08f);
            seekBar(c, tx, ty + ts * 1.6f, tw, Math.max(4 * e.dp, bh), m, p.night ? p.a1 : m.c1, e);
            t = Draw.text(Fonts.get(e.ctx, Fonts.MONO), ts * 0.38f, p.fgDim);
            c.drawText(time(m.position()), tx, ty + ts * 2.25f, t);
            t.setTextAlign(Paint.Align.RIGHT);
            c.drawText(time(m.duration), tx + tw, ty + ts * 2.25f, t);
            t.setTextAlign(Paint.Align.LEFT);
            float cs = Math.max(ts * 0.9f, 58 * e.dp);
            float ccy = ty + ts * 2.6f + cs * 0.8f;
            controls(c, tx + tw / 2, ccy, cs, e);
            float qy = ccy + MusicFace.controlsBelow(cs) + ts * 0.6f;
            if (!m.upNext.isEmpty() && qy + ts * 0.5f < r.bottom) {
                TextPaint q = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), ts * 0.34f, p.a1);
                q.setLetterSpacing(0.1f);
                c.drawText(e.str(R.string.up_next).toUpperCase(), tx, qy, q);
                q = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), ts * 0.4f, p.fgDim);
                for (int i = 0; i < m.upNext.size(); i++) {
                    float yy = qy + ts * 0.6f * (i + 1);
                    if (yy > r.bottom) break;
                    c.drawText(Draw.ellipsize(q, m.upNext.get(i), tw), tx, yy, q);
                }
            }
        }
    }

    // ------------------------------------------------------------------ spectrum bars

    static final class Bars extends MusicFace {
        Bars() { super("spectrum", R.string.m_spectrum); }

        @Override boolean usesSpectrum() { return true; }

        @Override void draw(Canvas c, RectF r, Env e) {
            if (empty(c, r, e)) return;
            MediaHub m = e.hub.media;
            Palette p = e.p;
            Spectrum sp = m.spectrum;
            sp.step(m.playing);
            boolean wide = r.width() > r.height();
            float top = r.top + r.height() * 0.1f, bottom = r.top + r.height() * (wide ? 0.66f : 0.6f);
            float mid = (top + bottom) / 2, half = (bottom - top) / 2;
            int n = Spectrum.BANDS;
            float total = r.width() * 0.88f;
            float bw = total / (n * 2 - 1) * 2;
            float x0 = r.centerX() - total / 2;
            int c1 = p.night ? p.a1 : m.c1, c2 = p.night ? p.a2 : m.c2;
            Paint f = Draw.fill(c1);
            f.setShader(new LinearGradient(x0, 0, x0 + total, 0, new int[]{c2, c1, c2}, null, Shader.TileMode.CLAMP));
            for (int i = 0; i < n * 2 - 1; i++) {
                int band = Math.abs(i - (n - 1));
                band = n - 1 - band;
                float v = sp.bands[Math.max(0, Math.min(n - 1, band))];
                v = Math.max(0.03f, v);
                float hh = half * v;
                float x = x0 + i * (total / (n * 2 - 1));
                Draw.tmp.set(x, mid - hh, x + bw * 0.34f, mid + hh);
                c.drawRoundRect(Draw.tmp, bw * 0.17f, bw * 0.17f, f);
            }
            f.setShader(null);
            float ts = Math.min(r.height(), r.width()) * 0.07f;
            float art = ts * 2.6f;
            float bx = r.left + r.width() * 0.06f, by = r.bottom - r.height() * 0.08f - art;
            art(c, new RectF(bx, by, bx + art, by + art), m, art * 0.12f, e);
            float tx = bx + art + ts * 0.7f;
            float tw = r.right - r.width() * 0.06f - tx;
            float cs = Math.max(ts * 0.9f, 58 * e.dp);
            tw -= cs * 4.8f;
            TextPaint t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_BOLD), ts * 0.9f, p.fg);
            c.drawText(Draw.ellipsize(t, m.title, tw), tx, by + art * 0.42f, t);
            t = Draw.text(Fonts.get(e.ctx, Fonts.TEXT), ts * 0.62f, p.fgDim);
            c.drawText(Draw.ellipsize(t, m.artist == null ? "" : m.artist, tw), tx, by + art * 0.78f, t);
            controls(c, r.right - r.width() * 0.03f - cs * 2.35f, r.bottom - MusicFace.controlsBelow(cs) - 16 * e.dp, cs, e);
        }
    }

    // ------------------------------------------------------------------ glow

    static final class Glow extends MusicFace {
        Glow() { super("glow", R.string.m_glow); }

        @Override boolean usesSpectrum() { return true; }

        @Override void draw(Canvas c, RectF r, Env e) {
            if (empty(c, r, e)) return;
            MediaHub m = e.hub.media;
            Palette p = e.p;
            Spectrum sp = m.spectrum;
            sp.step(m.playing);
            double t = e.uptime / 1000.0;
            float s = Math.max(r.width(), r.height());
            int[] cols = p.night ? new int[]{p.a1, p.a2, p.a3} : new int[]{m.c1, m.c2, m.c3};
            float pulse = 1 + sp.bass * 0.35f;
            Paint f = Draw.fill(0xFFFFFFFF);
            c.save();
            c.clipRect(0, 0, r.right + r.left, r.bottom + r.top);
            for (int i = 0; i < 3; i++) {
                double ph = i * 2.1;
                float x = r.centerX() + (float) (Math.sin(t * 0.21 + ph) * r.width() * 0.28);
                float y = r.centerY() + (float) (Math.cos(t * 0.17 + ph * 1.3) * r.height() * 0.26);
                float rad = s * (0.36f + 0.06f * i) * pulse;
                int a = p.night ? 0x30 : 0x90;
                f.setShader(new RadialGradient(x, y, rad, (cols[i] & 0x00FFFFFF) | (a << 24), cols[i] & 0x00FFFFFF, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, rad, f);
            }
            f.setShader(null);
            c.restore();
            // title
            float ts = Math.min(r.height(), r.width()) * 0.1f;
            TextPaint tp = Draw.text(Fonts.get(e.ctx, Fonts.WIDE_BOLD), ts, p.fg);
            Draw.fitWidth(tp, m.title, r.width() * 0.84f, ts);
            tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(Draw.ellipsize(tp, m.title, r.width() * 0.84f), r.centerX(), r.centerY() + ts * 0.2f, tp);
            tp = Draw.text(Fonts.get(e.ctx, Fonts.TEXT_MEDIUM), ts * 0.42f, Palette.alpha(p.fg, 0.8f));
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setLetterSpacing(0.12f);
            String a = m.artist == null ? "" : m.artist.toUpperCase();
            c.drawText(Draw.ellipsize(tp, a, r.width() * 0.8f), r.centerX(), r.centerY() + ts * 1.15f, tp);
            tp.setLetterSpacing(0);
            tp = Draw.text(Fonts.get(e.ctx, Fonts.SEMIBOLD), ts * 0.42f, Palette.alpha(p.fg, 0.7f));
            tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(e.hh() + ":" + e.mm(), r.centerX(), r.top + r.height() * 0.14f, tp);
            tp.setTextAlign(Paint.Align.LEFT);
            float cs = Math.max(ts * 0.75f, 58 * e.dp);
            controls(c, r.centerX(), r.bottom - MusicFace.controlsBelow(cs) - 16 * e.dp, cs, e);
        }
    }

    private Music() {}
}
