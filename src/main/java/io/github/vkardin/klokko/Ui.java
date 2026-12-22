package io.github.vkardin.klokko;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Hand-made widgets for the settings screen. It wears the colour of the clock: a deep shade of it is the ground. */
final class Ui {
    static int BG, SURFACE, SURFACE_HI, TEXT, TEXT_DIM, OUTLINE;
    static { dress(0xFFB9A6FF); }

    /** Everything on the screen is made of two colours: the ground and the accent. */
    static void dress(int accent) {
        BG = Palette.mix(0xFF000000, accent, 0.13f);
        SURFACE = Palette.mix(0xFF000000, accent, 0.19f);
        SURFACE_HI = Palette.mix(0xFF000000, accent, 0.27f);
        OUTLINE = Palette.mix(0xFF000000, accent, 0.32f);
        TEXT = Palette.mix(0xFFFFFFFF, accent, 0.10f);
        TEXT_DIM = Palette.mix(BG, TEXT, 0.68f);
    }

    final Context c;
    final float dp;
    int accent;
    int onAccent;

    Ui(Context c, int accent) {
        this.c = c;
        this.dp = c.getResources().getDisplayMetrics().density;
        this.accent = accent;
        this.onAccent = Palette.mix(0xFF000000, accent, 0.13f);
        dress(accent);
    }

    int px(float v) { return Math.round(v * dp); }

    Typeface tf(String name) { return Fonts.get(c, name); }

    static GradientDrawable round(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    RippleDrawable ripple(int color, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), round(color, radius), round(0xFFFFFFFF, radius));
    }

    TextView text(CharSequence s, float sp, String font, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(tf(font));
        t.setTextColor(color);
        t.setIncludeFontPadding(true);
        return t;
    }

    LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    LinearLayout.LayoutParams lpMargins(int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(px(l), px(t), px(r), px(b));
        return p;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** Section heading: large, in the text colour. */
    TextView header(CharSequence s) {
        TextView t = text(s, 23, Fonts.TITLE, TEXT);
        t.setLetterSpacing(-0.03f);
        t.setPadding(px(4), px(32), px(4), px(8));
        return t;
    }

    /** Rows that belong together. No box: the heading and the lines are enough. */
    LinearLayout card() {
        return column();
    }

    View divider() {
        View v = new View(c);
        v.setBackgroundColor(OUTLINE);
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(0.7f)));
        p.setMargins(px(4), 0, px(4), 0);
        v.setLayoutParams(p);
        return v;
    }

    /** Title + subtitle row with an optional widget at the end. */
    LinearLayout item(CharSequence title, CharSequence sub, View end, View.OnClickListener click) {
        LinearLayout r = row();
        r.setPadding(px(4), px(14), px(4), px(14));
        r.setMinimumHeight(px(64));
        LinearLayout texts = column();
        TextView t = text(title, 17, Fonts.TEXT_MEDIUM, TEXT);
        texts.addView(t);
        if (sub != null && sub.length() > 0) {
            TextView s = text(sub, 14, Fonts.TEXT, TEXT_DIM);
            s.setPadding(0, px(2), 0, 0);
            texts.addView(s);
        }
        r.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (end != null) {
            LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.setMarginStart(px(12));
            r.addView(end, p);
        }
        if (click != null) {
            r.setBackground(ripple(0x00000000, px(8)));
            r.setOnClickListener(click);
        }
        return r;
    }

    /** Button. */
    TextView button(CharSequence s, boolean filled, View.OnClickListener click) {
        TextView b = text(s, 16, Fonts.TEXT_BOLD, filled ? onAccent : TEXT);
        b.setGravity(Gravity.CENTER);
        b.setPadding(px(16), px(16), px(16), px(16));
        b.setBackground(ripple(filled ? accent : SURFACE_HI, px(10)));
        b.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            click.onClick(v);
        });
        return b;
    }

    /** Small button used for "Allow" actions. */
    TextView smallButton(CharSequence s, View.OnClickListener click) {
        TextView b = text(s, 14, Fonts.TEXT_BOLD, onAccent);
        b.setGravity(Gravity.CENTER);
        b.setPadding(px(14), px(10), px(14), px(10));
        b.setBackground(ripple(accent, px(8)));
        b.setOnClickListener(click);
        return b;
    }

    /** Selectable chip. */
    TextView chip(CharSequence s, boolean on, View.OnClickListener click) {
        TextView b = text(s, 15, Fonts.TEXT_MEDIUM, on ? onAccent : TEXT);
        b.setGravity(Gravity.CENTER);
        b.setPadding(px(15), px(11), px(15), px(11));
        b.setBackground(ripple(on ? accent : SURFACE_HI, px(8)));
        b.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            click.onClick(v);
        });
        return b;
    }

    /** Wrapping row of chips. */
    static final class Flow extends ViewGroup {
        final int gap;
        Flow(Context c, int gap) { super(c); this.gap = gap; }

        @Override protected void onMeasure(int ws, int hs) {
            int max = MeasureSpec.getSize(ws) - getPaddingLeft() - getPaddingRight();
            int x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                v.measure(MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED);
                if (x > 0 && x + v.getMeasuredWidth() > max) { x = 0; y += lineH + gap; lineH = 0; }
                x += v.getMeasuredWidth() + gap;
                lineH = Math.max(lineH, v.getMeasuredHeight());
            }
            setMeasuredDimension(MeasureSpec.getSize(ws), y + lineH + getPaddingTop() + getPaddingBottom());
        }

        @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
            int max = r - l - getPaddingLeft() - getPaddingRight();
            int x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (x > 0 && x + v.getMeasuredWidth() > max) { x = 0; y += lineH + gap; lineH = 0; }
                int left = getPaddingLeft() + x, top = getPaddingTop() + y;
                v.layout(left, top, left + v.getMeasuredWidth(), top + v.getMeasuredHeight());
                x += v.getMeasuredWidth() + gap;
                lineH = Math.max(lineH, v.getMeasuredHeight());
            }
        }
    }

    Flow flow() {
        Flow f = new Flow(c, px(8));
        f.setPadding(px(4), px(4), px(4), px(16));
        return f;
    }

    /** Material-style switch drawn by hand. */
    static final class Toggle extends View {
        boolean on;
        float pos;
        int accent;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        Listener listener;

        interface Listener { void changed(boolean on); }

        Toggle(Context c, boolean on, int accent) {
            super(c);
            this.on = on;
            this.pos = on ? 1 : 0;
            this.accent = accent;
            setOnClickListener(v -> set(!this.on, true));
        }

        void set(boolean v, boolean user) {
            if (v == on) return;
            on = v;
            ValueAnimator a = ValueAnimator.ofFloat(pos, on ? 1 : 0);
            a.setDuration(180);
            a.addUpdateListener(x -> { pos = (float) x.getAnimatedValue(); invalidate(); });
            a.start();
            if (user) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (listener != null) listener.changed(on);
            }
        }

        @Override protected void onMeasure(int w, int h) {
            float d = getResources().getDisplayMetrics().density;
            setMeasuredDimension(Math.round(52 * d), Math.round(32 * d));
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            r.set(1, 1, w - 1, h - 1);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Palette.mix(SURFACE_HI, accent, pos));
            c.drawRoundRect(r, h / 2, h / 2, p);
            if (pos < 1) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(h * 0.06f);
                p.setColor(Palette.alpha(TEXT_DIM, 1 - pos));
                c.drawRoundRect(r, h / 2, h / 2, p);
                p.setStyle(Paint.Style.FILL);
            }
            float rad = h * (0.24f + 0.12f * pos);
            float cx = h / 2 + (w - h) * pos;
            p.setColor(Palette.mix(TEXT_DIM, BG, pos));
            c.drawCircle(cx, h / 2, rad, p);
        }
    }

    /** Simple slider with a thick track. */
    static final class Slider extends View {
        int min, max, value;
        int accent;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        Listener listener;

        interface Listener { void changed(int v, boolean done); }

        Slider(Context c, int min, int max, int value, int accent) {
            super(c);
            this.min = min;
            this.max = max;
            this.value = value;
            this.accent = accent;
        }

        @Override protected void onMeasure(int w, int h) {
            float d = getResources().getDisplayMetrics().density;
            setMeasuredDimension(MeasureSpec.getSize(w), Math.round(40 * d));
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            getParent().requestDisallowInterceptTouchEvent(true);
            float h = getHeight();
            float f = (e.getX() - h / 2) / (getWidth() - h);
            int v = Math.round(min + Math.max(0, Math.min(1, f)) * (max - min));
            boolean done = e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL;
            if (v != value || done) {
                if (v != value) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                value = v;
                invalidate();
                if (listener != null) listener.changed(v, done);
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float th = h * 0.42f;
            float f = (value - min) / (float) Math.max(1, max - min);
            r.set(0, (h - th) / 2, w, (h + th) / 2);
            p.setColor(SURFACE_HI);
            c.drawRoundRect(r, th / 4, th / 4, p);
            float x = h / 2 + (w - h) * f;
            float hw = h * 0.1f;
            r.set(0, (h - th) / 2, Math.max(th, x - hw), (h + th) / 2);
            p.setColor(accent);
            c.drawRoundRect(r, th / 4, th / 4, p);
            p.setColor(TEXT);
            r.set(x - hw / 2, h * 0.1f, x + hw / 2, h * 0.9f);
            c.drawRoundRect(r, hw / 2, hw / 2, p);
        }
    }

    /** Rounded clip for previews. */
    static void clip(View v, final float radius) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        v.setClipToOutline(true);
    }

    /** Fixed aspect-ratio frame. */
    static final class Aspect extends FrameLayout {
        final float ratio;
        Aspect(Context c, float ratio) { super(c); this.ratio = ratio; }

        @Override protected void onMeasure(int w, int h) {
            int width = MeasureSpec.getSize(w);
            int height = Math.round(width / ratio);
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        }
    }

    static void ellipsize(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
    }
}
