package io.github.vkardin.klokko;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** All user settings in one place. */
final class Prefs {
    static final String FILE = "klokko";

    static final String PAGES = "pages";                // ordered csv of page ids
    static final String PAGE_CURRENT = "page_current";
    static final String CLOCKS = "clocks";              // enabled clock faces, ordered csv
    static final String CLOCK_CURRENT = "clock_current";
    static final String MUSIC = "music";                // enabled music faces
    static final String MUSIC_CURRENT = "music_current";
    static final String LEFT = "left_stack";
    static final String RIGHT = "right_stack";
    static final String LEFT_IDX = "left_idx";
    static final String RIGHT_IDX = "right_idx";

    static final String ACCENT = "accent";
    static final String NIGHT = "night";                // auto | schedule | always | off
    static final String NIGHT_LUX = "night_lux";
    static final String NIGHT_FROM = "night_from";      // minutes of day
    static final String NIGHT_TO = "night_to";
    static final String NIGHT_RED = "night_red";
    static final String NIGHT_DIM = "night_dim";        // 0..100
    static final String SECONDS = "seconds";
    static final String CLOCK_FORMAT = "clock_format";  // auto | 24 | 12
    static final String BURN_IN = "burn_in";
    static final String INFO = "info_column";
    static final String CARDS = "cards";
    static final String AUTO_MUSIC = "auto_music";
    static final String LYRICS = "lyrics";
    static final String VISUALIZER = "visualizer";
    static final String NOTIF_PRIVATE = "notif_private";
    static final String WORLD = "world_zones";
    static final String CITY = "weather_city";
    static final String LAT = "weather_lat";
    static final String LON = "weather_lon";
    static final String UNITS = "units";                // c | f
    static final String DOUBLE_TAP_EXIT = "double_tap_exit";
    static final String BRIGHT = "bright";
    static final String AUTOSTART = "autostart";
    static final String CLOSE_UNPLUG = "close_unplug";
    static final String LAUNCH_MODE = "launch_mode";    // charging | always | off
    static final String WIRELESS_ONLY = "wireless_only"; // "charging" mode: open only on a wireless charger
    static final String AOD_MIN_BATTERY = "aod_min_battery";
    static final String AOD_TIMEOUT = "aod_timeout";    // minutes on battery, 0 = never
    static final String AOD_POCKET = "aod_pocket";
    static final String AOD_ECO = "aod_eco";
    static final String AOD_KEEP_UNPLUG = "aod_keep_unplug";
    static final String BACKGROUND = "background";      // black | aurora | photo
    static final String SCALE = "scale";                // percent
    static final String HUE = "hue";                    // custom accent hue
    static final String CYCLE = "cycle";                // minutes, 0 = off
    static final String ORIENTATION = "orientation";    // auto | landscape | portrait
    static final String OVERLAY_SECONDS = "overlay_seconds";
    static final String PHOTOS = "photos";
    static final String PHOTO_CURRENT = "photo_current";              // newline separated uris
    static final String PHOTO_INTERVAL = "photo_interval"; // seconds
    static final String PHOTO_MOTION = "photo_motion";
    static final String PHOTO_CLOCK = "photo_clock";
    static final String STATUS = "status";
    static final String DELIVERY_ANY = "delivery_any";
    static final String QUIET = "quiet";
    static final String MUSIC_GLOW = "music_glow";
    static final String ALERTS = "alerts";
    static final String ALERT_REGION = "alert_region";
    static final String ALERTS_TOKEN = "alerts_token";
    static final String ALERT_DISTRICT = "alert_district";            // siren.pp.ua district id, "" = any district
    static final String ALERT_DISTRICT_NAME = "alert_district_name";  // its name, matched against alerts.in.ua
    static final String OUTAGES = "outages";
    static final String OUTAGE_REGION = "outage_region";
    static final String OUTAGE_GROUP = "outage_group";
    static final String SUNRISE = "sunrise";
    static final String SMART_PAGES = "smart_pages";
    static final String SMOOTH = "smooth";
    static final String ALERT_STYLE = "alert_style";     // pill | dot | off
    static final String BANNER_SECONDS = "banner_seconds";
    static final String INFO_BANNERS = "info_banners";
    static final String WEATHER_CURRENT = "weather_current";
    static final String SUNRISE_MIN = "sunrise_min";
    static final String PLUG_AT = "plug_at";
    static final String UA_CURRENT = "ua_current";
    static final String TIMER_CURRENT = "timer_current";
    static final String VIBRATE = "vibrate";
    static final String BANNERS = "banners";
    static final String NOTIF_STRIP = "notif_strip";     // row of app icons at the bottom
    static final String UPD_AUTO = "upd_auto";
    static final String UPD_CHECKED_AT = "upd_checked_at";
    static final String UPD_VERSION = "upd_version";
    static final String UPD_URL = "upd_url";
    static final String UPD_SHA = "upd_sha";
    static final String UPD_SIZE = "upd_size";
    static final String UPD_NOTES = "upd_notes";
    static final String UPD_SEEN = "upd_seen";
    static final String UPD_SEEN_AT = "upd_seen_at";
    static final String UPD_TOLD = "upd_told";
    static final String UPD_SESSION = "upd_session";
    static final String UPD_BY_HAND = "upd_by_hand";
    static final String UPD_AUTO_FAILED = "upd_auto_failed";
    static final String UPD_REFUSED = "upd_refused";
    static final String AUTO_DELIVERY = "auto_delivery";
    static final String DELIVERY_CURRENT = "delivery_current";             // dream keeps normal brightness during the day

    static final String LIVE_CARD = "live_card";          // live delivery, ride and navigation card over every page
    static final String LIVE_NAV = "live_nav";            // follow turn-by-turn navigation
    static final String WIDGET_LAYOUT = "widget_layout";  // free layout: "id:x:y:w:h;..." on a 6x4 grid, "" = two stacks
    static final String CUSTOM_FACES = "custom_faces";    // ids of own faces, csv; each spec under "face_<id>"
    static final String UPGRADED = "upgraded_to";         // last version whose one-time setup ran

    static final String[] DEFAULT_PAGES = {"clock", "widgets", "weather", "ua", "music", "photos", "timer", "delivery"};
    static final String DEFAULT_LEFT = "clock,battery,alarm,sun,system,world";
    static final String DEFAULT_RIGHT = "outage,alert,calendar,weather,events,notifications,media,rates,air,day";
    static final String DEFAULT_WORLD = "Europe/London,America/New_York,Asia/Tokyo";

    /** One-time changes for people coming from an older version: new styles join their lists. */
    static void upgrade(Context c) {
        SharedPreferences sp = get(c);
        if (sp.getInt(UPGRADED, 0) >= 300) return;
        SharedPreferences.Editor ed = sp.edit();
        String music = sp.getString(MUSIC, null);
        if (music != null && !music.isEmpty()) {
            List<String> l = list(c, MUSIC, "");
            int at = l.indexOf("lyrics") + 1;
            if (!l.contains("cover")) l.add(Math.min(at, l.size()), "cover");
            if (!l.contains("queue")) l.add(Math.min(at + 1, l.size()), "queue");
            ed.putString(MUSIC, String.join(",", l));
        }
        ed.putInt(UPGRADED, 300).apply();
    }

    static SharedPreferences get(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static List<String> list(Context c, String key, String def) {
        String v = get(c).getString(key, def);
        List<String> out = new ArrayList<>();
        if (v == null || v.isEmpty()) return out;
        for (String s : v.split(",")) {
            s = s.trim();
            if (!s.isEmpty() && !out.contains(s)) out.add(s);
        }
        return out;
    }

    static void putList(Context c, String key, List<String> v) {
        StringBuilder sb = new StringBuilder();
        for (String s : v) {
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        get(c).edit().putString(key, sb.toString()).apply();
    }

    static String join(String... v) {
        return String.join(",", Arrays.asList(v));
    }

    static boolean bool(Context c, String key, boolean def) {
        return get(c).getBoolean(key, def);
    }

    static int integer(Context c, String key, int def) {
        return get(c).getInt(key, def);
    }

    static String str(Context c, String key, String def) {
        return get(c).getString(key, def);
    }

    private Prefs() {}
}
