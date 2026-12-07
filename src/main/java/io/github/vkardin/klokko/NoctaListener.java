package io.github.vkardin.klokko;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Gives the app recent notifications and access to now-playing sessions. */
public class NoctaListener extends NotificationListenerService {

    static boolean isEnabled(Context c) {
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
            try {
                if (nm != null) return nm.isNotificationListenerAccessGranted(new ComponentName(c, NoctaListener.class));
            } catch (RuntimeException ignored) {}
        }
        String flat = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        if (flat == null) return false;
        ComponentName me = new ComponentName(c, NoctaListener.class);
        for (String s : flat.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(s);
            if (me.equals(cn)) return true;
        }
        return false;
    }

    @Override public void onListenerConnected() {
        instance = this;
        // restore Do not disturb if the app was closed while it was on
        if (!StandbyActivity.visible && Prefs.bool(this, "quiet_set", false)) quiet(false);
        Hub hub = Hub.get(this);
        hub.listenerConnected = true;
        hub.media.retry();
        refresh();
    }

    @Override public void onListenerDisconnected() {
        instance = null;
        Hub hub = Hub.get(this);
        hub.listenerConnected = false;
        hub.notifs.clear();
        hub.changed();
    }

    static NoctaListener instance;
    private static boolean quietSet;

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        refresh();
        Hub hub = Hub.get(this);
        for (Hub.NotifItem it : hub.notifs) {
            if (it.key.equals(sbn.getKey())) {
                // ignore silent updates of the same message
                if (hub.banner != null && it.key.equals(hub.banner.key) && it.text.equals(hub.banner.text)) break;
                hub.banner = it;
                hub.bannerAt = android.os.SystemClock.uptimeMillis();
                if (quietSet && Prefs.bool(this, Prefs.VIBRATE, true)) buzz();
                hub.changed();
                break;
            }
        }
    }

    /** Short buzz instead of the one Do not disturb swallowed; skipped when the ringer is on silent. */
    private void buzz() {
        try {
            android.media.AudioManager am = getSystemService(android.media.AudioManager.class);
            if (am != null && am.getRingerMode() == android.media.AudioManager.RINGER_MODE_SILENT) return;
            android.os.Vibrator v = getSystemService(android.os.Vibrator.class);
            if (v == null || !v.hasVibrator()) return;
            v.vibrate(android.os.VibrationEffect.createWaveform(new long[]{0, 60, 90, 60}, -1));
        } catch (RuntimeException ignored) {
        }
    }

    static void dismiss(String key) {
        NoctaListener l = instance;
        if (l == null) return;
        try { l.cancelNotification(key); } catch (RuntimeException ignored) {}
    }

    /** Sends a text through the app's own reply action. */
    static boolean reply(android.content.Context c, Hub.NotifItem it, String text) {
        if (it.reply == null) return false;
        try {
            android.app.RemoteInput[] ri = it.reply.getRemoteInputs();
            android.content.Intent i = new android.content.Intent();
            android.os.Bundle b = new android.os.Bundle();
            for (android.app.RemoteInput r : ri) b.putCharSequence(r.getResultKey(), text);
            android.app.RemoteInput.addResultsToIntent(ri, i, b);
            it.reply.actionIntent.send(c, 0, i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Quiet mode while Klokko is on screen, so system pop-ups do not cover it. Restored on exit. */
    static void quiet(boolean on) {
        NoctaListener l = instance;
        if (l == null) return;
        try {
            if (on) {
                if (l.getCurrentInterruptionFilter() == INTERRUPTION_FILTER_ALL) {
                    l.requestInterruptionFilter(INTERRUPTION_FILTER_PRIORITY);
                    quietSet = true;
                    Prefs.get(l).edit().putBoolean("quiet_set", true).apply();
                }
            } else if (quietSet || Prefs.bool(l, "quiet_set", false)) {
                // only undo what Klokko itself turned on
                if (l.getCurrentInterruptionFilter() == INTERRUPTION_FILTER_PRIORITY) l.requestInterruptionFilter(INTERRUPTION_FILTER_ALL);
                quietSet = false;
                Prefs.get(l).edit().putBoolean("quiet_set", false).apply();
            }
        } catch (RuntimeException ignored) {
        }
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) { refresh(); }

    private void refresh() {
        StatusBarNotification[] all;
        try {
            all = getActiveNotifications();
        } catch (RuntimeException e) {
            return;
        }
        if (all == null) return;
        List<Hub.NotifItem> out = new ArrayList<>();
        List<Hub.Delivery> deliveries = new ArrayList<>();
        List<android.media.session.MediaSession.Token> tokens = new ArrayList<>();
        PackageManager pm = getPackageManager();
        boolean anyLive = Prefs.bool(this, Prefs.DELIVERY_ANY, false);
        for (StatusBarNotification s : all) {
            Notification n = s.getNotification();
            if (n.extras != null) {
                Object tok = n.extras.getParcelable(Notification.EXTRA_MEDIA_SESSION);
                if (tok instanceof android.media.session.MediaSession.Token) tokens.add((android.media.session.MediaSession.Token) tok);
                Hub.Delivery d = Hub.Delivery.from(this, s, anyLive);
                if (d != null) deliveries.add(d);
            }
            if (s.isOngoing() || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
            if (getPackageName().equals(s.getPackageName())) continue;
            if (Notification.CATEGORY_TRANSPORT.equals(n.category)) continue;
            Bundle x = n.extras;
            if (x == null) continue;
            if (x.containsKey(Notification.EXTRA_MEDIA_SESSION)) continue;
            CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence text = x.getCharSequence(Notification.EXTRA_TEXT);
            if (title == null && text == null) continue;
            Hub.NotifItem it = new Hub.NotifItem();
            it.key = s.getKey();
            it.pkg = s.getPackageName();
            it.title = title == null ? "" : title.toString();
            it.text = text == null ? "" : text.toString().replace('\n', ' ');
            it.when = n.when != 0 ? n.when : s.getPostTime();
            it.color = n.color;
            it.open = n.contentIntent;
            if (n.actions != null) {
                for (Notification.Action a : n.actions) {
                    android.app.RemoteInput[] ri = a.getRemoteInputs();
                    if (ri != null && ri.length > 0 && ri[0].getAllowFreeFormInput()) { it.reply = a; break; }
                }
            }
            try {
                android.graphics.drawable.Icon si = n.getSmallIcon();
                if (si != null) {
                    android.graphics.drawable.Drawable d = si.loadDrawable(this);
                    if (d != null) it.small = d.mutate();
                }
            } catch (RuntimeException ignored) {
            }
            try {
                ApplicationInfo ai = pm.getApplicationInfo(s.getPackageName(), 0);
                it.app = pm.getApplicationLabel(ai).toString();
                it.icon = pm.getApplicationIcon(ai);
            } catch (Exception e) {
                it.app = s.getPackageName();
            }
            out.add(it);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.when, a.when));
        Hub hub = Hub.get(this);
        hub.notifs.clear();
        hub.notifs.addAll(out);
        Collections.sort(deliveries, (a, b) -> Long.compare(b.when, a.when));
        hub.setDeliveries(deliveries);
        hub.media.fromTokens(tokens);
        hub.changed();
    }
}
