package io.github.vkardin.klokko;

import android.content.Context;
import android.os.SystemClock;
import android.text.format.DateFormat;

import java.util.Calendar;
import java.util.Locale;

/** Everything a face needs to draw one frame. */
final class Env {
    final Context ctx;
    final float dp;
    final Locale locale;
    final Calendar now = Calendar.getInstance();
    Palette p;
    boolean is24;
    boolean seconds;
    boolean info;
    boolean cards;
    boolean preview;
    boolean controls;        // on-screen controls are visible
    boolean smooth;          // on the charger: animate at the display rate
    float viewW;             // width of the (possibly rotated) screen
    float viewH;             // and its height
    long uptime;             // SystemClock.uptimeMillis() for animations
    Hub hub;

    Env(Context c) {
        ctx = c.getApplicationContext();
        dp = c.getResources().getDisplayMetrics().density;
        locale = c.getResources().getConfiguration().getLocales().get(0);
        reload(false);
    }

    void reload(boolean night) {
        boolean red = Prefs.bool(ctx, Prefs.NIGHT_RED, true);
        p = Palette.build(ctx, night, red);
        String f = Prefs.str(ctx, Prefs.CLOCK_FORMAT, "auto");
        is24 = "24".equals(f) || ("auto".equals(f) && DateFormat.is24HourFormat(ctx));
        seconds = Prefs.bool(ctx, Prefs.SECONDS, true) && !night;
        info = Prefs.bool(ctx, Prefs.INFO, true);
        cards = Prefs.bool(ctx, Prefs.CARDS, true);
    }

    void tick() {
        now.setTimeInMillis(System.currentTimeMillis());
        uptime = SystemClock.uptimeMillis();
    }

    int hour() { return now.get(Calendar.HOUR_OF_DAY); }
    int minute() { return now.get(Calendar.MINUTE); }
    int second() { return now.get(Calendar.SECOND); }

    int displayHour() {
        int h = hour();
        if (is24) return h;
        h = h % 12;
        return h == 0 ? 12 : h;
    }

    String hh() {
        int h = displayHour();
        return is24 ? two(h) : String.valueOf(h);
    }

    String mm() { return two(minute()); }

    static String two(int v) { return v < 10 ? "0" + v : String.valueOf(v); }

    String ampm() {
        if (is24) return "";
        return hour() < 12 ? "AM" : "PM";
    }

    String weekday() {
        return cap(DateFormat.format("EEEE", now).toString());
    }

    String dateLong() {
        String pattern = DateFormat.getBestDateTimePattern(locale, "dMMMM");
        return DateFormat.format(pattern, now).toString();
    }

    String dateShort() {
        String pattern = DateFormat.getBestDateTimePattern(locale, "EEEdMMM");
        return cap(DateFormat.format(pattern, now).toString());
    }

    static String cap(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }

    String str(int res) { return ctx.getString(res); }
}
