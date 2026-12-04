package io.github.vkardin.klokko;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

/** One-time import of settings from the previous build of the app (same signing key). */
final class Migration {
    static final String OLD_PACKAGE = "io.github.vkardin.nocta";
    static final Uri SOURCE = Uri.parse("content://io.github.vkardin.nocta.export/prefs");
    private static final String DONE = "migrated_v1";

    /** Returns the number of imported settings, 0 if nothing was there, -1 if already done. */
    static int run(Context c) {
        SharedPreferences prefs = Prefs.get(c);
        if (prefs.getBoolean(DONE, false)) return -1;
        int n = 0;
        try (Cursor cur = c.getContentResolver().query(SOURCE, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                JSONObject all = new JSONObject(cur.getString(0));
                SharedPreferences.Editor ed = prefs.edit();
                Iterator<String> keys = all.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    // photo access does not move between apps; transient flags are left behind
                    if (k.equals(Prefs.PHOTOS) || k.equals("quiet_set") || k.equals(Prefs.PLUG_AT)) continue;
                    JSONObject v = all.getJSONObject(k);
                    switch (v.getString("t")) {
                        case "b": ed.putBoolean(k, v.getBoolean("v")); break;
                        case "i": ed.putInt(k, v.getInt("v")); break;
                        case "l": ed.putLong(k, v.getLong("v")); break;
                        case "f": ed.putFloat(k, (float) v.getDouble("v")); break;
                        case "s": ed.putString(k, v.getString("v")); break;
                        case "set": {
                            Set<String> set = new HashSet<>();
                            JSONArray a = v.getJSONArray("v");
                            for (int i = 0; i < a.length(); i++) set.add(a.getString(i));
                            ed.putStringSet(k, set);
                            break;
                        }
                        default: continue;
                    }
                    n++;
                }
                ed.apply();
            }
        } catch (Exception ignored) {
            // the old app is not installed or does not have the bridge yet
        }
        prefs.edit().putBoolean(DONE, true).apply();
        return n;
    }

    static boolean oldInstalled(Context c) {
        try {
            c.getPackageManager().getPackageInfo(OLD_PACKAGE, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private Migration() {}
}
