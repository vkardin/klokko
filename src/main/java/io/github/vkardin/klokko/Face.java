package io.github.vkardin.klokko;

import android.graphics.Canvas;
import android.graphics.RectF;

/** One screen style. Faces are stateless drawers apart from small animation state. */
abstract class Face {
    static final long TICK_MINUTE = 60_000, TICK_SECOND = 1000, TICK_FAST = 250, TICK_FRAME = 33;

    final String id;
    final int name;

    Face(String id, int name) {
        this.id = id;
        this.name = name;
    }

    abstract void draw(Canvas c, RectF r, Env e);

    /** Name shown to people. */
    String label(android.content.Context c) { return c.getString(name); }

    /** How often this face needs a redraw right now. */
    long tick(Env e) {
        if (e.seconds && e.smooth) return TICK_FRAME;
        return e.seconds ? TICK_SECOND : TICK_MINUTE;
    }

    /** Returns true if the tap was used. */
    boolean tap(float x, float y, RectF r, Env e) { return false; }

    /** Called when the face becomes visible or hidden, to start/stop heavier sources. */
    void visible(Env e, boolean on) {}
}
