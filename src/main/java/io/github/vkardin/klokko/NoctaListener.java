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
        else if (!StandbyActivity.visible) try { restorePolicy(this); } catch (RuntimeException ignored) {}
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
        // nothing can tell us any more when these end, so they must not hang on screen
        hub.urgent = null;
        hub.call = null;
        if (hub.banner != null && hub.banner.page == null) { hub.banner = null; hub.bannerAt = 0; }
        recheck.removeCallbacksAndMessages(null);
        hub.changed();
    }

    static NoctaListener instance;
    private static boolean quietSet;

    /** Re-reads the list while a call or alarm is shown, so a stale one does not stay on screen. */
    private final android.os.Handler recheck = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable recheckRun = this::refresh;

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        Hub hub = Hub.get(this);
        String before = null;
        for (Hub.NotifItem it : hub.notifs) if (it.key.equals(sbn.getKey())) { before = it.title + "\u0000" + it.text; break; }
        refresh();
        Notification n = sbn.getNotification();
        // an update of something already shown: only a real change of text, and not one the app marked as quiet
        if (before != null && ((n.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0)) return;
        // silent and minimised notifications go to the strip but do not pop up
        if (importance(sbn.getKey()) < android.app.NotificationManager.IMPORTANCE_DEFAULT) return;
        // re-posted old notifications (app restart, sync) are not news
        if (System.currentTimeMillis() - sbn.getPostTime() > 2 * 60_000L) return;
        for (Hub.NotifItem it : hub.notifs) {
            if (it.key.equals(sbn.getKey())) {
                if (before != null && before.equals(it.title + "\u0000" + it.text)) break;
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

    /**
     * Quiet mode while Klokko is on screen, so system pop-ups do not cover it. Restored on exit.
     * Calls from anyone, repeat callers and alarms always get through: the priority rules are widened
     * for that time and put back afterwards. Without access to them quiet mode is not used at all,
     * because a missed call is worse than a pop-up.
     */
    static void quiet(boolean on) {
        NoctaListener l = instance;
        if (l == null) return;
        try {
            if (on) {
                if (l.getCurrentInterruptionFilter() == INTERRUPTION_FILTER_ALL && openForCalls(l)) {
                    l.requestInterruptionFilter(INTERRUPTION_FILTER_PRIORITY);
                    quietSet = true;
                    Prefs.get(l).edit().putBoolean("quiet_set", true).apply();
                }
            } else if (quietSet || Prefs.bool(l, "quiet_set", false)) {
                // only undo what Klokko itself turned on
                if (l.getCurrentInterruptionFilter() == INTERRUPTION_FILTER_PRIORITY) l.requestInterruptionFilter(INTERRUPTION_FILTER_ALL);
                quietSet = false;
                Prefs.get(l).edit().putBoolean("quiet_set", false).apply();
                restorePolicy(l);
            }
        } catch (RuntimeException ignored) {
        }
    }

    /** Lets every call, repeat callers and alarms through priority mode; saves the user's rules first. */
    private static boolean openForCalls(Context c) {
        android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
        if (nm == null || !nm.isNotificationPolicyAccessGranted()) return false;
        android.app.NotificationManager.Policy old = nm.getNotificationPolicy();
        if (old == null) return false;
        int need = android.app.NotificationManager.Policy.PRIORITY_CATEGORY_CALLS
                | android.app.NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS
                | android.app.NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS;
        if ((old.priorityCategories & need) == need
                && old.priorityCallSenders == android.app.NotificationManager.Policy.PRIORITY_SENDERS_ANY) return true;
        android.content.SharedPreferences.Editor e = Prefs.get(c).edit()
                .putBoolean("dnd_saved", true)
                .putInt("dnd_cats", old.priorityCategories)
                .putInt("dnd_calls", old.priorityCallSenders)
                .putInt("dnd_msgs", old.priorityMessageSenders)
                .putInt("dnd_fx", old.suppressedVisualEffects);
        if (android.os.Build.VERSION.SDK_INT >= 30) e.putInt("dnd_conv", old.priorityConversationSenders);
        e.commit();
        nm.setNotificationPolicy(policy(old.priorityCategories | need, android.app.NotificationManager.Policy.PRIORITY_SENDERS_ANY,
                old.priorityMessageSenders, old.suppressedVisualEffects,
                android.os.Build.VERSION.SDK_INT >= 30 ? old.priorityConversationSenders : 0));
        return true;
    }

    private static void restorePolicy(Context c) {
        android.content.SharedPreferences p = Prefs.get(c);
        if (!p.getBoolean("dnd_saved", false)) return;
        android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
        if (nm == null || !nm.isNotificationPolicyAccessGranted()) return;
        nm.setNotificationPolicy(policy(p.getInt("dnd_cats", 0), p.getInt("dnd_calls", 0), p.getInt("dnd_msgs", 0),
                p.getInt("dnd_fx", 0), p.getInt("dnd_conv", 0)));
        p.edit().putBoolean("dnd_saved", false).apply();
    }

    private static android.app.NotificationManager.Policy policy(int cats, int calls, int msgs, int fx, int conv) {
        if (android.os.Build.VERSION.SDK_INT >= 30) return new android.app.NotificationManager.Policy(cats, calls, msgs, fx, conv);
        return new android.app.NotificationManager.Policy(cats, calls, msgs, fx);
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) { refresh(); }

    private int importance(String key) {
        try {
            RankingMap rm = getCurrentRanking();
            Ranking r = new Ranking();
            if (rm != null && rm.getRanking(key, r)) return r.getImportance();
        } catch (RuntimeException ignored) {}
        return android.app.NotificationManager.IMPORTANCE_DEFAULT;
    }

    static int audioMode(Context c) {
        android.media.AudioManager am = c.getSystemService(android.media.AudioManager.class);
        return am != null ? am.getMode() : android.media.AudioManager.MODE_NORMAL;
    }

    /**
     * 1 = incoming call, 2 = ringing alarm or timer, 3 = call in progress, 0 = anything else.
     * Messengers often leave their call notification behind (with its full-screen intent) after the
     * call, so anything that does not say exactly what it is must agree with the phone's audio mode.
     */
    @SuppressWarnings("deprecation")
    static int urgentKind(Notification n, long postTime, int mode) {
        Bundle x = n.extras;
        long age = System.currentTimeMillis() - postTime;
        boolean ringing = mode == android.media.AudioManager.MODE_RINGTONE || mode == 4 /* MODE_CALL_SCREENING */;
        boolean talking = mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_IN_COMMUNICATION;
        boolean ongoing = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0;
        if (Notification.CATEGORY_CALL.equals(n.category)) {
            int type = x != null ? x.getInt("android.callType", 0) : 0;   // Notification.CallStyle: 1 incoming, 2 ongoing, 3 screening
            // no phone rings for minutes: an old "incoming" card is left over
            if (type == 1 || type == 3) return ringing || age < 3 * 60_000L ? 1 : talking && ongoing ? 3 : 0;
            if (type == 2) return talking || age < 15_000L ? 3 : 0;
            if (n.fullScreenIntent != null && (ringing || (!talking && age < 60_000L))) return 1;
            return ongoing && talking ? 3 : 0;
        }
        if (Notification.CATEGORY_ALARM.equals(n.category) && n.fullScreenIntent != null && ongoing
                && !(x != null && x.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false))   // a timer still counting
                && age < 20 * 60_000L) return 2;
        return 0;
    }

    @SuppressWarnings("deprecation")
    private Hub.Urgent urgent(StatusBarNotification s, int kind) {
        Notification n = s.getNotification();
        Bundle x = n.extras != null ? n.extras : new Bundle();
        Hub.Urgent u = new Hub.Urgent();
        u.kind = kind;
        u.key = s.getKey();
        u.pkg = s.getPackageName();
        u.when = n.when != 0 ? n.when : s.getPostTime();
        CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = x.getCharSequence(Notification.EXTRA_TEXT);
        Object person = x.getParcelable("android.callPerson");
        if (person instanceof android.app.Person && ((android.app.Person) person).getName() != null) {
            title = ((android.app.Person) person).getName();
            android.graphics.drawable.Icon pi = ((android.app.Person) person).getIcon();
            if (pi != null) try { u.avatar = pi.loadDrawable(this); } catch (RuntimeException ignored) {}
        }
        if (u.avatar == null && n.getLargeIcon() != null) {
            try { u.avatar = n.getLargeIcon().loadDrawable(this); } catch (RuntimeException ignored) {}
        }
        u.title = title == null ? "" : title.toString();
        u.text = text == null ? "" : text.toString().replace('\n', ' ');
        try {
            PackageManager pm = getPackageManager();
            u.app = pm.getApplicationLabel(pm.getApplicationInfo(u.pkg, 0)).toString();
        } catch (Exception e) {
            u.app = u.pkg;
        }
        u.open = n.fullScreenIntent != null && kind != Hub.Urgent.CALL ? n.fullScreenIntent : n.contentIntent;
        if (kind == Hub.Urgent.CALL && n.fullScreenIntent != null) u.open = n.fullScreenIntent;
        if (kind == Hub.Urgent.CALL) {
            Object yes = x.getParcelable("android.answerIntent");
            Object no = x.getParcelable("android.declineIntent");
            if (no == null) no = x.getParcelable("android.hangUpIntent");
            if (yes instanceof android.app.PendingIntent) u.yes = (android.app.PendingIntent) yes;
            if (no instanceof android.app.PendingIntent) u.no = (android.app.PendingIntent) no;
        }
        Notification.Action[] acts = n.actions;
        if (acts != null && acts.length > 0) {
            if (kind == Hub.Urgent.CALL) {
                // CallStyle puts decline (or hang up) first and answer last
                if (u.no == null) u.no = acts[0].actionIntent;
                if (u.yes == null && acts.length > 1) u.yes = acts[acts.length - 1].actionIntent;
            } else {
                u.no = acts[0].actionIntent;
                u.noLabel = acts[0].title == null ? null : acts[0].title.toString();
                if (acts.length > 1) {
                    u.yes = acts[1].actionIntent;
                    u.yesLabel = acts[1].title == null ? null : acts[1].title.toString();
                }
            }
        }
        return u;
    }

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
        Hub.Urgent urgent = null, call = null;
        PackageManager pm = getPackageManager();
        boolean anyLive = Prefs.bool(this, Prefs.DELIVERY_ANY, false);
        int mode = audioMode(this);
        for (StatusBarNotification s : all) {
            Notification n = s.getNotification();
            if (n.extras != null) {
                Object tok = n.extras.getParcelable(Notification.EXTRA_MEDIA_SESSION);
                if (tok instanceof android.media.session.MediaSession.Token) tokens.add((android.media.session.MediaSession.Token) tok);
                Hub.Delivery d = Hub.Delivery.from(this, s, anyLive);
                if (d != null) deliveries.add(d);
            }
            if (!getPackageName().equals(s.getPackageName())) {
                int kind = urgentKind(n, s.getPostTime(), mode);
                if (kind == 1 && urgent == null) urgent = urgent(s, Hub.Urgent.CALL);
                else if (kind == 2 && urgent == null) urgent = urgent(s, Hub.Urgent.ALARM);
                else if (kind == 3 && call == null) call = urgent(s, Hub.Urgent.CALL);
            }
            if (s.isOngoing() || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
            if (getPackageName().equals(s.getPackageName())) continue;
            if (Notification.CATEGORY_TRANSPORT.equals(n.category)) continue;
            Bundle x = n.extras;
            if (x == null) continue;
            if (x.containsKey(Notification.EXTRA_MEDIA_SESSION)) continue;
            if (importance(s.getKey()) <= android.app.NotificationManager.IMPORTANCE_MIN) continue;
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
        // a trip being navigated comes first, then the newest order
        Collections.sort(deliveries, (a, b) -> {
            boolean na = a.kind == Hub.Delivery.NAVIGATION, nb = b.kind == Hub.Delivery.NAVIGATION;
            if (na != nb) return na ? -1 : 1;
            return Long.compare(b.when, a.when);
        });
        hub.setDeliveries(deliveries);
        if (urgent != null && hub.urgent != null && urgent.key.equals(hub.urgent.key)) urgent.seenAt = hub.urgent.seenAt;
        else if (urgent != null) urgent.seenAt = android.os.SystemClock.uptimeMillis();
        hub.urgent = urgent;
        hub.call = urgent != null && urgent.kind == Hub.Urgent.CALL ? null : call;
        // the banner goes as soon as its notification is read, swiped or answered elsewhere
        if (hub.banner != null && hub.banner.page == null) {
            boolean still = false;
            for (Hub.NotifItem it : out) if (it.key.equals(hub.banner.key)) { still = true; break; }
            if (!still) { hub.banner = null; hub.bannerAt = 0; }
        }
        hub.media.fromTokens(tokens);
        recheck.removeCallbacks(recheckRun);
        if (hub.urgent != null || hub.call != null) recheck.postDelayed(recheckRun, 3000);
        hub.changed();
    }
}
