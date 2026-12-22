package io.github.vkardin.klokko;

import android.content.Context;
import android.graphics.Typeface;

import java.util.HashMap;
import java.util.Map;

/** Bundled typefaces, loaded once. */
final class Fonts {
    static final String THIN = "outfit_thin";
    static final String LIGHT = "outfit_light";
    static final String SEMIBOLD = "outfit_semibold";
    static final String BLACK = "outfit_black";
    static final String BEBAS = "bebas";
    static final String SERIF = "serif";
    static final String SERIF_ITALIC = "serif_italic";
    static final String MONO = "mono";
    static final String TITLE = "geologica_bold";
    static final String TEXT = "onest_400regular";
    static final String TEXT_MEDIUM = "onest_500medium";
    static final String TEXT_BOLD = "onest_700bold";
    static final String WIDE_LIGHT = "unbounded_light";
    static final String WIDE_BOLD = "unbounded_bold";

    private static final Map<String, Typeface> cache = new HashMap<>();

    static synchronized Typeface get(Context c, String name) {
        Typeface t = cache.get(name);
        if (t == null) {
            try {
                t = Typeface.createFromAsset(c.getApplicationContext().getAssets(), "fonts/" + name + ".ttf");
            } catch (RuntimeException e) {
                t = Typeface.DEFAULT;
            }
            cache.put(name, t);
        }
        return t;
    }

    private Fonts() {}
}
