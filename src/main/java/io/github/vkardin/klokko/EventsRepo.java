package io.github.vkardin.klokko;

import android.Manifest;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.CalendarContract;

import java.util.ArrayList;
import java.util.List;

/** Upcoming calendar events for the next two days. */
final class EventsRepo {
    static final class Event {
        String title;
        long begin, end;
        boolean allDay;
        int color;
    }

    private final Hub hub;
    private long loadedAt;
    private boolean loading;
    final List<Event> items = new ArrayList<>();

    EventsRepo(Hub hub) { this.hub = hub; }

    boolean allowed() {
        return hub.ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    Event next() {
        long now = System.currentTimeMillis();
        for (Event e : items) {
            if (!e.allDay && e.end > now) return e;
        }
        return null;
    }

    void refresh(boolean force) {
        if (!allowed() || loading) return;
        long t = SystemClock.elapsedRealtime();
        if (!force && loadedAt != 0 && t - loadedAt < 10 * 60_000L) return;
        loading = true;
        loadedAt = t;
        hub.io.execute(() -> {
            final List<Event> out = new ArrayList<>();
            long now = System.currentTimeMillis();
            Uri.Builder b = CalendarContract.Instances.CONTENT_URI.buildUpon();
            ContentUris.appendId(b, now - 12 * 3600_000L);
            ContentUris.appendId(b, now + 48 * 3600_000L);
            String[] proj = {
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY,
                    CalendarContract.Instances.DISPLAY_COLOR,
                    CalendarContract.Instances.SELF_ATTENDEE_STATUS};
            try (Cursor c = hub.ctx.getContentResolver().query(b.build(), proj, null, null,
                    CalendarContract.Instances.BEGIN + " ASC")) {
                if (c != null) {
                    while (c.moveToNext()) {
                        if (c.getInt(5) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue;
                        Event e = new Event();
                        e.title = c.getString(0);
                        e.begin = c.getLong(1);
                        e.end = c.getLong(2);
                        e.allDay = c.getInt(3) == 1;
                        e.color = c.getInt(4) | 0xFF000000;
                        if (e.end < now) continue;
                        if (e.title == null || e.title.trim().isEmpty()) e.title = "—";
                        out.add(e);
                    }
                }
            } catch (RuntimeException ignored) {
            }
            hub.main.post(() -> {
                items.clear();
                items.addAll(out);
                loading = false;
                hub.changed();
            });
        });
    }
}
