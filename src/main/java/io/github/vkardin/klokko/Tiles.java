package io.github.vkardin.klokko;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Free layout of the widgets page and its on-screen editor. Widgets sit on a 6 x 4 grid in landscape
 * (turned to 4 x 6 in portrait); in the editor they are dragged around, resized by the corner and
 * swapped with a tap. An empty layout means the classic two flip-through halves.
 */
final class Tiles {
    static final int COLS = 6, ROWS = 4, MIN = 2;

    static final class Tile {
        String id;
        int x, y, w, h;     // landscape grid cells

        Tile(String id, int x, int y, int w, int h) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        Tile copy() { return new Tile(id, x, y, w, h); }
    }

    // ------------------------------------------------------------------ model

    static List<Tile> parse(String s, Map<String, Face> known) {
        List<Tile> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String part : s.split(";")) {
            String[] f = part.split(":");
            if (f.length != 5 || !known.containsKey(f[0])) continue;
            try {
                Tile t = new Tile(f[0], Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]));
                boolean dup = false;
                for (Tile o : out) if (o.id.equals(t.id)) dup = true;
                if (!dup && fits(out, null, t.x, t.y, t.w, t.h)) out.add(t);
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    static String format(List<Tile> tiles) {
        StringBuilder sb = new StringBuilder();
        for (Tile t : tiles) {
            if (t.id == null) continue;
            if (sb.length() > 0) sb.append(';');
            sb.append(t.id).append(':').append(t.x).append(':').append(t.y).append(':').append(t.w).append(':').append(t.h);
        }
        return sb.toString();
    }

    /** The cells are inside the grid and no other tile covers them. */
    static boolean fits(List<Tile> tiles, Tile self, int x, int y, int w, int h) {
        if (x < 0 || y < 0 || w < MIN || h < MIN || x + w > COLS || y + h > ROWS) return false;
        for (Tile o : tiles) {
            if (o == self) continue;
            if (x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h) return false;
        }
        return true;
    }

    /** Where a tile is on screen. In portrait the grid is turned: landscape columns become rows. */
    static void rect(Tile t, RectF area, float gap, RectF out) {
        boolean land = area.width() >= area.height();
        int c = land ? t.x : t.y, r = land ? t.y : t.x, w = land ? t.w : t.h, h = land ? t.h : t.w;
        int cols = land ? COLS : ROWS, rows = land ? ROWS : COLS;
        float cw = (area.width() + gap) / cols, ch = (area.height() + gap) / rows;
        out.set(area.left + c * cw, area.top + r * ch, area.left + (c + w) * cw - gap, area.top + (r + h) * ch - gap);
    }

    static float gap(RectF area, Env e) {
        return Math.min(area.width(), area.height()) * 0.035f;
    }

    // ------------------------------------------------------------------ editor

    private final View view;
    private final Env env;
    private final Map<String, Face> faces;
    private final List<String> order;          // widget ids in the order the picker shows them
    boolean on;
    final List<Tile> work = new ArrayList<>();

    private Tile active;                       // tile under the finger
    private int mode;                          // 0 none, 1 maybe move, 2 moving, 3 resize, 4 remove, 5 button
    private float downX, downY, offX, offY;
    private final RectF floating = new RectF();
    private int candX, candY;
    private boolean candOk;
    private final RectF area = new RectF();
    private final RectF bDone = new RectF(), bAdd = new RectF(), bReset = new RectF();
    private String pressedButton;
    private Tile picking;                      // the picker is open for this tile
    private boolean pickingNew;
    private final List<RectF> chipRects = new ArrayList<>();
    private final List<String> chipIds = new ArrayList<>();
    private final RectF panel = new RectF();
    private long dropAt;
    private Tile dropped;
    private final RectF dropFrom = new RectF();
    private String note;
    private long noteAt;

    interface Done { void done(List<Tile> tiles, boolean classic); }
    private final Done done;

    Tiles(View view, Env env, Map<String, Face> faces, List<String> order, Done done) {
        this.view = view;
        this.env = env;
        this.faces = faces;
        this.order = order;
        this.done = done;
    }

    void start(List<Tile> from) {
        work.clear();
        for (Tile t : from) work.add(t.copy());
        on = true;
        active = null;
        picking = null;
        mode = 0;
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        view.invalidate();
    }

    void finish(boolean classic) {
        if (!on) return;
        on = false;
        picking = null;
        active = null;
        for (int i = work.size() - 1; i >= 0; i--) if (work.get(i).id == null) work.remove(i);
        done.done(classic ? new ArrayList<Tile>() : new ArrayList<>(work), classic);
        view.invalidate();
    }

    /** The area the tiles take while editing: the page minus the toolbar. */
    RectF area(RectF content) {
        float bar = 54 * env.dp;
        area.set(content.left, content.top + bar, content.right, content.bottom);
        return area;
    }

    boolean busy() {
        return mode == 2 || mode == 3 || env.uptime - dropAt < 260 || env.uptime - noteAt < 2600;
    }

    // ------------------------------------------------------------------ drawing

    void draw(Canvas c, RectF content, float w, float h) {
        Palette p = env.p;
        float dp = env.dp;
        RectF a = area(content);
        float gap = gap(a, env);
        // grid dots
        boolean land = a.width() >= a.height();
        int cols = land ? COLS : ROWS, rows = land ? ROWS : COLS;
        float cw = (a.width() + gap) / cols, ch = (a.height() + gap) / rows;
        Paint dot = Draw.fill(Palette.alpha(p.fg, 0.16f));
        for (int i = 0; i <= cols; i++) {
            for (int j = 0; j <= rows; j++) {
                c.drawCircle(a.left + i * cw - (i > 0 ? gap / 2 : 0), a.top + j * ch - (j > 0 ? gap / 2 : 0), 1.6f * dp, dot);
            }
        }
        RectF r = new RectF();
        // target slot while dragging
        if (mode == 2 && active != null) {
            Tile t = new Tile(active.id, candX, candY, active.w, active.h);
            rect(t, a, gap, r);
            int col = candOk ? p.a1 : 0xFFE5484D;
            float rad = Math.min(24 * dp, Math.min(r.width(), r.height()) * 0.12f);
            c.drawRoundRect(r, rad, rad, Draw.fill(Palette.alpha(col, 0.12f)));
            Paint st = Draw.stroke(Palette.alpha(col, 0.8f), 1.5f * dp);
            st.setPathEffect(new android.graphics.DashPathEffect(new float[]{8 * dp, 6 * dp}, 0));
            c.drawRoundRect(r, rad, rad, st);
            st.setPathEffect(null);
        }
        for (Tile t : work) {
            if (t == active && mode == 2) continue;
            rect(t, a, gap, r);
            if (t == dropped && env.uptime - dropAt < 240) {
                float k = (env.uptime - dropAt) / 240f;
                k = 1 - (1 - k) * (1 - k);
                r.set(dropFrom.left + (r.left - dropFrom.left) * k, dropFrom.top + (r.top - dropFrom.top) * k,
                        dropFrom.right + (r.right - dropFrom.right) * k, dropFrom.bottom + (r.bottom - dropFrom.bottom) * k);
            }
            tile(c, t, r, false);
        }
        if (mode == 2 && active != null) tile(c, active, floating, true);
        toolbar(c, content, w);
        if (picking != null) picker(c, w, h);
    }

    private void tile(Canvas c, Tile t, RectF r, boolean lifted) {
        Palette p = env.p;
        float dp = env.dp;
        float rad = Math.min(24 * dp, Math.min(r.width(), r.height()) * 0.12f);
        if (lifted) {
            RectF sh = new RectF(r);
            sh.offset(0, 6 * dp);
            c.drawRoundRect(sh, rad, rad, Draw.fill(0x66000000));
            c.drawRoundRect(r, rad, rad, Draw.fill(Palette.mix(p.bg, p.fg, 0.08f)));
        }
        Face f = t.id != null ? faces.get(t.id) : null;
        if (f != null) {
            int save = c.save();
            c.clipRect(r);
            boolean cards = env.cards;
            env.cards = true;
            try { f.draw(c, r, env); } catch (RuntimeException ignored) {}
            env.cards = cards;
            c.restoreToCount(save);
        } else {
            c.drawRoundRect(r, rad, rad, Draw.fill(Palette.alpha(p.fg, 0.06f)));
            TextPaint q = Draw.text(Fonts.get(env.ctx, Fonts.TEXT_BOLD), 30 * dp, p.fgDim);
            Draw.centered(c, "+", r.centerX(), r.centerY(), q);
        }
        float pulse = 0.65f + 0.35f * (float) Math.sin(env.uptime / 420.0);
        c.drawRoundRect(r, rad, rad, Draw.stroke(Palette.alpha(p.a1, lifted ? 1f : 0.55f + 0.25f * pulse), 1.6f * dp));
        // remove (top left) and resize (bottom right) handles
        float hs = 13 * dp;
        c.drawCircle(r.left + hs * 0.6f, r.top + hs * 0.6f, hs, Draw.fill(0xFF2A2A33));
        float xx = hs * 0.38f, cx = r.left + hs * 0.6f, cy = r.top + hs * 0.6f;
        Paint st = Draw.stroke(0xFFF2F2F2, 1.8f * dp);
        c.drawLine(cx - xx, cy - xx, cx + xx, cy + xx, st);
        c.drawLine(cx + xx, cy - xx, cx - xx, cy + xx, st);
        float rx = r.right - hs * 0.6f, ry = r.bottom - hs * 0.6f;
        c.drawCircle(rx, ry, hs, Draw.fill(p.a1));
        Paint ar = Draw.stroke(0xFF14111F, 1.8f * dp);
        float d = hs * 0.4f;
        c.drawLine(rx - d, ry - d, rx + d, ry + d, ar);
        c.drawLine(rx + d, ry + d, rx + d - d * 0.8f, ry + d, ar);
        c.drawLine(rx + d, ry + d, rx + d, ry + d - d * 0.8f, ar);
        c.drawLine(rx - d, ry - d, rx - d + d * 0.8f, ry - d, ar);
        c.drawLine(rx - d, ry - d, rx - d, ry - d + d * 0.8f, ar);
    }

    private void toolbar(Canvas c, RectF content, float w) {
        Palette p = env.p;
        float dp = env.dp;
        float ph = 36 * dp, top = content.top + 4 * dp;
        TextPaint t = Draw.text(Fonts.get(env.ctx, Fonts.TEXT_BOLD), 14 * dp, 0xFF14111F);
        String ds = env.str(R.string.edit_done);
        float dw = t.measureText(ds) + 36 * dp;
        bDone.set(content.right - dw, top, content.right, top + ph);
        c.drawRoundRect(bDone, ph / 2, ph / 2, Draw.fill(p.a1));
        t.setTextAlign(Paint.Align.CENTER);
        c.drawText(ds, bDone.centerX(), bDone.centerY() + 5 * dp, t);
        t.setColor(p.fg);
        String as = "+  " + env.str(R.string.edit_add);
        float aw = t.measureText(as) + 32 * dp;
        bAdd.set(content.left, top, content.left + aw, top + ph);
        c.drawRoundRect(bAdd, ph / 2, ph / 2, Draw.fill(Palette.mix(p.bg, p.fg, 0.14f)));
        c.drawText(as, bAdd.centerX(), bAdd.centerY() + 5 * dp, t);
        TextPaint rt = Draw.text(Fonts.get(env.ctx, Fonts.TEXT_MEDIUM), 13 * dp, p.fgDim);
        rt.setTextAlign(Paint.Align.CENTER);
        String rs = env.str(R.string.edit_classic);
        float rw = rt.measureText(rs) + 28 * dp;
        bReset.set(bAdd.right + 8 * dp, top, bAdd.right + 8 * dp + rw, top + ph);
        c.drawRoundRect(bReset, ph / 2, ph / 2, Draw.stroke(Palette.alpha(p.fg, 0.2f), 1 * dp));
        c.drawText(rs, bReset.centerX(), bReset.centerY() + 4.5f * dp, rt);
        String hint = note != null && env.uptime - noteAt < 2600 ? note : env.str(R.string.edit_hint);
        float hl = bReset.right + 14 * dp, hr = bDone.left - 14 * dp;
        if (hr - hl > 80 * dp) {
            TextPaint ht = Draw.text(Fonts.get(env.ctx, Fonts.TEXT), 12.5f * dp, note != null && env.uptime - noteAt < 2600 ? p.a1 : p.fgDim);
            ht.setTextAlign(Paint.Align.CENTER);
            c.drawText(Draw.ellipsize(ht, hint, hr - hl), (hl + hr) / 2, top + ph / 2 + 4.5f * dp, ht);
        }
    }

    private void picker(Canvas c, float w, float h) {
        Palette p = env.p;
        float dp = env.dp;
        c.drawColor(0xCC000000);
        float pw = Math.min(w - 40 * dp, 720 * dp), phh = Math.min(h - 40 * dp, 420 * dp);
        panel.set(w / 2 - pw / 2, h / 2 - phh / 2, w / 2 + pw / 2, h / 2 + phh / 2);
        c.drawRoundRect(panel, 28 * dp, 28 * dp, Draw.fill(0xFF17171D));
        TextPaint tt = Draw.text(Fonts.get(env.ctx, Fonts.TEXT_BOLD), 17 * dp, p.fg);
        c.drawText(env.str(R.string.edit_pick), panel.left + 24 * dp, panel.top + 38 * dp, tt);
        chipRects.clear();
        chipIds.clear();
        int cols = pw > 560 * dp ? 4 : pw > 380 * dp ? 3 : 2;
        float gx = 8 * dp, cw = (pw - 48 * dp - gx * (cols - 1)) / cols;
        float chh = Math.min(42 * dp, (phh - 70 * dp) / ((order.size() + cols - 1) / cols) - gx);
        float y = panel.top + 58 * dp;
        TextPaint ct = Draw.text(Fonts.get(env.ctx, Fonts.TEXT_MEDIUM), Math.min(14 * dp, chh * 0.36f), p.fg);
        ct.setTextAlign(Paint.Align.CENTER);
        int i = 0;
        for (String id : order) {
            Face f = faces.get(id);
            if (f == null) continue;
            boolean used = false;
            for (Tile t : work) if (t != picking && id.equals(t.id)) used = true;
            boolean cur = id.equals(picking.id);
            float x = panel.left + 24 * dp + (i % cols) * (cw + gx);
            float yy = y + (i / cols) * (chh + gx);
            RectF r = new RectF(x, yy, x + cw, yy + chh);
            c.drawRoundRect(r, chh / 2, chh / 2, Draw.fill(cur ? p.a1 : Palette.alpha(p.fg, used ? 0.04f : 0.1f)));
            ct.setColor(cur ? 0xFF14111F : used ? Palette.alpha(p.fg, 0.3f) : p.fg);
            c.drawText(Draw.ellipsize(ct, f.label(env.ctx), cw - 16 * dp), r.centerX(), r.centerY() + ct.getTextSize() * 0.35f, ct);
            if (!used) {
                chipRects.add(r);
                chipIds.add(id);
            }
            i++;
        }
    }

    // ------------------------------------------------------------------ touch

    private static boolean near(RectF r, float x, float y, float pad) {
        return !r.isEmpty() && x >= r.left - pad && x <= r.right + pad && y >= r.top - pad && y <= r.bottom + pad;
    }

    boolean touch(MotionEvent e, RectF content, int slop) {
        float x = e.getX(), y = e.getY();
        float dp = env.dp;
        RectF a = area(content);
        float gap = gap(a, env);
        RectF r = new RectF();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = x;
                downY = y;
                mode = 0;
                active = null;
                pressedButton = null;
                if (picking != null) { mode = 5; return true; }
                if (near(bDone, x, y, 6 * dp)) { mode = 5; pressedButton = "done"; return true; }
                if (near(bAdd, x, y, 6 * dp)) { mode = 5; pressedButton = "add"; return true; }
                if (near(bReset, x, y, 6 * dp)) { mode = 5; pressedButton = "classic"; return true; }
                float hs = 13 * dp;
                for (int i = work.size() - 1; i >= 0; i--) {
                    Tile t = work.get(i);
                    rect(t, a, gap, r);
                    if (Math.hypot(x - (r.right - hs * 0.6f), y - (r.bottom - hs * 0.6f)) < hs + 14 * dp) {
                        active = t; mode = 3; return true;
                    }
                    if (Math.hypot(x - (r.left + hs * 0.6f), y - (r.top + hs * 0.6f)) < hs + 12 * dp) {
                        active = t; mode = 4; return true;
                    }
                    if (r.contains(x, y)) {
                        active = t;
                        mode = 1;
                        offX = x - r.left;
                        offY = y - r.top;
                        floating.set(r);
                        return true;
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mode == 1 && Math.hypot(x - downX, y - downY) > slop) {
                    mode = 2;
                    candX = active.x;
                    candY = active.y;
                    candOk = true;
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                if (mode == 2) {
                    floating.offsetTo(x - offX, y - offY);
                    int[] cell = cellAt(floating.left, floating.top, a, gap, true);
                    int cx = cell[0], cy = cell[1];
                    // clamp into the grid so a drag past the edge still lands
                    cx = Math.max(0, Math.min(COLS - active.w, cx));
                    cy = Math.max(0, Math.min(ROWS - active.h, cy));
                    if (cx != candX || cy != candY) {
                        candX = cx;
                        candY = cy;
                        candOk = fits(work, active, cx, cy, active.w, active.h);
                        if (candOk) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    view.invalidate();
                } else if (mode == 3) {
                    int[] end = cellAt(x, y, a, gap, false);           // the cell under the finger becomes the far corner
                    int w = end[0] - active.x + 1, h = end[1] - active.y + 1;
                    w = Math.max(MIN, Math.min(COLS - active.x, w));
                    h = Math.max(MIN, Math.min(ROWS - active.y, h));
                    if ((w != active.w || h != active.h) && fits(work, active, active.x, active.y, w, h)) {
                        active.w = w;
                        active.h = h;
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    view.invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                boolean tap = Math.hypot(x - downX, y - downY) < slop * 1.5f;
                if (picking != null) {
                    if (tap) pick(x, y);
                } else if ("done".equals(pressedButton) && tap) {
                    finish(false);
                } else if ("add".equals(pressedButton) && tap) {
                    add();
                } else if ("classic".equals(pressedButton) && tap) {
                    finish(true);
                } else if (mode == 2) {
                    dropFrom.set(floating);
                    if (candOk) {
                        active.x = candX;
                        active.y = candY;
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    dropped = active;
                    dropAt = env.uptime;
                } else if (mode == 4 && tap) {
                    work.remove(active);
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                } else if (mode == 1 && tap) {
                    picking = active;
                    pickingNew = false;
                }
                mode = 0;
                active = null;
                pressedButton = null;
                view.invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mode = 0;
                active = null;
                view.invalidate();
                return true;
        }
        return true;
    }

    /** Landscape grid cell under a point of the editing area. */
    private int[] cellAt(float px, float py, RectF a, float gap, boolean corner) {
        boolean land = a.width() >= a.height();
        int cols = land ? COLS : ROWS, rows = land ? ROWS : COLS;
        float cw = (a.width() + gap) / cols, ch = (a.height() + gap) / rows;
        // corner: the grid line nearest to a tile's top left corner; otherwise the cell the point is in
        int c = corner ? Math.round((px - a.left) / cw) : (int) Math.floor((px - a.left) / cw);
        int r = corner ? Math.round((py - a.top) / ch) : (int) Math.floor((py - a.top) / ch);
        c = Math.max(0, Math.min(cols - 1, c));
        r = Math.max(0, Math.min(rows - 1, r));
        return land ? new int[]{c, r} : new int[]{r, c};
    }

    private void add() {
        for (int h = ROWS; h >= MIN; h--) {
            for (int w = 3; w >= MIN; w--) {
                for (int y = 0; y + h <= ROWS; y++) {
                    for (int x = 0; x + w <= COLS; x++) {
                        if (fits(work, null, x, y, w, h)) {
                            Tile t = new Tile(null, x, y, w, h);
                            work.add(t);
                            picking = t;
                            pickingNew = true;
                            return;
                        }
                    }
                }
            }
        }
        note = env.str(R.string.edit_full);
        noteAt = env.uptime;
    }

    private void pick(float x, float y) {
        for (int i = 0; i < chipRects.size(); i++) {
            if (near(chipRects.get(i), x, y, 3 * env.dp)) {
                picking.id = chipIds.get(i);
                picking = null;
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                return;
            }
        }
        if (!panel.contains(x, y)) {
            if (pickingNew && picking.id == null) work.remove(picking);
            picking = null;
        }
    }

    /** Faces drawn while editing, so they can start their data sources. */
    List<Face> visible() {
        List<Face> l = new ArrayList<>();
        for (Tile t : work) {
            Face f = t.id != null ? faces.get(t.id) : null;
            if (f != null) l.add(f);
        }
        return l;
    }
}
