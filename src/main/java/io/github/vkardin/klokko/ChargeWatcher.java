package io.github.vkardin.klokko;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/**
 * Waits quietly for "charging + screen off/locked" and then opens the standby screen over the
 * lock screen with a full-screen notification. Holds no wake locks and does no polling: it only
 * listens to system broadcasts.
 */
public class ChargeWatcher extends Service {
    static final String CH_IDLE = "watcher";
    static final String CH_LAUNCH = "launch";
    static final int ID_IDLE = 1, ID_LAUNCH = 2;
    static final String ACTION_UNPLUGGED = "io.github.vkardin.klokko.UNPLUGGED";

    private final Handler handler = new Handler(Looper.getMainLooper());

    static String mode(Context c) { return Prefs.str(c, Prefs.LAUNCH_MODE, "charging"); }

    static boolean enabled(Context c) { return !"off".equals(mode(c)); }

    static int level(Context c) {
        Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b == null) return 100;
        return Math.round(b.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100f / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)));
    }

    /** "While charging" mode with "only on a wireless charger" on. */
    static boolean wirelessOnly(Context c) {
        return "charging".equals(mode(c)) && Prefs.bool(c, Prefs.WIRELESS_ONLY, false);
    }

    /** Charging, but over a cable while only the wireless charger should open Klokko. */
    static boolean cableBlocked(Context c) {
        int p = plugged(c);
        return p != 0 && p != BatteryManager.BATTERY_PLUGGED_WIRELESS && wirelessOnly(c);
    }

    /** Whether the standby screen should open right now. */
    static boolean wanted(Context c) {
        if (charging(c)) return enabled(c) && !cableBlocked(c);
        return "always".equals(mode(c)) && level(c) >= Prefs.integer(c, Prefs.AOD_MIN_BATTERY, 20);
    }

    static void sync(Context c) {
        Intent i = new Intent(c, ChargeWatcher.class);
        if (!enabled(c)) {
            c.stopService(i);
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (RuntimeException ignored) {
            // not allowed right now (e.g. started from the background); the next app open retries
        }
    }

    static boolean charging(Context c) { return plugged(c) != 0; }

    /** BatteryManager.BATTERY_PLUGGED_* of the current power source, 0 on battery. */
    static int plugged(Context c) {
        Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return b == null ? 0 : b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
    }

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel idle = new NotificationChannel(CH_IDLE, c.getString(R.string.ch_watcher), NotificationManager.IMPORTANCE_MIN);
        idle.setShowBadge(false);
        nm.createNotificationChannel(idle);
        NotificationChannel launch = new NotificationChannel(CH_LAUNCH, c.getString(R.string.ch_launch), NotificationManager.IMPORTANCE_HIGH);
        launch.setSound(null, null);
        launch.enableVibration(false);
        launch.setShowBadge(false);
        nm.createNotificationChannel(launch);
    }

    @Override public void onCreate() {
        super.onCreate();
        if (!StandbyActivity.visible) NoctaListener.quiet(false);
        channels(this);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, SettingsActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CH_IDLE)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(getString(R.string.watcher_title))
                .setContentText(getString(R.string.watcher_text))
                .setContentIntent(open)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID_IDLE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(ID_IDLE, n);
        }
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(events, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(events, f);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!enabled(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        try { unregisterReceiver(events); } catch (RuntimeException ignored) {}
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private final BroadcastReceiver events = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            switch (a) {
                case Intent.ACTION_SCREEN_ON:
                case Intent.ACTION_USER_PRESENT:
                    // the user woke the phone before Klokko opened: cancel, do not fight the lock screen
                    handler.removeCallbacks(launchNow);
                    break;
                case Intent.ACTION_SCREEN_OFF:
                    // the user turned the screen off while looking at Klokko, or just closed it: respect it
                    if (StandbyActivity.visible) break;
                    if (android.os.SystemClock.elapsedRealtime() - StandbyActivity.stoppedAt < 2500) break;
                    if (android.os.SystemClock.elapsedRealtime() - lastLaunch < 3000) break;
                    if (wanted(c)) later(charging(c) ? 250 : 900);
                    break;
                case Intent.ACTION_POWER_CONNECTED: {
                    handler.removeCallbacks(forgetPlug);
                    // a short drop on the stand keeps the original "on charger since"
                    if (Prefs.get(c).getLong(Prefs.PLUG_AT, 0) == 0)
                        Prefs.get(c).edit().putLong(Prefs.PLUG_AT, System.currentTimeMillis()).apply();
                    PowerManager pm = getSystemService(PowerManager.class);
                    KeyguardManager km = getSystemService(KeyguardManager.class);
                    boolean off = pm != null && !pm.isInteractive();
                    boolean locked = km != null && km.isKeyguardLocked();
                    if ((off || locked) && enabled(c) && !StandbyActivity.visible) later(400);
                    break;
                }
                case Intent.ACTION_POWER_DISCONNECTED:
                    handler.removeCallbacks(launchNow);
                    handler.postDelayed(forgetPlug, StandbyActivity.UNPLUG_GRACE + 2000);
                    cancelLaunch(c);
                    sendBroadcast(new Intent(ACTION_UNPLUGGED).setPackage(getPackageName()));
                    break;
            }
        }
    };

    private final Runnable forgetPlug = () -> {
        if (!charging(this)) Prefs.get(this).edit().remove(Prefs.PLUG_AT).apply();
    };

    private final Runnable launchNow = this::launch;

    private void later(long ms) {
        handler.removeCallbacks(launchNow);
        handler.postDelayed(launchNow, ms);
    }

    /** A call is ringing or going on (phone or app), or another app's alarm is ringing: stay out of the way. */
    static boolean busy(Context c) {
        android.media.AudioManager am = c.getSystemService(android.media.AudioManager.class);
        int mode = am != null ? am.getMode() : android.media.AudioManager.MODE_NORMAL;
        if (mode == android.media.AudioManager.MODE_RINGTONE || mode == android.media.AudioManager.MODE_IN_CALL
                || mode == android.media.AudioManager.MODE_IN_COMMUNICATION || mode == 4 /* MODE_CALL_SCREENING */) return true;
        Hub h = Hub.get(c);
        return h.urgent != null || h.call != null;
    }

    private void launch() {
        if (!wanted(this) || StandbyActivity.visible || busy(this)) return;
        if (!charging(this) && Prefs.bool(this, Prefs.AOD_POCKET, true)) {
            // check the proximity sensor once, so it does not light up in a pocket
            final android.hardware.SensorManager sm = getSystemService(android.hardware.SensorManager.class);
            final android.hardware.Sensor prox = sm != null ? sm.getDefaultSensor(android.hardware.Sensor.TYPE_PROXIMITY) : null;
            if (prox != null) {
                final boolean[] done = {false};
                final android.hardware.SensorEventListener l = new android.hardware.SensorEventListener() {
                    @Override public void onSensorChanged(android.hardware.SensorEvent ev) {
                        if (done[0]) return;
                        done[0] = true;
                        sm.unregisterListener(this);
                        if (ev.values[0] >= Math.min(prox.getMaximumRange(), 3f)) post();
                    }
                    @Override public void onAccuracyChanged(android.hardware.Sensor s, int a) {}
                };
                sm.registerListener(l, prox, android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
                handler.postDelayed(() -> { if (!done[0]) { done[0] = true; sm.unregisterListener(l); } }, 1500);
                return;
            }
        }
        post();
    }

    private static long lastLaunch;

    private void post() {
        if (busy(this)) return;
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm != null && pm.isInteractive() && StandbyActivity.visible) return;
        lastLaunch = android.os.SystemClock.elapsedRealtime();
        Intent i = new Intent(this, StandbyActivity.class)
                .putExtra(StandbyActivity.EXTRA_AUTO, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        PendingIntent pi = PendingIntent.getActivity(this, 1, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, CH_LAUNCH)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.launch_text))
                .setCategory(Notification.CATEGORY_ALARM)
                .setFullScreenIntent(pi, true)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setTimeoutAfter(15_000)
                .build();
        try {
            getSystemService(NotificationManager.class).notify(ID_LAUNCH, n);
        } catch (RuntimeException ignored) {
        }
        // with "display over other apps" the screen can be opened directly
        if (android.provider.Settings.canDrawOverlays(this)) {
            try {
                startActivity(i);
            } catch (RuntimeException ignored) {
            }
        }
    }

    static void cancelLaunch(Context c) {
        try {
            c.getSystemService(NotificationManager.class).cancel(ID_LAUNCH);
        } catch (RuntimeException ignored) {}
    }

    /** Restarts the watcher after a reboot or an app update. */
    public static class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            sync(c);
            UpdateJob.schedule(c);
            if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) Updater.updated(c);
        }
    }
}
