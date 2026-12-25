package io.github.vkardin.klokko;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Settings with live previews. Everything applies immediately. */
public class SettingsActivity extends Activity {
    private Ui ui;
    private LinearLayout list;
    private ScrollView scroll;
    private StandbyRoot hero;
    private Env previewEnv;
    private final List<Face> clockPreviews = Clocks.all();
    private String category;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setClipToPadding(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipToPadding(false);
        list.setClipChildren(false);
        scroll.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            int top = 0, bottom = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars());
                top = i.top;
                bottom = i.bottom;
            }
            v.setPadding(0, top, 0, bottom);
            return in;
        });
    }

    private boolean migrationChecked;

    @Override protected void onResume() {
        super.onResume();
        if (!migrationChecked) {
            migrationChecked = true;
            int n = Migration.run(this);
            if (n > 0) {
                Toast.makeText(this, getString(R.string.migrated, n), Toast.LENGTH_LONG).show();
                if (Migration.oldInstalled(this)) {
                    new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setTitle(R.string.migrated_title)
                            .setMessage(R.string.migrated_text)
                            .setPositiveButton(R.string.remove_old, (d, w) -> {
                                try {
                                    startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + Migration.OLD_PACKAGE)));
                                } catch (RuntimeException ignored) {}
                            })
                            .setNegativeButton(R.string.later, null).show();
                }
            }
        }
        ChargeWatcher.sync(this);
        UpdateJob.schedule(this);
        resumed = true;
        Prefs.get(this).registerOnSharedPreferenceChangeListener(prefWatch);
        Updater.listen(updListener);
        Updater.resumeConfirm(this);
        if (installAfterPermission) {
            installAfterPermission = false;
            if (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls()) startUpdate();
        }
        Updater.check(this, false, false);
        int y = scroll.getScrollY();
        build();
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    @Override protected void onPause() {
        resumed = false;
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(prefWatch);
        Updater.unlisten(updListener);
        super.onPause();
    }

    private int accent() {
        return Palette.build(this, false, false).a1;
    }

    private void build() {
        list.removeAllViews();
        updBox = null;
        ui = new Ui(this, accent());
        scroll.setBackgroundColor(Ui.BG);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        previewEnv = new Env(this);
        previewEnv.hub = Hub.get(this);
        int side = ui.px(Math.min(28, getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density * 0.05f));
        list.setPadding(side, ui.px(18), side, ui.px(40));

        if (category != null) {
            hero = null;
            openCategory(category);
            return;
        }
        // title
        LinearLayout head = ui.row();
        LinearLayout ht = ui.column();
        ht.addView(ui.text(getString(R.string.app_name), 40, Fonts.TITLE, Ui.TEXT));
        TextView tag = ui.text(getString(R.string.tagline), 15, Fonts.TEXT, Ui.TEXT_DIM);
        tag.setPadding(ui.px(2), ui.px(2), 0, 0);
        ht.addView(tag);
        head.addView(ht, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        head.setPadding(ui.px(6), ui.px(8), ui.px(6), ui.px(18));
        list.addView(head);

        // live preview
        Ui.Aspect frame = new Ui.Aspect(this, 2.16f);
        hero = new StandbyRoot(this, true);
        frame.addView(hero, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // the clock itself is the main thing here: from edge to edge
        list.addView(frame, ui.lpMargins(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, -side / ui.dp, 0, -side / ui.dp, 0));
        TextView swipe = ui.text(getString(R.string.preview_hint), 14, Fonts.TEXT, Ui.TEXT_DIM);
        swipe.setGravity(Gravity.CENTER);
        swipe.setPadding(0, ui.px(10), 0, ui.px(6));
        list.addView(swipe);

        LinearLayout actions = ui.row();
        actions.addView(ui.button(getString(R.string.start_now), true,
                v -> startActivity(new Intent(this, StandbyActivity.class))),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        View gap = new View(this);
        actions.addView(gap, ui.lp(ui.px(10), 1));
        actions.addView(ui.button(getString(R.string.set_screensaver), false, v -> openDreamSettings()),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        // one height for both, even when the second label takes two lines
        list.addView(actions, ui.lpMargins(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(80), 0, 8, 0, 0));

        if (category == null) {
            updBox = new LinearLayout(this);
            updBox.setOrientation(LinearLayout.VERTICAL);
            list.addView(updBox);
            fillUpdate();
            menu();
            footer();
        } else {
            openCategory(category);
        }
    }

    static final String[][] CATS = {
            {"access", "c_access"}, {"start", "c_start"}, {"clocks", "c_clocks"}, {"look", "c_look"},
            {"widgets", "c_widgets"}, {"music", "c_music"}, {"ua", "c_ua"}, {"weather", "c_weather"},
            {"night", "c_night"}, {"more", "c_more"}};

    /** Compact list of sections; each opens its own screen. */
    private void menu() {
        LinearLayout card = ui.card();
        int i = 0;
        for (final String[] cat : CATS) {
            if (i++ > 0) card.addView(ui.divider());
            int title = getResources().getIdentifier(cat[1], "string", getPackageName());
            int sub = getResources().getIdentifier(cat[1] + "_sub", "string", getPackageName());
            TextView chev = ui.text("›", 22, Fonts.TEXT, Ui.TEXT_DIM);
            card.addView(menuItem(getString(title), getString(sub), chev, v -> { category = cat[0]; build(); scroll.scrollTo(0, 0); }));
        }
        list.addView(ui.header(getString(R.string.settings)));
        list.addView(card);
    }

    private View menuItem(String title, String sub, View end, View.OnClickListener click) {
        LinearLayout r = ui.item(title, sub, end, click);
        TextView t = (TextView) ((LinearLayout) r.getChildAt(0)).getChildAt(0);
        t.setTextSize(20);
        t.setTypeface(ui.tf(Fonts.TITLE));
        t.setLetterSpacing(-0.02f);
        return r;
    }

    private void openCategory(String id) {
        // replace the hero with a back row
        list.removeAllViews();
        LinearLayout back = ui.row();
        TextView arrow = ui.text("‹", 30, Fonts.TEXT, Ui.TEXT);
        arrow.setPadding(ui.px(6), 0, ui.px(14), ui.px(4));
        back.addView(arrow);
        int title = R.string.custom_faces;
        for (String[] c : CATS) if (c[0].equals(id)) title = getResources().getIdentifier(c[1], "string", getPackageName());
        back.addView(ui.text(getString(title), 28, Fonts.TITLE, Ui.TEXT));
        back.setPadding(ui.px(4), ui.px(10), 0, ui.px(6));
        back.setOnClickListener(v -> onBackPressed());
        list.addView(back);
        switch (id) {
            case "access": permissions(); break;
            case "start": autostart(); break;
            case "clocks": customSection(); clocks(); clockOptions(); break;
            case "custom": customEditor(); break;
            case "look": pages(); look(); colors(); break;
            case "widgets": widgets(); worldSection(); break;
            case "music": musicSection(); photosSection(); break;
            case "ua": ukraine(); break;
            case "weather": weatherSection(); break;
            case "night": nightSection(); break;
            default: behaviour(); updates(); break;
        }
        // the page is already called that: no second heading with the same words
        String name = getString(title);
        View first = list.getChildAt(1);
        if (first instanceof TextView && name.contentEquals(((TextView) first).getText())) list.removeViewAt(1);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if ("custom".equals(category)) {
            category = "clocks";
            editPreview = null;
            build();
            scroll.post(() -> scroll.scrollTo(0, 0));
            return;
        }
        if (category != null) {
            category = null;
            build();
            scroll.post(() -> scroll.scrollTo(0, 0));
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------------ permissions

    private void permissions() {
        boolean notif = NoctaListener.isEnabled(this);
        boolean cal = checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
        boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        LinearLayout card = ui.card();
        card.addView(permRow(getString(R.string.perm_notif), getString(R.string.perm_notif_sub), notif, v -> openListenerSettings()));
        card.addView(ui.divider());
        card.addView(permRow(getString(R.string.perm_calendar), getString(R.string.perm_calendar_sub), cal,
                v -> requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 1)));
        card.addView(ui.divider());
        card.addView(permRow(getString(R.string.perm_mic), getString(R.string.perm_mic_sub), mic,
                v -> requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2)));
        boolean overlay = Settings.canDrawOverlays(this);
        card.addView(ui.divider());
        card.addView(permRow(getString(R.string.perm_overlay), getString(R.string.perm_overlay_sub), overlay, v -> {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            }
        }));
        android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
        boolean battery = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        card.addView(ui.divider());
        card.addView(permRow(getString(R.string.perm_battery), getString(R.string.perm_battery_sub), battery, v -> {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException e) {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            }
        }));
        if (!notif) {
            card.addView(ui.divider());
            card.addView(ui.item(getString(R.string.restricted_title), getString(R.string.restricted_sub), null, v -> {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }));
        }
        list.addView(card);
    }

    private View permRow(String title, String sub, boolean granted, View.OnClickListener click) {
        View end;
        if (granted) {
            TextView ok = ui.text("✓ " + getString(R.string.granted), 13, Fonts.TEXT_BOLD, ui.accent);
            end = ok;
        } else {
            end = ui.smallButton(getString(R.string.allow), click);
        }
        return ui.item(title, sub, end, granted ? null : click);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == 1) Hub.get(this).events.refresh(true);
        build();
    }

    private void openListenerSettings() {
        Intent i;
        if (Build.VERSION.SDK_INT >= 30) {
            i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS);
            i.putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    new ComponentName(this, NoctaListener.class).flattenToString());
        } else {
            i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        }
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        }
    }

    private void openDreamSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_DREAM_SETTINGS));
            Toast.makeText(this, R.string.dream_toast, Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            startActivity(new Intent(Settings.ACTION_DISPLAY_SETTINGS));
        }
    }

    // ------------------------------------------------------------------ Ukraine: alerts, outages, morning

    private void ukraine() {
        list.addView(ui.header(getString(R.string.page_ua)));
        LinearLayout card = ui.card();
        card.addView(switchRow(getString(R.string.u_alerts_on), getString(R.string.u_alerts_sub), Prefs.ALERTS, true));
        card.addView(ui.divider());
        String reg = Prefs.str(this, Prefs.ALERT_REGION, "Дніпропетровська область");
        card.addView(ui.item(getString(R.string.u_region), reg, ui.smallButton(getString(R.string.change), v -> pickOblast()), v -> pickOblast()));
        card.addView(ui.divider());
        String dn = Prefs.str(this, Prefs.ALERT_DISTRICT_NAME, "");
        card.addView(ui.item(getString(R.string.u_district), dn.isEmpty() ? getString(R.string.u_district_any) : dn,
                ui.smallButton(getString(R.string.change), v -> pickDistrict()), v -> pickDistrict()));
        card.addView(ui.divider());
        TextView as = ui.text(getString(R.string.alert_style), 17, Fonts.TEXT_MEDIUM, Ui.TEXT);
        as.setPadding(ui.px(4), ui.px(16), ui.px(4), ui.px(10));
        card.addView(as);
        card.addView(choiceChips(Prefs.ALERT_STYLE, "pill", new String[]{"pill", "dot", "off"},
                new String[]{getString(R.string.as_pill), getString(R.string.as_dot), getString(R.string.as_off)}, null));
        card.addView(ui.divider());
        String tok = Prefs.str(this, Prefs.ALERTS_TOKEN, "");
        card.addView(ui.item(getString(R.string.u_token), getString(tok.isEmpty() ? R.string.u_token_sub : R.string.u_token_set), null, v -> {
            final EditText in = new EditText(this);
            in.setSingleLine(true);
            in.setText(Prefs.str(this, Prefs.ALERTS_TOKEN, ""));
            in.setHint("token");
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(R.string.u_token)
                    .setMessage(R.string.u_token_help)
                    .setView(in)
                    .setPositiveButton(android.R.string.ok, (d, w) -> {
                        Prefs.get(this).edit().putString(Prefs.ALERTS_TOKEN, in.getText().toString().trim()).apply();
                        build();
                    })
                    .setNeutralButton(R.string.u_token_get, (d, w) -> {
                        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://alerts.in.ua"))); } catch (RuntimeException ignored) {}
                    })
                    .setNegativeButton(android.R.string.cancel, null).show();
        }));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.u_outages_on), getString(R.string.u_outages_sub), Prefs.OUTAGES, true));
        card.addView(ui.divider());
        UaRepo ua = Hub.get(this).ua;
        String rid = Prefs.str(this, Prefs.OUTAGE_REGION, "dnipropetrovsk");
        String rname = rid;
        for (String[] r : ua.regions) if (r[0].equals(rid)) rname = r[1];
        card.addView(ui.item(getString(R.string.u_outage_region), rname, ui.smallButton(getString(R.string.change), v -> pickOutageRegion()),
                v -> pickOutageRegion()));
        card.addView(ui.divider());
        TextView g = ui.text(getString(R.string.group), 17, Fonts.TEXT_MEDIUM, Ui.TEXT);
        g.setPadding(ui.px(4), ui.px(16), ui.px(4), ui.px(10));
        card.addView(g);
        List<String> groups = new ArrayList<>(ua.groups);
        if (groups.isEmpty()) {
            for (int a = 1; a <= 6; a++) for (int b = 1; b <= 2; b++) groups.add(a + "." + b);
        }
        card.addView(choiceChips(Prefs.OUTAGE_GROUP, "4.1", groups.toArray(new String[0]), groups.toArray(new String[0]),
                () -> Hub.get(this).ua.refreshOutages(true)));
        TextView credit = ui.text(getString(R.string.u_credit), 12, Fonts.TEXT, Ui.TEXT_DIM);
        credit.setPadding(ui.px(4), 0, ui.px(4), ui.px(14));
        card.addView(credit);
        list.addView(card);
        if (ua.regions.isEmpty()) ua.refreshOutages(true);

        list.addView(ui.header(getString(R.string.sec_morning)));
        LinearLayout m = ui.card();
        m.addView(switchRow(getString(R.string.sunrise_on), getString(R.string.sunrise_sub), Prefs.SUNRISE, true));
        m.addView(ui.divider());
        String mn = getString(R.string.unit_min);
        m.addView(intChips(Prefs.SUNRISE_MIN, 20, new int[]{10, 15, 20, 30, 45}, new String[]{"10 " + mn, "15 " + mn, "20 " + mn, "30 " + mn, "45 " + mn}));
        list.addView(m);
    }

    private void pickOblast() {
        final String[] items = UaRepo.OBLASTS;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.u_region)
                .setItems(items, (d, w) -> {
                    if (!items[w].equals(Prefs.str(this, Prefs.ALERT_REGION, ""))) {
                        Prefs.get(this).edit().putString(Prefs.ALERT_REGION, items[w])
                                .remove(Prefs.ALERT_DISTRICT).remove(Prefs.ALERT_DISTRICT_NAME).apply();
                    }
                    Hub.get(this).ua.refreshAlertsSoon();
                    build();
                }).show();
    }

    /** Districts of the chosen region from siren.pp.ua; "any district" keeps the whole region. */
    private void pickDistrict() {
        final String region = Prefs.str(this, Prefs.ALERT_REGION, "Дніпропетровська область");
        Toast.makeText(this, R.string.loading, Toast.LENGTH_SHORT).show();
        final Hub hub = Hub.get(this);
        hub.io.execute(() -> {
            List<String[]> list;
            try { list = hub.ua.districts(region); } catch (Exception e) { list = null; }
            final List<String[]> got = list;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (got == null || got.isEmpty()) {
                    Toast.makeText(SettingsActivity.this, R.string.network_error, Toast.LENGTH_SHORT).show();
                    return;
                }
                final String[] names = new String[got.size() + 1];
                names[0] = getString(R.string.u_district_any);
                for (int i = 0; i < got.size(); i++) names[i + 1] = got.get(i)[1];
                new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle(R.string.u_district)
                        .setItems(names, (d, w) -> {
                            android.content.SharedPreferences.Editor ed = Prefs.get(SettingsActivity.this).edit();
                            if (w == 0) ed.remove(Prefs.ALERT_DISTRICT).remove(Prefs.ALERT_DISTRICT_NAME);
                            else ed.putString(Prefs.ALERT_DISTRICT, got.get(w - 1)[0]).putString(Prefs.ALERT_DISTRICT_NAME, got.get(w - 1)[1]);
                            ed.apply();
                            hub.ua.refreshAlertsSoon();
                            build();
                        }).show();
            });
        });
    }

    private void pickOutageRegion() {
        final List<String[]> regs = Hub.get(this).ua.regions;
        if (regs.isEmpty()) {
            Toast.makeText(this, R.string.loading, Toast.LENGTH_SHORT).show();
            Hub.get(this).ua.refreshOutages(true);
            return;
        }
        String[] names = new String[regs.size()];
        for (int i = 0; i < names.length; i++) names[i] = regs.get(i)[1];
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.u_outage_region)
                .setItems(names, (d, w) -> {
                    Prefs.get(this).edit().putString(Prefs.OUTAGE_REGION, regs.get(w)[0]).apply();
                    Hub.get(this).ua.refreshOutages(true);
                    build();
                }).show();
    }

    // ------------------------------------------------------------------ auto start / always on

    private void autostart() {
        list.addView(ui.header(getString(R.string.sec_autostart)));
        LinearLayout card = ui.card();
        TextView sub = ui.text(getString(R.string.autostart_hint), 14, Fonts.TEXT, Ui.TEXT_DIM);
        sub.setPadding(ui.px(4), ui.px(14), ui.px(4), ui.px(10));
        card.addView(sub);
        card.addView(choiceChips(Prefs.LAUNCH_MODE, "charging", new String[]{"charging", "always", "off"},
                new String[]{getString(R.string.mode_charging), getString(R.string.mode_always), getString(R.string.mode_off)},
                () -> { ChargeWatcher.sync(this); build(); }));
        String mode = ChargeWatcher.mode(this);
        if (!"off".equals(mode)) {
            boolean postOk = Build.VERSION.SDK_INT < 33
                    || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
            boolean fsiOk = true;
            if (Build.VERSION.SDK_INT >= 34) {
                android.app.NotificationManager nm = getSystemService(android.app.NotificationManager.class);
                fsiOk = nm != null && nm.canUseFullScreenIntent();
            }
            card.addView(ui.divider());
            card.addView(permRow(getString(R.string.perm_post), getString(R.string.perm_post_sub), postOk,
                    v -> requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 3)));
            card.addView(ui.divider());
            card.addView(permRow(getString(R.string.perm_fsi), getString(R.string.perm_fsi_sub), fsiOk, v -> {
                try {
                    startActivity(new Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT",
                            Uri.parse("package:" + getPackageName())));
                } catch (RuntimeException e) {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                }
            }));
            card.addView(ui.divider());
            card.addView(switchRow(getString(R.string.opt_close_unplug), getString(R.string.opt_close_unplug_sub), Prefs.CLOSE_UNPLUG, true));
        }
        if ("charging".equals(mode)) {
            card.addView(ui.divider());
            card.addView(switchRow(getString(R.string.opt_wireless_only), getString(R.string.opt_wireless_only_sub), Prefs.WIRELESS_ONLY, false));
        }
        if ("always".equals(mode)) {
            card.addView(ui.divider());
            card.addView(sliderRow(getString(R.string.aod_min_battery), Prefs.AOD_MIN_BATTERY, 5, 80, 20, v -> v + "%"));
            card.addView(ui.divider());
            TextView t = ui.text(getString(R.string.aod_timeout), 17, Fonts.TEXT_MEDIUM, Ui.TEXT);
            t.setPadding(ui.px(4), ui.px(16), ui.px(4), ui.px(2));
            card.addView(t);
            TextView ts = ui.text(getString(R.string.aod_timeout_sub), 14, Fonts.TEXT, Ui.TEXT_DIM);
            ts.setPadding(ui.px(4), 0, ui.px(4), ui.px(10));
            card.addView(ts);
            card.addView(intChips(Prefs.AOD_TIMEOUT, 30, new int[]{5, 15, 30, 60, 120, 0},
                    new String[]{"5 " + getString(R.string.unit_min), "15 " + getString(R.string.unit_min), "30 " + getString(R.string.unit_min),
                            "1 " + getString(R.string.unit_hour), "2 " + getString(R.string.unit_hour), getString(R.string.never)}));
            card.addView(ui.divider());
            card.addView(switchRow(getString(R.string.aod_pocket), getString(R.string.aod_pocket_sub), Prefs.AOD_POCKET, true));
            card.addView(ui.divider());
            card.addView(switchRow(getString(R.string.aod_eco), getString(R.string.aod_eco_sub), Prefs.AOD_ECO, true));
            card.addView(ui.divider());
            card.addView(switchRow(getString(R.string.aod_keep), getString(R.string.aod_keep_sub), Prefs.AOD_KEEP_UNPLUG, true));
        }
        list.addView(card);
    }

    private View intChips(final String key, final int def, final int[] values, final String[] labels) {
        final Ui.Flow flow = ui.flow();
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            flow.removeAllViews();
            int cur = Prefs.integer(this, key, def);
            for (int i = 0; i < values.length; i++) {
                final int v = values[i];
                flow.addView(ui.chip(labels[i], v == cur, x -> {
                    Prefs.get(this).edit().putInt(key, v).apply();
                    refresh[0].run();
                }));
            }
        };
        refresh[0].run();
        return flow;
    }

    // ------------------------------------------------------------------ look

    private void look() {
        list.addView(ui.header(getString(R.string.sec_look)));
        LinearLayout card = ui.card();
        TextView t = ui.text(getString(R.string.background), 17, Fonts.TEXT_MEDIUM, Ui.TEXT);
        t.setPadding(ui.px(4), ui.px(16), ui.px(4), ui.px(10));
        card.addView(t);
        card.addView(choiceChips(Prefs.BACKGROUND, "black", new String[]{"black", "aurora", "photo"},
                new String[]{getString(R.string.bg_black), getString(R.string.bg_aurora), getString(R.string.bg_photo)}, null));
        card.addView(ui.divider());
        card.addView(sliderRow(getString(R.string.scale), Prefs.SCALE, 70, 115, 100, v -> v + "%"));
        card.addView(ui.divider());
        TextView o = ui.text(getString(R.string.orientation), 17, Fonts.TEXT_MEDIUM, Ui.TEXT);
        o.setPadding(ui.px(4), ui.px(16), ui.px(4), ui.px(10));
        card.addView(o);
        card.addView(choiceChips(Prefs.ORIENTATION, "auto", new String[]{"auto", "system", "landscape", "portrait"},
                new String[]{getString(R.string.or_auto), getString(R.string.or_system), getString(R.string.or_landscape), getString(R.string.or_portrait)}, null));
        card.addView(ui.divider());
        TextView cy = ui.text(getString(R.string.cycle), 17, Fonts.TEXT_MEDIUM, Ui.TEXT);
        cy.setPadding(ui.px(4), ui.px(16), ui.px(4), ui.px(2));
        card.addView(cy);
        TextView cys = ui.text(getString(R.string.cycle_sub), 14, Fonts.TEXT, Ui.TEXT_DIM);
        cys.setPadding(ui.px(4), 0, ui.px(4), ui.px(10));
        card.addView(cys);
        String m = getString(R.string.unit_min);
        card.addView(intChips(Prefs.CYCLE, 0, new int[]{0, 5, 15, 30, 60},
                new String[]{getString(R.string.night_off), "5 " + m, "15 " + m, "30 " + m, "60 " + m}));
        card.addView(ui.divider());
        card.addView(sliderRow(getString(R.string.overlay_time), Prefs.OVERLAY_SECONDS, 2, 10, 4,
                v -> v + " " + getString(R.string.unit_sec)));
        list.addView(card);
    }

    // ------------------------------------------------------------------ photos

    private static final int PICK_PHOTOS = 42;

    private void photosSection() {
        list.addView(ui.header(getString(R.string.sec_photos)));
        LinearLayout card = ui.card();
        int n = Photos.uris(this).size();
        card.addView(ui.item(getString(R.string.photos_pick), n == 0 ? getString(R.string.photos_none)
                        : getString(R.string.photos_count, n),
                ui.smallButton(getString(R.string.add), v -> pickPhotos()), v -> pickPhotos()));
        if (n > 0) {
            card.addView(ui.divider());
            card.addView(ui.item(getString(R.string.photos_clear), null, null, v -> {
                for (String u : Photos.uris(this)) {
                    try {
                        getContentResolver().releasePersistableUriPermission(Uri.parse(u), Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (RuntimeException ignored) {}
                }
                Photos.save(this, new ArrayList<>());
                build();
            }));
        }
        card.addView(ui.divider());
        TextView t = ui.text(getString(R.string.photo_interval), 17, Fonts.TEXT_MEDIUM, Ui.TEXT);
        t.setPadding(ui.px(4), ui.px(16), ui.px(4), ui.px(10));
        card.addView(t);
        String sec = getString(R.string.unit_sec), min = getString(R.string.unit_min);
        card.addView(intChips(Prefs.PHOTO_INTERVAL, 60, new int[]{15, 30, 60, 300, 900, 3600},
                new String[]{"15 " + sec, "30 " + sec, "1 " + min, "5 " + min, "15 " + min, "1 " + getString(R.string.unit_hour)}));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.photo_motion), getString(R.string.photo_motion_sub), Prefs.PHOTO_MOTION, false));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.photo_clock), null, Prefs.PHOTO_CLOCK, true));
        list.addView(card);
    }

    private void pickPhotos() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(i, PICK_PHOTOS);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.network_error, Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != PICK_PHOTOS || result != RESULT_OK || data == null) return;
        List<String> l = Photos.uris(this);
        List<Uri> got = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) got.add(data.getClipData().getItemAt(i).getUri());
        } else if (data.getData() != null) {
            got.add(data.getData());
        }
        for (Uri u : got) {
            try {
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (RuntimeException ignored) {}
            if (!l.contains(u.toString())) l.add(u.toString());
        }
        Photos.save(this, l);
        build();
    }

    // ------------------------------------------------------------------ clocks

    private void clocks() {
        list.addView(ui.header(getString(R.string.sec_clocks)));
        TextView hint = ui.text(getString(R.string.clocks_hint), 14, Fonts.TEXT, Ui.TEXT_DIM);
        hint.setPadding(ui.px(6), 0, ui.px(6), ui.px(12));
        list.addView(hint);
        final List<String> enabled = Prefs.list(this, Prefs.CLOCKS, clockDefault());
        String current = Prefs.str(this, Prefs.CLOCK_CURRENT, "bold");
        GridLayout grid = new GridLayout(this);
        boolean wideScreen = getResources().getConfiguration().screenWidthDp > 600;
        int cols = wideScreen ? 3 : 2;
        grid.setColumnCount(cols);
        final List<FacePreview> previews = new ArrayList<>();
        for (Face f : clockPreviews) {
            LinearLayout cell = ui.column();
            final FacePreview fp = new FacePreview(this, f, previewEnv, ui.accent);
            fp.enabled = enabled.contains(f.id);
            fp.current = f.id.equals(current);
            previews.add(fp);
            cell.addView(fp);
            TextView name = ui.text(getString(f.name), 14, Fonts.TEXT_MEDIUM, Ui.TEXT);
            name.setPadding(ui.px(4), ui.px(7), 0, 0);
            Ui.ellipsize(name);
            cell.addView(name);
            fp.setOnClickListener(v -> {
                List<String> en = Prefs.list(this, Prefs.CLOCKS, clockDefault());
                if (en.contains(f.id)) {
                    if (en.size() <= 1) {
                        Toast.makeText(this, R.string.keep_one, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    en.remove(f.id);
                } else {
                    en = ordered(en, f.id);
                }
                Prefs.putList(this, Prefs.CLOCKS, en);
                fp.enabled = en.contains(f.id);
                fp.invalidate();
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            });
            fp.setOnLongClickListener(v -> {
                List<String> en = Prefs.list(this, Prefs.CLOCKS, clockDefault());
                if (!en.contains(f.id)) { en = ordered(en, f.id); Prefs.putList(this, Prefs.CLOCKS, en); }
                Prefs.get(this).edit().putString(Prefs.CLOCK_CURRENT, f.id)
                        .putInt(Prefs.PAGE_CURRENT, Math.max(0, Prefs.list(this, Prefs.PAGES, Prefs.join(Prefs.DEFAULT_PAGES)).indexOf("clock")))
                        .apply();
                for (FacePreview o : previews) { o.current = o == fp; o.enabled = en.contains(o.face.id); o.invalidate(); }
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                Toast.makeText(this, getString(R.string.set_as_current, getString(f.name)), Toast.LENGTH_SHORT).show();
                return true;
            });
            GridLayout.LayoutParams p = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f));
            p.width = 0;
            p.setMargins(ui.px(5), ui.px(5), ui.px(5), ui.px(9));
            grid.addView(cell, p);
        }
        list.addView(grid);
    }

    // ------------------------------------------------------------------ own faces

    private String editId;
    private FacePreview editPreview;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener prefWatch = (sp, key) -> {
        if (editPreview != null) editPreview.invalidate();
    };

    /** Own faces: a live thumbnail of each, tap to change it, and a button to make a new one. */
    private void customSection() {
        list.addView(ui.header(getString(R.string.custom_faces)));
        TextView hint = ui.text(getString(R.string.custom_hint), 14, Fonts.TEXT, Ui.TEXT_DIM);
        hint.setPadding(ui.px(6), 0, ui.px(6), ui.px(12));
        list.addView(hint);
        List<String> ids = Custom.ids(this);
        if (!ids.isEmpty()) {
            GridLayout grid = new GridLayout(this);
            grid.setColumnCount(getResources().getConfiguration().screenWidthDp > 600 ? 3 : 2);
            List<String> en = Prefs.list(this, Prefs.CLOCKS, clockDefault());
            String current = Prefs.str(this, Prefs.CLOCK_CURRENT, "bold");
            for (Face f : Custom.all()) {
                if (!ids.contains(f.id)) continue;
                LinearLayout cell = ui.column();
                FacePreview fp = new FacePreview(this, f, previewEnv, ui.accent);
                fp.enabled = en.contains(f.id);
                fp.current = f.id.equals(current);
                cell.addView(fp);
                TextView name = ui.text(f.label(this), 14, Fonts.TEXT_MEDIUM, Ui.TEXT);
                name.setPadding(ui.px(4), ui.px(7), 0, 0);
                cell.addView(name);
                fp.setOnClickListener(v -> openCustom(f.id));
                GridLayout.LayoutParams gp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED),
                        GridLayout.spec(GridLayout.UNDEFINED, 1f));
                gp.width = 0;
                gp.setMargins(ui.px(5), ui.px(5), ui.px(5), ui.px(9));
                grid.addView(cell, gp);
            }
            list.addView(grid);
        }
        if (ids.size() < Custom.MAX) {
            TextView add = ui.button(getString(R.string.custom_new), ids.isEmpty(), v -> {
                String id = Custom.create(this);
                if (id != null) {
                    Prefs.get(this).edit().putInt(Prefs.PAGE_CURRENT,
                            Math.max(0, Prefs.list(this, Prefs.PAGES, Prefs.join(Prefs.DEFAULT_PAGES)).indexOf("clock"))).apply();
                    openCustom(id);
                }
            });
            LinearLayout.LayoutParams lp = ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(ui.px(5), ui.px(4), ui.px(5), ui.px(8));
            list.addView(add, lp);
        }
    }

    private void openCustom(String id) {
        editId = id;
        category = "custom";
        build();
        scroll.post(() -> scroll.scrollTo(0, 0));
    }

    /** One own face: big live preview, then font, colour, layout and the extras. */
    private void customEditor() {
        final String id = editId;
        Custom.MyFace face = null;
        for (Face f : Custom.all()) if (f.id.equals(id)) face = (Custom.MyFace) f;
        if (face == null || !Custom.ids(this).contains(id)) {
            category = "clocks";
            list.post(this::build);
            return;
        }
        final int number = face.number;
        FacePreview fp = new FacePreview(this, face, previewEnv, ui.accent);
        fp.enabled = true;
        editPreview = fp;
        LinearLayout.LayoutParams pl = ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pl.setMargins(0, ui.px(8), 0, ui.px(4));
        list.addView(fp, pl);
        TextView nm = ui.text(face.label(this), 14, Fonts.TEXT, Ui.TEXT_DIM);
        nm.setGravity(Gravity.CENTER);
        nm.setPadding(0, ui.px(6), 0, ui.px(4));
        list.addView(nm);

        list.addView(ui.header(getString(R.string.custom_font)));
        LinearLayout fc = ui.card();
        final Ui.Flow fonts = ui.flow();
        final Runnable[] fr = new Runnable[1];
        fr[0] = () -> {
            fonts.removeAllViews();
            String cur = Prefs.str(this, Custom.key(id, "font"), "bebas");
            for (final String f : Custom.FONTS) {
                TextView ch = ui.chip("12:30", f.equals(cur), v -> {
                    Prefs.get(this).edit().putString(Custom.key(id, "font"), f).apply();
                    fr[0].run();
                });
                ch.setTypeface(Fonts.get(this, Custom.font(f)));
                ch.setTextSize(18);
                fonts.addView(ch);
            }
        };
        fr[0].run();
        fc.addView(fonts);
        list.addView(fc);

        list.addView(ui.header(getString(R.string.custom_color)));
        LinearLayout cc = ui.card();
        cc.addView(choiceChips(Custom.key(id, "color"), "grad", Custom.COLORS, new String[]{getString(R.string.cc_grad),
                getString(R.string.cc_accent), getString(R.string.cc_duo), getString(R.string.cc_white), getString(R.string.cc_hue)},
                () -> { int y = scroll.getScrollY(); build(); scroll.post(() -> scroll.scrollTo(0, y)); }));
        if ("hue".equals(Prefs.str(this, Custom.key(id, "color"), "grad"))) {
            cc.addView(ui.divider());
            cc.addView(sliderRow(getString(R.string.custom_hue), Custom.key(id, "hue"), 0, 359, 200, v -> v + "°"));
        }
        list.addView(cc);

        list.addView(ui.header(getString(R.string.custom_layout)));
        LinearLayout lc = ui.card();
        lc.addView(choiceChips(Custom.key(id, "layout"), "center", Custom.LAYOUTS, new String[]{getString(R.string.cl_center),
                getString(R.string.cl_stack), getString(R.string.cl_corner), getString(R.string.cl_side)}, null));
        lc.addView(ui.divider());
        lc.addView(sliderRow(getString(R.string.custom_size), Custom.key(id, "size"), 50, 100, 90, v -> v + "%"));
        lc.addView(ui.divider());
        lc.addView(switchRow(getString(R.string.custom_date), null, Custom.key(id, "date"), true));
        lc.addView(ui.divider());
        lc.addView(switchRow(getString(R.string.custom_info), getString(R.string.custom_info_sub), Custom.key(id, "info"), true));
        lc.addView(ui.divider());
        lc.addView(switchRow(getString(R.string.custom_sec), getString(R.string.custom_sec_sub), Custom.key(id, "sec"), false));
        list.addView(lc);

        LinearLayout actions = ui.row();
        actions.setPadding(0, ui.px(18), 0, 0);
        actions.addView(ui.button(getString(R.string.custom_show), true, v -> {
            List<String> en = Prefs.list(this, Prefs.CLOCKS, clockDefault());
            if (!en.contains(id)) { en = ordered(en, id); Prefs.putList(this, Prefs.CLOCKS, en); }
            Prefs.get(this).edit().putString(Prefs.CLOCK_CURRENT, id)
                    .putInt(Prefs.PAGE_CURRENT, Math.max(0, Prefs.list(this, Prefs.PAGES, Prefs.join(Prefs.DEFAULT_PAGES)).indexOf("clock")))
                    .apply();
            startActivity(new Intent(this, StandbyActivity.class));
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        View gap = new View(this);
        actions.addView(gap, ui.lp(ui.px(10), 1));
        actions.addView(ui.button(getString(R.string.custom_delete), false, v ->
                new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setMessage(getString(R.string.custom_delete_q, getString(R.string.f_custom_n, number)))
                        .setPositiveButton(R.string.custom_delete, (d, w) -> { Custom.delete(this, id); onBackPressed(); })
                        .setNegativeButton(android.R.string.cancel, null).show()),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        list.addView(actions);
    }

    /** Keeps the canonical order of faces when re-enabling one. */
    private List<String> ordered(List<String> en, String add) {
        List<String> out = new ArrayList<>();
        for (Face f : clockPreviews) if (en.contains(f.id) || f.id.equals(add)) out.add(f.id);
        for (String id : Custom.ids(this)) if (en.contains(id) || id.equals(add)) out.add(id);   // own faces stay at the end
        return out;
    }

    /** Every face, own ones included, as the list reads before anyone changed it. */
    private String clockDefault() {
        String all = allIds(clockPreviews);
        List<String> mine = Custom.ids(this);
        return mine.isEmpty() ? all : all + "," + String.join(",", mine);
    }

    private static String allIds(List<Face> faces) {
        StringBuilder sb = new StringBuilder();
        for (Face f : faces) { if (sb.length() > 0) sb.append(','); sb.append(f.id); }
        return sb.toString();
    }

    // ------------------------------------------------------------------ pages / widgets / music

    private void pages() {
        list.addView(ui.header(getString(R.string.sec_pages)));
        LinearLayout card = ui.card();
        TextView sub = ui.text(getString(R.string.pages_hint), 14, Fonts.TEXT, Ui.TEXT_DIM);
        sub.setPadding(ui.px(4), ui.px(14), ui.px(4), ui.px(10));
        card.addView(sub);
        String[] ids = {"clock", "widgets", "weather", "ua", "music", "photos", "timer", "delivery"};
        int[] names = {R.string.page_clock, R.string.page_widgets, R.string.page_weather, R.string.page_ua, R.string.page_music,
                R.string.page_photos, R.string.page_timer, R.string.page_delivery};
        card.addView(multiChips(Prefs.PAGES, Prefs.join(Prefs.DEFAULT_PAGES), ids, names, true));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_smart_pages), getString(R.string.opt_smart_pages_sub), Prefs.SMART_PAGES, true));
        list.addView(card);
    }

    private void widgets() {
        list.addView(ui.header(getString(R.string.sec_widgets)));
        LinearLayout card = ui.card();
        String[] ids = {"clock", "calendar", "events", "battery", "system", "weather", "notifications", "world", "media",
                "alarm", "sun", "day", "photo", "delivery", "alert", "outage", "rates", "air"};
        int[] names = {R.string.w_clock, R.string.w_calendar, R.string.w_events, R.string.w_battery, R.string.w_system,
                R.string.w_weather, R.string.w_notifications, R.string.w_world, R.string.w_media,
                R.string.w_alarm, R.string.w_sun, R.string.w_day, R.string.w_photo, R.string.page_delivery,
                R.string.u_alert, R.string.u_outage, R.string.w_rates, R.string.w_air};
        TextView lh = ui.text(getString(R.string.layout_hint), 14, Fonts.TEXT, Ui.TEXT_DIM);
        lh.setPadding(ui.px(4), ui.px(14), ui.px(4), ui.px(6));
        card.addView(lh);
        if (!Prefs.str(this, Prefs.WIDGET_LAYOUT, "").isEmpty()) {
            TextView reset = ui.smallButton(getString(R.string.layout_reset), v -> {
                Prefs.get(this).edit().putString(Prefs.WIDGET_LAYOUT, "").apply();
                int y = scroll.getScrollY();
                build();
                scroll.post(() -> scroll.scrollTo(0, y));
            });
            LinearLayout.LayoutParams rp = ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.setMargins(ui.px(4), ui.px(2), ui.px(4), ui.px(8));
            card.addView(reset, rp);
        }
        card.addView(ui.divider());
        TextView l = ui.text(getString(R.string.left_stack), 17, Fonts.TEXT_MEDIUM, Ui.TEXT);
        l.setPadding(ui.px(4), ui.px(16), ui.px(4), ui.px(2));
        card.addView(l);
        TextView ls = ui.text(getString(R.string.stack_hint), 14, Fonts.TEXT, Ui.TEXT_DIM);
        ls.setPadding(ui.px(4), 0, ui.px(4), ui.px(10));
        card.addView(ls);
        card.addView(multiChips(Prefs.LEFT, Prefs.DEFAULT_LEFT, ids, names, true));
        card.addView(ui.divider());
        TextView r = ui.text(getString(R.string.right_stack), 17, Fonts.TEXT_MEDIUM, Ui.TEXT);
        r.setPadding(ui.px(4), ui.px(16), ui.px(4), ui.px(10));
        card.addView(r);
        card.addView(multiChips(Prefs.RIGHT, Prefs.DEFAULT_RIGHT, ids, names, true));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_cards), getString(R.string.opt_cards_sub), Prefs.CARDS, true));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_private), getString(R.string.opt_private_sub), Prefs.NOTIF_PRIVATE, false));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_strip), getString(R.string.opt_strip_sub), Prefs.NOTIF_STRIP, true));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_banners), getString(R.string.opt_banners_sub), Prefs.BANNERS, true));
        card.addView(ui.divider());
        card.addView(sliderRow(getString(R.string.banner_time), Prefs.BANNER_SECONDS, 3, 15, 6, v -> v + " " + getString(R.string.unit_sec)));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_info_banners), getString(R.string.opt_info_banners_sub), Prefs.INFO_BANNERS, true));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_quiet), getString(R.string.opt_quiet_sub), Prefs.QUIET, true));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_vibrate), getString(R.string.opt_vibrate_sub), Prefs.VIBRATE, true));
        list.addView(card);
    }

    private void musicSection() {
        list.addView(ui.header(getString(R.string.sec_music)));
        LinearLayout card = ui.card();
        String[] ids = {"lyrics", "cover", "queue", "vinyl", "spectrum", "glow"};
        int[] names = {R.string.m_lyrics, R.string.m_cover, R.string.m_queue, R.string.m_vinyl, R.string.m_spectrum, R.string.m_glow};
        TextView t = ui.text(getString(R.string.music_styles), 17, Fonts.TEXT_MEDIUM, Ui.TEXT);
        t.setPadding(ui.px(4), ui.px(16), ui.px(4), ui.px(10));
        card.addView(t);
        card.addView(multiChips(Prefs.MUSIC, "lyrics,cover,queue,vinyl,spectrum,glow", ids, names, false));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_auto_music), getString(R.string.opt_auto_music_sub), Prefs.AUTO_MUSIC, false));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_lyrics), getString(R.string.opt_lyrics_sub), Prefs.LYRICS, true));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_visualizer), getString(R.string.opt_visualizer_sub), Prefs.VISUALIZER, true));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_music_glow), getString(R.string.opt_music_glow_sub), Prefs.MUSIC_GLOW, true));
        list.addView(card);
        list.addView(ui.header(getString(R.string.page_delivery)));
        LinearLayout dc = ui.card();
        TextView dh = ui.text(getString(R.string.delivery_hint), 14, Fonts.TEXT, Ui.TEXT_DIM);
        dh.setPadding(ui.px(4), ui.px(14), ui.px(4), ui.px(6));
        dc.addView(dh);
        dc.addView(switchRow(getString(R.string.opt_live_card), getString(R.string.opt_live_card_sub), Prefs.LIVE_CARD, true));
        dc.addView(ui.divider());
        dc.addView(switchRow(getString(R.string.opt_live_nav), getString(R.string.opt_live_nav_sub), Prefs.LIVE_NAV, true));
        dc.addView(ui.divider());
        dc.addView(switchRow(getString(R.string.opt_auto_delivery), getString(R.string.opt_auto_delivery_sub), Prefs.AUTO_DELIVERY, false));
        dc.addView(ui.divider());
        dc.addView(switchRow(getString(R.string.opt_delivery_any), getString(R.string.opt_delivery_any_sub), Prefs.DELIVERY_ANY, false));
        list.addView(dc);
    }

    /** Multi-select chips; with keepOrder the order of taps defines the order of the stack. */
    private View multiChips(final String key, final String def, final String[] ids, final int[] names, final boolean keepOrder) {
        final Ui.Flow flow = ui.flow();
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            flow.removeAllViews();
            final List<String> on = Prefs.list(this, key, def);
            for (int i = 0; i < ids.length; i++) {
                final String id = ids[i];
                int pos = on.indexOf(id);
                String label = getString(names[i]);
                if (keepOrder && pos >= 0 && on.size() > 1) label = (pos + 1) + "  " + label;
                flow.addView(ui.chip(label, pos >= 0, v -> {
                    List<String> cur = Prefs.list(this, key, def);
                    if (cur.contains(id)) {
                        if (cur.size() <= 1) {
                            Toast.makeText(this, R.string.keep_one, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        cur.remove(id);
                    } else {
                        if (keepOrder) cur.add(id);
                        else {
                            List<String> o = new ArrayList<>();
                            for (String s : ids) if (cur.contains(s) || s.equals(id)) o.add(s);
                            cur = o;
                        }
                    }
                    Prefs.putList(this, key, cur);
                    resetIndex(key);
                    refresh[0].run();
                }));
            }
        };
        refresh[0].run();
        return flow;
    }

    private void resetIndex(String key) {
        String idx = Prefs.LEFT.equals(key) ? Prefs.LEFT_IDX : Prefs.RIGHT.equals(key) ? Prefs.RIGHT_IDX
                : Prefs.PAGES.equals(key) ? Prefs.PAGE_CURRENT : null;
        if (idx != null) Prefs.get(this).edit().putInt(idx, 0).apply();
    }

    private View switchRow(String title, String sub, final String key, boolean def) {
        final Ui.Toggle t = new Ui.Toggle(this, Prefs.bool(this, key, def), ui.accent);
        t.listener = on -> {
            Prefs.get(this).edit().putBoolean(key, on).apply();
            if (Prefs.VISUALIZER.equals(key) && on
                    && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2);
            }
        };
        return ui.item(title, sub, t, v -> t.set(!t.on, true));
    }

    private View choiceChips(final String key, final String def, final String[] values, final String[] labels, final Runnable after) {
        final Ui.Flow flow = ui.flow();
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            flow.removeAllViews();
            String cur = Prefs.str(this, key, def);
            for (int i = 0; i < values.length; i++) {
                final String v = values[i];
                flow.addView(ui.chip(labels[i], v.equals(cur), x -> {
                    Prefs.get(this).edit().putString(key, v).apply();
                    refresh[0].run();
                    if (after != null) after.run();
                }));
            }
        };
        refresh[0].run();
        return flow;
    }

    // ------------------------------------------------------------------ colors

    private void colors() {
        list.addView(ui.header(getString(R.string.sec_colors)));
        LinearLayout card = ui.card();
        final Ui.Flow flow = ui.flow();
        flow.setPadding(ui.px(4), ui.px(10), ui.px(4), ui.px(18));
        String cur = Prefs.str(this, Prefs.ACCENT, "system");
        for (final String id : Palette.PRESETS) {
            if ("system".equals(id) && Build.VERSION.SDK_INT < 31) continue;
            int[] c3;
            if ("system".equals(id)) {
                c3 = new int[]{getColor(android.R.color.system_accent1_200), getColor(android.R.color.system_accent3_200),
                        getColor(android.R.color.system_accent2_200)};
            } else if ("custom".equals(id)) c3 = Palette.fromHue(Prefs.integer(this, Prefs.HUE, 200));
            else c3 = Palette.preset(id);
            View sw = new Swatch(this, c3, id.equals(cur), ui.dp);
            sw.setContentDescription(id);
            sw.setOnClickListener(v -> {
                Prefs.get(this).edit().putString(Prefs.ACCENT, id).apply();
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                build();
            });
            flow.addView(sw);
        }
        card.addView(flow);
        if ("custom".equals(cur)) {
            card.addView(sliderRow(getString(R.string.custom_hue), Prefs.HUE, 0, 359, 200, v -> v + "°"));
        }
        TextView note = ui.text(getString(R.string.colors_hint), 14, Fonts.TEXT, Ui.TEXT_DIM);
        note.setPadding(ui.px(4), 0, ui.px(4), ui.px(16));
        card.addView(note);
        list.addView(card);
    }

    /** Three-color round swatch. */
    static final class Swatch extends View {
        final int[] c;
        final boolean selected;
        final float dp;

        Swatch(android.content.Context ctx, int[] c, boolean selected, float dp) {
            super(ctx);
            this.c = c;
            this.selected = selected;
            this.dp = dp;
        }

        @Override protected void onMeasure(int w, int h) {
            int s = Math.round(54 * dp);
            setMeasuredDimension(s, s);
        }

        @Override protected void onDraw(android.graphics.Canvas cv) {
            float s = getWidth(), cx = s / 2, cy = s / 2, r = s * 0.36f;
            android.graphics.RectF o = new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r);
            cv.drawArc(o, 90, 180, true, Draw.fill(c[0]));
            cv.drawArc(o, 270, 90, true, Draw.fill(c[1]));
            cv.drawArc(o, 0, 90, true, Draw.fill(c[2]));
            if (selected) cv.drawCircle(cx, cy, s * 0.46f, Draw.stroke(Ui.TEXT, 2.5f * dp));
        }
    }

    // ------------------------------------------------------------------ night

    private void nightSection() {
        list.addView(ui.header(getString(R.string.sec_night)));
        LinearLayout card = ui.card();
        TextView sub = ui.text(getString(R.string.night_hint), 14, Fonts.TEXT, Ui.TEXT_DIM);
        sub.setPadding(ui.px(4), ui.px(14), ui.px(4), ui.px(10));
        card.addView(sub);
        card.addView(choiceChips(Prefs.NIGHT, "auto", new String[]{"auto", "schedule", "always", "off"},
                new String[]{getString(R.string.night_auto), getString(R.string.night_schedule), getString(R.string.night_always),
                        getString(R.string.night_off)}, this::build));
        String mode = Prefs.str(this, Prefs.NIGHT, "auto");
        if ("auto".equals(mode)) {
            card.addView(ui.divider());
            card.addView(sliderRow(getString(R.string.night_sensitivity), Prefs.NIGHT_LUX, 1, 30, 4, v -> v + " " + getString(R.string.unit_lux)));
        }
        if ("schedule".equals(mode)) {
            card.addView(ui.divider());
            card.addView(timeRow(getString(R.string.night_from), Prefs.NIGHT_FROM, 22 * 60));
            card.addView(ui.divider());
            card.addView(timeRow(getString(R.string.night_to), Prefs.NIGHT_TO, 7 * 60));
        }
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.night_red), getString(R.string.night_red_sub), Prefs.NIGHT_RED, true));
        card.addView(ui.divider());
        card.addView(sliderRow(getString(R.string.night_dim), Prefs.NIGHT_DIM, 0, 90, 40, v -> v + "%"));
        list.addView(card);
    }

    interface Fmt { String f(int v); }

    private View sliderRow(String title, final String key, int min, int max, int def, final Fmt fmt) {
        LinearLayout col = ui.column();
        col.setPadding(ui.px(4), ui.px(14), ui.px(4), ui.px(12));
        LinearLayout top = ui.row();
        top.addView(ui.text(title, 17, Fonts.TEXT_MEDIUM, Ui.TEXT), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final TextView val = ui.text(fmt.f(Prefs.integer(this, key, def)), 14, Fonts.TEXT_BOLD, ui.accent);
        top.addView(val);
        col.addView(top);
        Ui.Slider s = new Ui.Slider(this, min, max, Prefs.integer(this, key, def), ui.accent);
        s.listener = (v, done) -> {
            val.setText(fmt.f(v));
            if (done) {
                Prefs.get(this).edit().putInt(key, v).apply();
                if (Prefs.HUE.equals(key)) build();
            }
        };
        LinearLayout.LayoutParams p = ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = ui.px(8);
        col.addView(s, p);
        return col;
    }

    private View timeRow(String title, final String key, int def) {
        final int m = Prefs.integer(this, key, def);
        String label = android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date(
                new java.util.GregorianCalendar(2000, 0, 1, m / 60, m % 60).getTimeInMillis()));
        TextView end = ui.text(label, 15, Fonts.TEXT_BOLD, ui.accent);
        return ui.item(title, null, end, v -> new TimePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog,
                (tp, h, min) -> { Prefs.get(this).edit().putInt(key, h * 60 + min).apply(); build(); },
                m / 60, m % 60, android.text.format.DateFormat.is24HourFormat(this)).show());
    }

    // ------------------------------------------------------------------ clock options

    private void clockOptions() {
        list.addView(ui.header(getString(R.string.sec_clock_opts)));
        LinearLayout card = ui.card();
        TextView t = ui.text(getString(R.string.time_format), 17, Fonts.TEXT_MEDIUM, Ui.TEXT);
        t.setPadding(ui.px(4), ui.px(16), ui.px(4), ui.px(10));
        card.addView(t);
        card.addView(choiceChips(Prefs.CLOCK_FORMAT, "auto", new String[]{"auto", "24", "12"},
                new String[]{getString(R.string.fmt_auto), getString(R.string.fmt_24), getString(R.string.fmt_12)}, null));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_seconds), getString(R.string.opt_seconds_sub), Prefs.SECONDS, true));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_smooth), getString(R.string.opt_smooth_sub), Prefs.SMOOTH, true));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_info), getString(R.string.opt_info_sub), Prefs.INFO, true));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_status), getString(R.string.opt_status_sub), Prefs.STATUS, true));
        list.addView(card);
    }

    // ------------------------------------------------------------------ weather

    private void weatherSection() {
        list.addView(ui.header(getString(R.string.sec_weather)));
        LinearLayout card = ui.card();
        String city = Prefs.str(this, Prefs.CITY, "");
        card.addView(ui.item(getString(R.string.city), city.isEmpty() ? getString(R.string.city_none) : city,
                ui.smallButton(getString(city.isEmpty() ? R.string.choose : R.string.change), v -> citySearch()),
                v -> citySearch()));
        card.addView(ui.divider());
        TextView t = ui.text(getString(R.string.units), 17, Fonts.TEXT_MEDIUM, Ui.TEXT);
        t.setPadding(ui.px(4), ui.px(16), ui.px(4), ui.px(10));
        card.addView(t);
        card.addView(choiceChips(Prefs.UNITS, "c", new String[]{"c", "f"}, new String[]{"°C", "°F"}, null));
        TextView credit = ui.text(getString(R.string.weather_credit), 12, Fonts.TEXT, Ui.TEXT_DIM);
        credit.setPadding(ui.px(4), 0, ui.px(4), ui.px(14));
        card.addView(credit);
        list.addView(card);
    }

    private void citySearch() {
        final LinearLayout box = ui.column();
        box.setPadding(ui.px(20), ui.px(12), ui.px(20), ui.px(4));
        final EditText input = new EditText(this);
        input.setHint(R.string.city_hint);
        input.setSingleLine(true);
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.TEXT_DIM);
        input.setTypeface(Fonts.get(this, Fonts.TEXT));
        box.addView(input);
        final LinearLayout results = ui.column();
        box.addView(results);
        final AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.city)
                .setView(box)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        final android.os.Handler h = new android.os.Handler(getMainLooper());
        final Runnable[] pending = new Runnable[1];
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (pending[0] != null) h.removeCallbacks(pending[0]);
                final String q = s.toString().trim();
                if (q.length() < 2) { results.removeAllViews(); return; }
                pending[0] = () -> Hub.get(SettingsActivity.this).io.execute(() -> {
                    List<WeatherRepo.Place> found;
                    try {
                        found = WeatherRepo.search(q, Locale.getDefault());
                    } catch (Exception e) {
                        found = null;
                    }
                    final List<WeatherRepo.Place> f = found;
                    h.post(() -> {
                        results.removeAllViews();
                        if (f == null) {
                            results.addView(ui.text(getString(R.string.network_error), 14, Fonts.TEXT, Ui.TEXT_DIM));
                            return;
                        }
                        for (final WeatherRepo.Place p : f) {
                            View row = ui.item(p.name, p.region, null, v -> {
                                Prefs.get(SettingsActivity.this).edit()
                                        .putString(Prefs.CITY, p.name)
                                        .putString(Prefs.LAT, String.format(Locale.US, "%.4f", p.lat))
                                        .putString(Prefs.LON, String.format(Locale.US, "%.4f", p.lon))
                                        .apply();
                                Hub.get(SettingsActivity.this).weather.invalidate();
                                Hub.get(SettingsActivity.this).weather.refresh(true);
                                dlg.dismiss();
                                build();
                            });
                            row.setPadding(ui.px(4), ui.px(10), ui.px(4), ui.px(10));
                            results.addView(row);
                        }
                    });
                });
                h.postDelayed(pending[0], 350);
            }
        });
        dlg.show();
        input.requestFocus();
    }

    // ------------------------------------------------------------------ world

    private void worldSection() {
        list.addView(ui.header(getString(R.string.sec_world)));
        LinearLayout card = ui.card();
        TextView sub = ui.text(getString(R.string.world_hint), 14, Fonts.TEXT, Ui.TEXT_DIM);
        sub.setPadding(ui.px(4), ui.px(14), ui.px(4), ui.px(10));
        card.addView(sub);
        final String[] zones = {"Europe/Kyiv", "Europe/Warsaw", "Europe/Berlin", "Europe/London", "Europe/Lisbon",
                "America/New_York", "America/Chicago", "America/Los_Angeles", "America/Toronto", "Asia/Dubai",
                "Asia/Tokyo", "Asia/Seoul", "Asia/Shanghai", "Asia/Singapore", "Asia/Kolkata", "Asia/Tbilisi",
                "Europe/Istanbul", "Australia/Sydney"};
        final Ui.Flow flow = ui.flow();
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            flow.removeAllViews();
            List<String> on = Prefs.list(this, Prefs.WORLD, Prefs.DEFAULT_WORLD);
            for (final String z : zones) {
                flow.addView(ui.chip(Widgets.World.city(z), on.contains(z), v -> {
                    List<String> cur = Prefs.list(this, Prefs.WORLD, Prefs.DEFAULT_WORLD);
                    if (cur.contains(z)) cur.remove(z);
                    else {
                        if (cur.size() >= 4) {
                            Toast.makeText(this, R.string.world_max, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        cur.add(z);
                    }
                    Prefs.putList(this, Prefs.WORLD, cur);
                    refresh[0].run();
                }));
            }
        };
        refresh[0].run();
        card.addView(flow);
        list.addView(card);
    }

    // ------------------------------------------------------------------ behaviour

    private void behaviour() {
        list.addView(ui.header(getString(R.string.sec_behaviour)));
        LinearLayout card = ui.card();
        card.addView(switchRow(getString(R.string.opt_burn), getString(R.string.opt_burn_sub), Prefs.BURN_IN, true));
        card.addView(ui.divider());
        card.addView(switchRow(getString(R.string.opt_double_tap), getString(R.string.opt_double_tap_sub), Prefs.DOUBLE_TAP_EXIT, true));
        card.addView(ui.divider());
        card.addView(ui.item(getString(R.string.tile_title), getString(R.string.tile_sub), null, null));
        list.addView(card);
    }

    // ------------------------------------------------------------------ updates

    static volatile boolean resumed;
    private LinearLayout updBox;
    private boolean installAfterPermission;
    private final Runnable updListener = this::fillUpdate;

    /** In "Behaviour": current version, status of the last check and the auto-check switch. */
    private void updates() {
        list.addView(ui.header(getString(R.string.sec_updates)));
        updBox = ui.card();
        list.addView(updBox);
        fillUpdate();
    }

    private String updStatus() {
        switch (Updater.state) {
            case Updater.CHECKING: return getString(R.string.upd_checking);
            case Updater.LATEST: return getString(R.string.upd_latest);
            case Updater.FAILED: return getString(R.string.upd_failed) + (Updater.error != null ? " · " + Updater.error : "");
            default: {
                long at = Prefs.get(this).getLong(Prefs.UPD_CHECKED_AT, 0);
                if (at == 0) return getString(R.string.upd_never);
                return getString(R.string.upd_checked, android.text.format.DateUtils.getRelativeTimeSpanString(at,
                        System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS));
            }
        }
    }

    /** Fills the update box: the big card on the main screen, the settings card in "Behaviour". */
    private void fillUpdate() {
        if (updBox == null || isFinishing()) return;
        updBox.removeAllViews();
        Updater.Release r = Updater.pending(this);
        boolean busy = Updater.state == Updater.DOWNLOADING || Updater.state == Updater.INSTALLING;
        if (category == null) {
            // main screen: only when there is something to install
            if (r == null) return;
            LinearLayout card = ui.card();
            card.setBackground(Ui.round(Ui.SURFACE, ui.px(10)));
            card.setPadding(ui.px(18), ui.px(18), ui.px(18), ui.px(18));
            TextView t = ui.text(getString(R.string.upd_available, r.version), 18, Fonts.TEXT_BOLD, Ui.TEXT);
            card.addView(t);
            String sub = getString(R.string.upd_now, Updater.current(this))
                    + (r.size > 0 ? String.format(Locale.ROOT, "  ·  %.1f MB", r.size / 1048576f) : "");
            TextView st = ui.text(sub, 14, Fonts.TEXT, Ui.TEXT_DIM);
            st.setPadding(0, ui.px(2), 0, 0);
            card.addView(st);
            if (r.notes != null && !r.notes.isEmpty()) {
                TextView n = ui.text(r.notes, 14, Fonts.TEXT, Ui.TEXT_DIM);
                n.setPadding(0, ui.px(12), 0, 0);
                n.setLineSpacing(ui.px(3), 1f);
                n.setMaxLines(10);
                n.setEllipsize(android.text.TextUtils.TruncateAt.END);
                card.addView(n);
            }
            if (Updater.state == Updater.FAILED) {
                TextView e = ui.text(getString(R.string.upd_failed) + (Updater.error != null ? " · " + Updater.error : ""),
                        13, Fonts.TEXT, 0xFFFF8A80);
                e.setPadding(0, ui.px(10), 0, 0);
                card.addView(e);
            }
            String label;
            if (Updater.state == Updater.DOWNLOADING) label = getString(R.string.upd_downloading, Updater.progress);
            else if (Updater.state == Updater.INSTALLING) label = getString(R.string.upd_installing);
            else label = getString(Updater.state == Updater.FAILED ? R.string.upd_retry : R.string.upd_install);
            LinearLayout row = ui.row();
            TextView b = ui.button(label, true, v -> { if (!busy) onUpdateClick(); });
            b.setAlpha(busy ? 0.6f : 1f);
            row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (Updater.state == Updater.FAILED) {
                row.addView(new View(this), ui.lp(ui.px(10), 1));
                row.addView(ui.button(getString(R.string.upd_github), false, v -> openUrl(Updater.PAGE)),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            }
            row.setPadding(0, ui.px(16), 0, 0);
            card.addView(row);
            updBox.addView(ui.header(getString(R.string.sec_updates)));
            updBox.addView(card);
            return;
        }
        String status = r != null && !busy && Updater.state != Updater.FAILED && Updater.state != Updater.CHECKING
                ? getString(R.string.upd_available, r.version) : updStatus();
        if (Updater.state == Updater.DOWNLOADING) status = getString(R.string.upd_downloading, Updater.progress);
        else if (Updater.state == Updater.INSTALLING) status = getString(R.string.upd_installing);
        View end;
        if (r != null && !busy) end = ui.smallButton(getString(R.string.upd_install), v -> onUpdateClick());
        else if (!busy && Updater.state != Updater.CHECKING) end = ui.smallButton(getString(R.string.upd_check), v -> Updater.check(this, true, false));
        else end = null;
        updBox.addView(ui.item(getString(R.string.upd_version, Updater.current(this)), status, end, null));
        updBox.addView(ui.divider());
        updBox.addView(switchRow(getString(R.string.opt_upd_auto), getString(R.string.opt_upd_auto_sub), Prefs.UPD_AUTO, true));
    }

    private void onUpdateClick() {
        Updater.Release r = Updater.pending(this);
        if (r == null) return;
        // without a question Android needs no permission either; with one, it has to be on first
        if (Updater.asksFirst(this) && !getPackageManager().canRequestPackageInstalls()) {
            installAfterPermission = true;
            Toast.makeText(this, R.string.upd_allow_sources, Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException e) {
                installAfterPermission = false;
                openUrl(Updater.PAGE);
            }
            return;
        }
        startUpdate();
    }

    private void startUpdate() {
        Updater.Release r = Updater.pending(this);
        if (r == null) return;
        Updater.cancelNotification(this);
        Updater.install(this, r);
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (RuntimeException ignored) {}
    }

    private void footer() {
        String v = "1.0.0";
        try {
            v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {}
        TextView t = ui.text(getString(R.string.app_name) + " " + v + "  ·  vkardin.github.io", 14, Fonts.TEXT, Ui.TEXT_DIM);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, ui.px(30), 0, ui.px(10));
        t.setOnClickListener(x -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://vkardin.github.io")));
            } catch (RuntimeException ignored) {}
        });
        list.addView(t);
        TextView credits = ui.text(getString(R.string.credits), 12, Fonts.TEXT, Ui.TEXT_DIM);
        credits.setGravity(Gravity.CENTER);
        list.addView(credits);
    }
}
