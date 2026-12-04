package io.github.vkardin.klokko;

import android.content.Context;

import java.util.Calendar;
import java.util.TimeZone;

/** Sunrise, sunset and moon phase, computed on the device. */
final class Astro {
    /** Moon age as a fraction of the cycle: 0 new, 0.5 full. */
    static double moonPhase(long millis) {
        double days = (millis - 947182440000L) / 86_400_000.0; // new moon 2000-01-06 18:14 UTC
        double synodic = 29.530588853;
        double p = (days % synodic) / synodic;
        return p < 0 ? p + 1 : p;
    }

    static int moonName(double p) {
        if (p < 0.03 || p > 0.97) return R.string.moon_new;
        if (p < 0.22) return R.string.moon_wax_crescent;
        if (p < 0.28) return R.string.moon_first_quarter;
        if (p < 0.47) return R.string.moon_wax_gibbous;
        if (p < 0.53) return R.string.moon_full;
        if (p < 0.72) return R.string.moon_wan_gibbous;
        if (p < 0.78) return R.string.moon_last_quarter;
        return R.string.moon_wan_crescent;
    }

    /** Location from the weather city, or a rough guess from the time zone. */
    static double[] location(Context c) {
        String lat = Prefs.str(c, Prefs.LAT, "");
        String lon = Prefs.str(c, Prefs.LON, "");
        try {
            if (!lat.isEmpty()) return new double[]{Double.parseDouble(lat), Double.parseDouble(lon)};
        } catch (NumberFormatException ignored) {}
        double offsetH = TimeZone.getDefault().getRawOffset() / 3_600_000.0;
        return new double[]{48.5, offsetH * 15};
    }

    /** Sunrise and sunset for today in minutes of local day; null for polar day/night. */
    static int[] sunTimes(Context c, Calendar day) {
        double[] loc = location(c);
        double lat = loc[0], lon = loc[1];
        int n = day.get(Calendar.DAY_OF_YEAR);
        double tz = day.getTimeZone().getOffset(day.getTimeInMillis()) / 3_600_000.0;
        double gamma = 2 * Math.PI / 365 * (n - 1);
        double eqtime = 229.18 * (0.000075 + 0.001868 * Math.cos(gamma) - 0.032077 * Math.sin(gamma)
                - 0.014615 * Math.cos(2 * gamma) - 0.040849 * Math.sin(2 * gamma));
        double decl = 0.006918 - 0.399912 * Math.cos(gamma) + 0.070257 * Math.sin(gamma) - 0.006758 * Math.cos(2 * gamma)
                + 0.000907 * Math.sin(2 * gamma) - 0.002697 * Math.cos(3 * gamma) + 0.00148 * Math.sin(3 * gamma);
        double latR = Math.toRadians(lat);
        double cosH = (Math.cos(Math.toRadians(90.833)) / (Math.cos(latR) * Math.cos(decl))) - Math.tan(latR) * Math.tan(decl);
        if (cosH > 1 || cosH < -1) return null;
        double ha = Math.toDegrees(Math.acos(cosH));
        double sunrise = 720 - 4 * (lon + ha) - eqtime + tz * 60;
        double sunset = 720 - 4 * (lon - ha) - eqtime + tz * 60;
        return new int[]{(int) Math.round(((sunrise % 1440) + 1440) % 1440), (int) Math.round(((sunset % 1440) + 1440) % 1440)};
    }

    static String hm(Env e, int minutes) {
        int h = minutes / 60, m = minutes % 60;
        if (e.is24) return Env.two(h) + ":" + Env.two(m);
        int d = h % 12 == 0 ? 12 : h % 12;
        return d + ":" + Env.two(m) + (h < 12 ? " AM" : " PM");
    }

    /** Draws the moon disc lit according to the phase. */
    static void moon(android.graphics.Canvas c, float cx, float cy, float r, double phase, int lit, int dark) {
        c.drawCircle(cx, cy, r, Draw.fill(dark));
        android.graphics.Path p = new android.graphics.Path();
        double k = Math.cos(phase * 2 * Math.PI);       // 1 new .. -1 full
        boolean waxing = phase < 0.5;
        android.graphics.RectF o = new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r);
        // lit half
        p.arcTo(o, waxing ? -90 : 90, 180, true);
        // terminator ellipse
        float w = (float) (r * Math.abs(k));
        android.graphics.RectF t = new android.graphics.RectF(cx - w, cy - r, cx + w, cy + r);
        boolean gibbous = k < 0;
        p.arcTo(t, waxing ? 90 : -90, gibbous ? 180 : -180, false);
        p.close();
        c.drawPath(p, Draw.fill(lit));
    }

    private Astro() {}
}
