package io.github.vkardin.nocta;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Map;
import java.util.Set;

/** Hands the old settings to the new app. Readable only by apps signed with the same key. */
public class ExportProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) {
        MatrixCursor c = new MatrixCursor(new String[]{"json"});
        try {
            Map<String, ?> all = getContext().getSharedPreferences("nocta", Context.MODE_PRIVATE).getAll();
            JSONObject out = new JSONObject();
            for (Map.Entry<String, ?> e : all.entrySet()) {
                Object v = e.getValue();
                JSONObject item = new JSONObject();
                if (v instanceof Boolean) item.put("t", "b");
                else if (v instanceof Integer) item.put("t", "i");
                else if (v instanceof Long) item.put("t", "l");
                else if (v instanceof Float) item.put("t", "f");
                else if (v instanceof String) item.put("t", "s");
                else if (v instanceof Set) {
                    item.put("t", "set");
                    JSONArray arr = new JSONArray();
                    for (Object x : (Set<?>) v) arr.put(String.valueOf(x));
                    item.put("v", arr);
                    out.put(e.getKey(), item);
                    continue;
                } else continue;
                item.put("v", v);
                out.put(e.getKey(), item);
            }
            c.addRow(new Object[]{out.toString()});
        } catch (Exception ignored) {
        }
        return c;
    }

    @Override public String getType(Uri uri) { return "application/json"; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
