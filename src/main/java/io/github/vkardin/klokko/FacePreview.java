package io.github.vkardin.klokko;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/** Live thumbnail of one face, with an "enabled" check. */
final class FacePreview extends View {
    final Face face;
    final Env env;
    boolean enabled;
    boolean current;
    int accent;
    private final RectF r = new RectF();
    private final Path clip = new Path();
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::invalidate;

    FacePreview(Context c, Face face, Env env, int accent) {
        super(c);
        this.face = face;
        this.env = env;
        this.accent = accent;
    }

    @Override protected void onMeasure(int w, int hs) {
        int width = MeasureSpec.getSize(w);
        setMeasuredDimension(width, Math.round(width / 2.05f));
    }

    @Override protected void onDetachedFromWindow() {
        h.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), hh = getHeight();
        float rad = 18 * env.dp;
        clip.reset();
        r.set(0, 0, w, hh);
        clip.addRoundRect(r, rad, rad, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        c.drawColor(0xFF000000);
        env.tick();
        env.viewW = getWidth();
        env.viewH = getHeight();
        boolean prev = env.preview;
        env.preview = true;
        env.controls = false;
        r.set(w * 0.05f, hh * 0.08f, w * 0.95f, hh * 0.92f);
        try {
            face.draw(c, r, env);
        } catch (RuntimeException ignored) {
        }
        env.preview = prev;
        if (!enabled) c.drawColor(0x99000000);
        c.restore();
        // outline
        r.set(1.5f * env.dp, 1.5f * env.dp, w - 1.5f * env.dp, hh - 1.5f * env.dp);
        if (current) c.drawRoundRect(r, rad, rad, Draw.stroke(accent, 3 * env.dp));
        // check badge
        float bs = 22 * env.dp;
        float bx = w - bs * 0.75f - 6 * env.dp, by = bs * 0.75f + 6 * env.dp;
        c.drawCircle(bx, by, bs / 2, Draw.fill(enabled ? accent : 0x66000000));
        c.drawCircle(bx, by, bs / 2, Draw.stroke(enabled ? accent : 0xAAFFFFFF, 1.5f * env.dp));
        if (enabled) {
            Path p = Draw.p();
            p.moveTo(bx - bs * 0.22f, by);
            p.lineTo(bx - bs * 0.05f, by + bs * 0.17f);
            p.lineTo(bx + bs * 0.24f, by - bs * 0.15f);
            c.drawPath(p, Draw.stroke(0xFF14111F, 2.2f * env.dp));
        }
        long t = env.seconds ? 1000 : 30_000;
        h.removeCallbacks(tick);
        if (isAttachedToWindow() && isShown()) h.postDelayed(tick, t - System.currentTimeMillis() % t + 10);
    }
}
