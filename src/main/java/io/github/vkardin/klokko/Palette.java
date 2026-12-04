package io.github.vkardin.klokko;

import android.content.Context;
import android.graphics.Color;
import android.os.Build;

/** Colors used by every face. Swapped to a red, dim set at night. */
final class Palette {
    int bg = Color.BLACK;
    int fg, fgDim, fgFaint, card;
    int a1, a2, a3;
    boolean night;

    static final String[] PRESETS = {"system", "ember", "mint", "lavender", "ice", "rose", "gold", "lime", "ocean", "sunset", "mono", "custom"};

    static int[] preset(String id) {
        switch (id) {
            case "ember": return new int[]{0xFFFF9E7A, 0xFFFFC46B, 0xFFFF6B8B};
            case "mint": return new int[]{0xFF7BE0B5, 0xFF9AD7FF, 0xFFD5F28A};
            case "lavender": return new int[]{0xFFB9A4FF, 0xFFFF9ED8, 0xFF8FD3FF};
            case "ice": return new int[]{0xFF8FD3FF, 0xFFB8F0FF, 0xFF9EA8FF};
            case "rose": return new int[]{0xFFFF8FA3, 0xFFFFC2A8, 0xFFD69CFF};
            case "gold": return new int[]{0xFFF4C76B, 0xFFFFE2A6, 0xFFFF9E5E};
            case "mono": return new int[]{0xFFF2F2F2, 0xFFBDBDBD, 0xFF8A8A8A};
            case "lime": return new int[]{0xFFC8F26B, 0xFF6BE0C8, 0xFFF2E36B};
            case "ocean": return new int[]{0xFF5AC8FA, 0xFF64D2C8, 0xFF7A8CFF};
            case "sunset": return new int[]{0xFFFF7A59, 0xFFFFB86B, 0xFFE65C9C};
            default: return new int[]{0xFFFF9E7A, 0xFFB9A4FF, 0xFF7BE0B5};
        }
    }

    static Palette build(Context c, boolean night, boolean red) {
        Palette p = new Palette();
        p.night = night;
        if (night && red) {
            p.fg = 0xFFE0453A;
            p.fgDim = 0xA0C4372E;
            p.fgFaint = 0x40C4372E;
            p.card = 0x00000000;
            p.a1 = 0xFFFF5A4A;
            p.a2 = 0xFFC8402F;
            p.a3 = 0xFF9E2F24;
            return p;
        }
        String id = Prefs.str(c, Prefs.ACCENT, "system");
        int[] a;
        if ("system".equals(id) && Build.VERSION.SDK_INT >= 31) {
            a = new int[]{
                    c.getColor(android.R.color.system_accent1_200),
                    c.getColor(android.R.color.system_accent3_200),
                    c.getColor(android.R.color.system_accent2_200)};
        } else if ("custom".equals(id)) {
            a = fromHue(Prefs.integer(c, Prefs.HUE, 200));
        } else {
            a = preset(id);
        }
        p.a1 = a[0];
        p.a2 = a[1];
        p.a3 = a[2];
        p.fg = 0xFFF5F3F7;
        p.fgDim = 0x99F5F3F7;
        p.fgFaint = 0x2EF5F3F7;
        p.card = night ? 0x00000000 : 0x14FFFFFF;
        if (night) {
            p.fg = 0xFFB8B4BE;
            p.fgDim = 0x80B8B4BE;
            p.fgFaint = 0x26B8B4BE;
            p.a1 = dim(p.a1, 0.75f);
            p.a2 = dim(p.a2, 0.75f);
            p.a3 = dim(p.a3, 0.75f);
        }
        return p;
    }

    static int[] fromHue(int hue) {
        return new int[]{
                Color.HSVToColor(new float[]{hue, 0.5f, 1f}),
                Color.HSVToColor(new float[]{(hue + 40) % 360, 0.42f, 1f}),
                Color.HSVToColor(new float[]{(hue + 320) % 360, 0.45f, 0.95f})};
    }

    static int dim(int color, float f) {
        return Color.argb(Color.alpha(color), (int) (Color.red(color) * f),
                (int) (Color.green(color) * f), (int) (Color.blue(color) * f));
    }

    static int alpha(int color, float a) {
        return (color & 0x00FFFFFF) | (Math.round(Color.alpha(color) * Math.max(0, Math.min(1, a))) << 24);
    }

    static int mix(int c1, int c2, float t) {
        t = Math.max(0, Math.min(1, t));
        return Color.argb(
                Math.round(Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * t),
                Math.round(Color.red(c1) + (Color.red(c2) - Color.red(c1)) * t),
                Math.round(Color.green(c1) + (Color.green(c2) - Color.green(c1)) * t),
                Math.round(Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * t));
    }
}
