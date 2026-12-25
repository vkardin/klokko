package io.github.vkardin.klokko;

import android.content.Intent;
import android.os.Build;
import android.service.dreams.DreamService;

/** System screen saver: starts by itself while the phone is charging (Settings → Screen saver). */
public class NoctaDream extends DreamService implements StandbyRoot.Host {
    /** The clock is on the screen now. */
    static volatile boolean active;
    private StandbyRoot root;

    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        // "only on a wireless charger": a cable does not count, let the phone sleep as usual
        if (ChargeWatcher.cableBlocked(this)) {
            finish();
            return;
        }
        setInteractive(true);
        setFullscreen(true);
        root = new StandbyRoot(this);
        root.setHost(this);
        setContentView(root);
        // rotate with the phone even where the lock screen itself stays upright
        android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
        String o = Prefs.str(this, Prefs.ORIENTATION, "auto");
        if (Build.VERSION.SDK_INT >= 30) {
            lp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            getWindow().setDecorFitsSystemWindows(false);
            android.view.WindowInsetsController ic = getWindow().getInsetsController();
            if (ic != null) {
                ic.hide(android.view.WindowInsets.Type.systemBars());
                ic.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
        lp.screenOrientation = "landscape".equals(o) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : "portrait".equals(o) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                : "system".equals(o) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR;
        getWindow().setAttributes(lp);
    }

    @Override public void onDreamingStarted() {
        super.onDreamingStarted();
        active = true;
        if (root == null) return;
        if (Prefs.bool(this, Prefs.QUIET, true)) NoctaListener.quiet(true);
        if (root != null) root.resume();
    }

    @Override public void onDreamingStopped() {
        active = false;
        NoctaListener.quiet(false);
        if (root != null) root.pause();
        super.onDreamingStopped();
    }

    @Override public void onNight(boolean night, float dim) {
        setScreenBright(!night);
    }

    @Override public boolean reply(Hub.NotifItem it) { return false; }

    @Override public void onSunrise(float level) {
        if (level > 0) setScreenBright(true);
    }

    @Override public void onUrgent(boolean on) {
        if (on) setScreenBright(true);
    }

    @Override public void openSettings() {
        Intent i = new Intent(this, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        exit();
    }

    @Override public void exit() {
        if (Build.VERSION.SDK_INT >= 29) wakeUp();
        else finish();
    }
}
