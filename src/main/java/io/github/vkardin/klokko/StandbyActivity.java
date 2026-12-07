package io.github.vkardin.klokko;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/** Full-screen standby, opened manually, from the tile or from settings. */
public class StandbyActivity extends Activity implements StandbyRoot.Host {
    static final String EXTRA_AUTO = "auto";
    static boolean visible;
    static long stoppedAt;
    private StandbyRoot root;
    private boolean aod, timedOut;
    private android.hardware.SensorManager sensors;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Stands often drop power for a moment at 100 %: wait a bit before treating it as "taken off". */
    static final long UNPLUG_GRACE = 10_000;

    private final Runnable reallyUnplugged = () -> {
        if (ChargeWatcher.charging(this)) return;
        if ("always".equals(ChargeWatcher.mode(this)) && Prefs.bool(this, Prefs.AOD_KEEP_UNPLUG, true)) { updateAod(); return; }
        if (Prefs.bool(this, Prefs.CLOSE_UNPLUG, true)) finish();
        else updateAod();
    };

    private final android.content.BroadcastReceiver unplugged = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) {
            if (Intent.ACTION_POWER_CONNECTED.equals(i.getAction())) {
                handler.removeCallbacks(reallyUnplugged);
                updateAod();
                return;
            }
            handler.removeCallbacks(reallyUnplugged);
            handler.postDelayed(reallyUnplugged, UNPLUG_GRACE);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        wake(getIntent());
        ChargeWatcher.cancelLaunch(this);
        android.content.IntentFilter f = new android.content.IntentFilter(ChargeWatcher.ACTION_UNPLUGGED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unplugged, f, android.content.Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(unplugged, f);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            getWindow().setAttributes(lp);
        }
        root = new StandbyRoot(this);
        root.setHost(this);
        setContentView(root);
        hideBars();
        applyOrientation();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (root != null && root.leaveEditor()) return;
        super.onBackPressed();
    }

    @SuppressWarnings("deprecation")
    private void hideBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @SuppressWarnings("deprecation")
    private void wake(Intent i) {
        if (i == null || !i.getBooleanExtra(EXTRA_AUTO, false)) return;
        if (Build.VERSION.SDK_INT >= 27) setTurnScreenOn(true);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        wake(i);
        ChargeWatcher.cancelLaunch(this);
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
    }

    @Override protected void onStop() {
        visible = false;
        stoppedAt = android.os.SystemClock.elapsedRealtime();
        super.onStop();
    }

    @Override protected void onDestroy() {
        try { unregisterReceiver(unplugged); } catch (RuntimeException ignored) {}
        super.onDestroy();
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) hideBars();
    }

    @Override protected void onResume() {
        super.onResume();
        root.resume();
        updateAod();
        startProximity();
        if (Prefs.bool(this, Prefs.QUIET, true)) NoctaListener.quiet(true);
        Updater.check(this, false, true);
    }

    @Override protected void onPause() {
        NoctaListener.quiet(false);
        root.pause();
        stopProximity();
        handler.removeCallbacksAndMessages(null);
        super.onPause();
    }

    private void applyOrientation() {
        String o = Prefs.str(this, Prefs.ORIENTATION, "auto");
        setRequestedOrientation("landscape".equals(o) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : "portrait".equals(o) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                : "system".equals(o) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR);
    }

    /** On battery: dim style and an optional time limit, like an always-on display. */
    private void updateAod() {
        aod = !ChargeWatcher.charging(this);
        root.setForceNight(aod && Prefs.bool(this, Prefs.AOD_ECO, true));
        handler.removeCallbacks(timeout);
        timedOut = false;
        setSleeping(false);
        int min = Prefs.integer(this, Prefs.AOD_TIMEOUT, 30);
        if (aod && min > 0) handler.postDelayed(timeout, min * 60_000L);
    }

    private final Runnable timeout = () -> { timedOut = true; setSleeping(true); };

    private boolean sleeping;

    private void setSleeping(boolean s) {
        sleeping = s;
        root.setSleeping(s);
        if (s) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        if (s) lp.screenBrightness = 0.004f;
        getWindow().setAttributes(lp);
        if (!s) root.setForceNight(aod && Prefs.bool(this, Prefs.AOD_ECO, true));
    }

    private void startProximity() {
        if (!Prefs.bool(this, Prefs.AOD_POCKET, true)) return;
        sensors = (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
        android.hardware.Sensor p = sensors != null ? sensors.getDefaultSensor(android.hardware.Sensor.TYPE_PROXIMITY) : null;
        if (p != null) sensors.registerListener(proximity, p, android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
    }

    private void stopProximity() {
        if (sensors != null) sensors.unregisterListener(proximity);
        sensors = null;
    }

    private final android.hardware.SensorEventListener proximity = new android.hardware.SensorEventListener() {
        @Override public void onSensorChanged(android.hardware.SensorEvent ev) {
            float max = Math.min(ev.sensor.getMaximumRange(), 3f);
            boolean near = ev.values[0] < max;
            if (!aod) return;
            if (near) setSleeping(true);
            else if (!timedOut) setSleeping(false);
        }
        @Override public void onAccuracyChanged(android.hardware.Sensor s, int a) {}
    };

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (sleeping) {
            if (ev.getActionMasked() == android.view.MotionEvent.ACTION_UP) updateAod();
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override public void onNight(boolean night, float dim) {
        if (sleeping || sunriseOn) return;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = night ? Math.max(0.01f, 0.12f * (1 - dim)) : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
    }

    private boolean sunriseOn;

    @Override public void onSunrise(float level) {
        sunriseOn = level > 0;
        if (sleeping) return;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        if (level > 0) lp.screenBrightness = Math.max(0.01f, Math.min(1f, 0.02f + level * 0.7f));
        else lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
    }

    @Override public boolean reply(Hub.NotifItem it) {
        if (it.reply == null) return false;
        Ui ui = new Ui(this, Palette.build(this, false, false).a1);
        android.widget.LinearLayout box = ui.column();
        box.setPadding(ui.px(20), ui.px(8), ui.px(20), 0);
        android.widget.TextView who = ui.text(it.title, 15, Fonts.TEXT_BOLD, Ui.TEXT);
        box.addView(who);
        android.widget.TextView what = ui.text(it.text, 13, Fonts.TEXT, Ui.TEXT_DIM);
        what.setMaxLines(3);
        what.setPadding(0, ui.px(2), 0, ui.px(10));
        box.addView(what);
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setHint(R.string.reply_hint);
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.TEXT_DIM);
        box.addView(input);
        Ui.Flow chips = ui.flow();
        chips.setPadding(0, ui.px(10), 0, ui.px(6));
        box.addView(chips);
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setView(box)
                .setPositiveButton(R.string.send, (d, w) -> send(it, input.getText().toString()))
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        for (int res : new int[]{R.string.q_call_back, R.string.q_soon, R.string.q_ok, R.string.q_busy}) {
            final String q = getString(res);
            chips.addView(ui.chip(q, false, v -> { send(it, q); dlg.dismiss(); }));
        }
        dlg.show();
        input.requestFocus();
        return true;
    }

    private void send(Hub.NotifItem it, String text) {
        if (text == null || text.trim().isEmpty()) return;
        boolean ok = NoctaListener.reply(this, it, text.trim());
        android.widget.Toast.makeText(this, ok ? R.string.sent : R.string.not_sent, android.widget.Toast.LENGTH_SHORT).show();
    }

    @Override public void onUrgent(boolean on) {
        // a ringing call or alarm lights the screen back up from the pocket/timeout state
        if (on && sleeping) updateAod();
    }

    @Override public void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    @Override public void exit() {
        finish();
    }
}
