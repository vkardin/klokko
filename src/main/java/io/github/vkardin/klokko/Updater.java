package io.github.vkardin.klokko;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Updates from GitHub Releases: reads latest.json of the newest release, downloads its APK, checks the
 * SHA-256 and the signing key, then hands it to the system installer.
 *
 * An install closes the app, so the automatic one ({@link UpdateJob}, Android 12+) happens only while
 * neither the settings nor the clock is on the screen. Where the phone wants a confirmation, a
 * notification leads to it.
 */
final class Updater {
    static final String FEED = "https://github.com/vkardin/klokko/releases/latest/download/latest.json";
    static final String RELEASES = "https://github.com/vkardin/klokko/releases/download/";
    static final String PAGE = "https://github.com/vkardin/klokko/releases/latest";
    static final String CH_UPDATE = "update";
    static final int ID_UPDATE = 41;
    static final long CHECK_EVERY = 6 * 3600_000L;
    /** How long a new version is trusted to install itself before the app offers it. */
    static final long PATIENCE = 48 * 3600_000L;

    static final int IDLE = 0, CHECKING = 1, LATEST = 2, AVAILABLE = 3, DOWNLOADING = 4, INSTALLING = 5, FAILED = 6;

    static volatile int state = IDLE;
    static volatile int progress;   // 0..100 while downloading
    static volatile String error;
    private static final List<Runnable> listeners = new ArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService io = Executors.newSingleThreadExecutor();

    /** Release found by the last check; stored so the card shows up without a new request. */
    static final class Release {
        String version, url, sha256, notes;
        long size;
    }

    static void listen(Runnable r) { if (!listeners.contains(r)) listeners.add(r); }

    static void unlisten(Runnable r) { listeners.remove(r); }

    private static void set(int s) {
        state = s;
        main.post(() -> {
            for (Runnable r : new ArrayList<>(listeners)) r.run();
        });
    }

    static String current(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0";
        }
    }

    /** Release newer than the installed one, from the last check, or null. */
    static Release pending(Context c) {
        String v = Prefs.str(c, Prefs.UPD_VERSION, null);
        String url = Prefs.str(c, Prefs.UPD_URL, null);
        if (v == null || url == null || compare(v, current(c)) <= 0) return null;
        Release r = new Release();
        r.version = v;
        r.url = url;
        r.sha256 = Prefs.str(c, Prefs.UPD_SHA, null);
        r.notes = Prefs.str(c, Prefs.UPD_NOTES, "");
        r.size = Prefs.get(c).getLong(Prefs.UPD_SIZE, 0);
        return r;
    }

    /** "2.10.1" > "2.9" ; a leading "v" and any "-beta" tail are ignored. */
    static int compare(String a, String b) {
        int[] x = parts(a), y = parts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? x[i] : 0, q = i < y.length ? y[i] : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    private static int[] parts(String v) {
        if (v == null) return new int[0];
        v = v.trim();
        if (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
        int dash = v.indexOf('-');
        if (dash >= 0) v = v.substring(0, dash);
        String[] s = v.split("\\.");
        int[] out = new int[s.length];
        for (int i = 0; i < s.length; i++) {
            try { out[i] = Integer.parseInt(s[i].replaceAll("[^0-9]", "")); } catch (NumberFormatException e) { out[i] = 0; }
        }
        return out;
    }

    /** A check while the app is open, at most every 6 hours unless forced. Notifies once per new version when asked. */
    static void check(Context ctx, boolean force, boolean notify) {
        final Context c = ctx.getApplicationContext();
        if (state == CHECKING || state == DOWNLOADING || state == INSTALLING) return;
        error = null;
        if (!force) {
            if (!Prefs.bool(c, Prefs.UPD_AUTO, true)) return;
            long at = Prefs.get(c).getLong(Prefs.UPD_CHECKED_AT, 0);
            long now = System.currentTimeMillis();
            if (at <= now && now - at < CHECK_EVERY) return;
        }
        set(CHECKING);
        io.execute(() -> {
            try {
                boolean newer = look(c);
                if (newer && notify && !installsItself(c, pending(c))) tell(c, pending(c));
                set(newer ? AVAILABLE : LATEST);
            } catch (Exception e) {
                error = e.getMessage();
                set(FAILED);
            }
        });
    }

    /** Reads the feed and stores what it says; true when there is a newer version for this phone. */
    private static boolean look(Context c) throws Exception {
        JSONObject j = new JSONObject(WeatherRepo.get(FEED));
        String v = j.getString("version"), url = j.getString("apk"), sha = j.getString("sha256");
        if (!url.startsWith(RELEASES) || !sha.matches("[0-9a-f]{64}")) throw new java.io.IOException("feed");
        if (Build.VERSION.SDK_INT < j.optInt("minSdk", 26)) v = current(c);
        android.content.SharedPreferences.Editor e = Prefs.get(c).edit()
                .putLong(Prefs.UPD_CHECKED_AT, System.currentTimeMillis())
                .putString(Prefs.UPD_VERSION, v)
                .putString(Prefs.UPD_URL, url)
                .putString(Prefs.UPD_SHA, sha)
                .putLong(Prefs.UPD_SIZE, j.optLong("size"))
                .putString(Prefs.UPD_NOTES, cleanNotes(j.optString("notes", "")));
        if (!v.equals(Prefs.str(c, Prefs.UPD_SEEN, null))) e.putString(Prefs.UPD_SEEN, v).putLong(Prefs.UPD_SEEN_AT, System.currentTimeMillis());
        e.apply();
        return compare(v, current(c)) > 0;
    }

    // ------------------------------------------------------------------ automatic update

    /** What this phone allows: without a question, or only through the installer's window. */
    private static boolean silent(Context c) {
        return Build.VERSION.SDK_INT >= 31 && !miui() && !Prefs.bool(c, Prefs.UPD_REFUSED, false);
    }

    /** An app may update itself without a question wherever it came from, once it is allowed to install apps. A refusal is remembered for the version. */
    private static boolean canInstallItself(Context c, Release r) {
        return silent(c) && Prefs.bool(c, Prefs.UPD_AUTO, true) && c.getPackageManager().canRequestPackageInstalls() && !r.version.equals(Prefs.str(c, Prefs.UPD_AUTO_FAILED, null));
    }

    private static boolean installsItself(Context c, Release r) {
        return r != null && canInstallItself(c, r)
                && System.currentTimeMillis() - Prefs.get(c).getLong(Prefs.UPD_SEEN_AT, 0) < PATIENCE;
    }

    /** Neither the settings nor the clock is in front of anybody. */
    private static boolean free() {
        if (SettingsActivity.resumed || StandbyActivity.visible || NoctaDream.active) return false;
        android.app.ActivityManager.RunningAppProcessInfo i = new android.app.ActivityManager.RunningAppProcessInfo();
        android.app.ActivityManager.getMyMemoryState(i);
        return i.importance > android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
    }

    private static boolean fromStore(Context c) {
        try {
            String by = Build.VERSION.SDK_INT >= 30 ? c.getPackageManager().getInstallSourceInfo(c.getPackageName()).getInstallingPackageName()
                    : c.getPackageManager().getInstallerPackageName(c.getPackageName());
            return "com.android.vending".equals(by);
        } catch (Exception e) {
            return false;
        }
    }

    /** Four times a day from {@link UpdateJob}: installs a new version or, where the phone wants a confirmation, tells about it. */
    static void auto(Context c, Runnable done) {
        io.execute(() -> {
            try {
                if (!fromStore(c) && Prefs.bool(c, Prefs.UPD_AUTO, true) && free() && look(c)) {
                    Release r = pending(c);
                    if (r != null && !canInstallItself(c, r)) tell(c, r);
                    else if (r != null) {
                        File f = fetch(c, r, false);
                        if (free()) session(c, f, true);
                    }
                }
            } catch (Exception ignored) {
                // no connection or no space: the next run tries again, nobody has to know
            } finally {
                done.run();
            }
        });
    }

    private static void tell(Context c, Release r) {
        if (r.version.equals(Prefs.str(c, Prefs.UPD_TOLD, null))) return;
        Prefs.get(c).edit().putString(Prefs.UPD_TOLD, r.version).apply();
        notifyNew(c, r.version);
    }

    /** After an update: one started by hand threw the user out of the app, a notification is the way back. */
    static void updated(Context c) {
        cancelNotification(c);
        boolean byHand = System.currentTimeMillis() - Prefs.get(c).getLong(Prefs.UPD_BY_HAND, 0) < 600_000L;
        Prefs.get(c).edit().remove(Prefs.UPD_BY_HAND).remove(Prefs.UPD_SESSION).remove(Prefs.UPD_AUTO_FAILED).apply();
        if (byHand) post(c, c.getString(R.string.upd_done, current(c)), c.getString(R.string.upd_done_tap));
    }

    /** Release notes as plain lines: markdown stars and backticks dropped, wrapped lines joined. */
    static String cleanNotes(String md) {
        StringBuilder out = new StringBuilder();
        for (String line : md.replace("\r", "").split("\n")) {
            String t = line.trim().replace("**", "").replace("`", "");
            if (t.isEmpty()) continue;
            if (t.startsWith("- ") || t.startsWith("* ")) {
                if (out.length() > 0) out.append('\n');
                out.append("• ").append(t.substring(2));
            } else if (t.startsWith("#")) {
                continue;
            } else {
                if (out.length() > 0) out.append(out.charAt(out.length() - 1) == '\n' ? "" : " ");
                out.append(t);
            }
        }
        return out.toString();
    }

    private static void post(Context c, String title, String text) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    != PackageManager.PERMISSION_GRANTED) return;
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(CH_UPDATE, c.getString(R.string.ch_update), NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(true);
            nm.createNotificationChannel(ch);
            Intent i = new Intent(c, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(c, 7, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new Notification.Builder(c, CH_UPDATE)
                    .setSmallIcon(R.drawable.ic_tile)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build();
            nm.notify(ID_UPDATE, n);
        } catch (RuntimeException ignored) {
        }
    }

    /** System install dialog that could not be shown while the app was in the background. */
    static volatile Intent pendingConfirm;

    /** Shows the waiting install dialog; called when the settings screen comes back. */
    static void resumeConfirm(android.app.Activity a) {
        Intent confirm = pendingConfirm;
        if (confirm == null) return;
        pendingConfirm = null;
        cancelNotification(a);
        try {
            a.startActivity(confirm);
        } catch (RuntimeException e) {
            error = e.getMessage();
            set(FAILED);
        }
    }

    private static void notifyReady(Context c) {
        String v = Prefs.str(c, Prefs.UPD_VERSION, "");
        post(c, c.getString(R.string.upd_ready, v), c.getString(R.string.upd_tap_install));
    }

    private static void notifyNew(Context c, String v) {
        post(c, c.getString(R.string.upd_available, v), c.getString(R.string.upd_tap));
    }

    static void cancelNotification(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(ID_UPDATE);
    }

    // ------------------------------------------------------------------ download and install

    /** Downloads, verifies and installs. The caller makes sure unknown sources are allowed first. */
    static void install(Context ctx, Release r) {
        final Context c = ctx.getApplicationContext();
        if (state == DOWNLOADING || state == INSTALLING) return;
        progress = 0;
        error = null;
        set(DOWNLOADING);
        io.execute(() -> {
            try {
                File f = fetch(c, r, true);
                set(INSTALLING);
                session(c, f, false);
            } catch (Exception e) {
                error = e.getMessage();
                set(FAILED);
            }
        });
    }

    private static File file(Context c, Release r) {
        return new File(new File(c.getCacheDir(), "update"), "Klokko-" + r.version + ".apk");
    }

    /** The checked APK of a release: already in the cache or downloaded now. */
    private static File fetch(Context c, Release r, boolean shown) throws Exception {
        File f = file(c, r), dir = f.getParentFile();
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("no cache dir");
            File[] old = dir.listFiles();
            if (old != null) for (File o : old) if (!o.equals(f)) o.delete();
            if (!(f.isFile() && r.sha256 != null && r.sha256.equalsIgnoreCase(sha256(f)))) download(r, f, shown);
            verify(c, f, r);
            return f;
        } catch (Exception e) {
            f.delete();
            throw e;
        }
    }

    private static void download(Release r, File f, boolean shown) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(r.url).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(20000);
        h.setRequestProperty("User-Agent", WeatherRepo.UA);
        try {
            int code = h.getResponseCode();
            if (code != 200) throw new java.io.IOException("HTTP " + code);
            long total = h.getContentLengthLong() > 0 ? h.getContentLengthLong() : r.size;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            long got = 0;
            int lastPct = -1;
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    md.update(buf, 0, n);
                    got += n;
                    if (shown && total > 0) {
                        int pct = (int) Math.min(100, got * 100 / total);
                        if (pct != lastPct) {
                            lastPct = pct;
                            progress = pct;
                            set(DOWNLOADING);
                        }
                    }
                }
            }
            if (r.size > 0 && got != r.size) throw new java.io.IOException("size");
            if (r.sha256 != null && !r.sha256.equalsIgnoreCase(hex(md.digest()))) throw new java.io.IOException("checksum");
        } finally {
            h.disconnect();
        }
    }

    /** Same package, newer version, same signing key as the installed app. */
    @SuppressWarnings("deprecation")
    private static void verify(Context c, File f, Release r) throws Exception {
        PackageManager pm = c.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo apk = pm.getPackageArchiveInfo(f.getPath(), flags);
        PackageInfo me = pm.getPackageInfo(c.getPackageName(), flags);
        // some Android builds cannot read archives here; the installer itself still checks all of this
        if (apk == null) return;
        if (!c.getPackageName().equals(apk.packageName)) throw new java.io.IOException("package");
        long newCode = Build.VERSION.SDK_INT >= 28 ? apk.getLongVersionCode() : apk.versionCode;
        long myCode = Build.VERSION.SDK_INT >= 28 ? me.getLongVersionCode() : me.versionCode;
        if (newCode <= myCode) throw new java.io.IOException("version");
        Signature[] a = signers(apk), b = signers(me);
        if (a.length > 0 && b.length > 0 && !Arrays.equals(a, b)) throw new java.io.IOException("signature");
    }

    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo p) {
        Signature[] s;
        if (Build.VERSION.SDK_INT >= 28 && p.signingInfo != null) {
            s = p.signingInfo.hasMultipleSigners() ? p.signingInfo.getApkContentsSigners() : p.signingInfo.getSigningCertificateHistory();
            // the newest certificate is what matters for an update
            if (!p.signingInfo.hasMultipleSigners() && s != null && s.length > 0) s = new Signature[]{s[s.length - 1]};
        } else {
            s = p.signatures;
        }
        return s == null ? new Signature[0] : s;
    }

    private static Boolean miui;

    /**
     * MIUI and HyperOS abort a session that asks to install without the user; there the installer's window
     * is always shown. Other firmware on the same phones updates like any Android.
     */
    private static boolean miui() {
        if (miui != null) return miui;
        boolean xiaomi = false;
        for (String s : new String[]{Build.MANUFACTURER, Build.BRAND}) {
            if (s.equalsIgnoreCase("xiaomi") || s.equalsIgnoreCase("redmi") || s.equalsIgnoreCase("poco")) xiaomi = true;
        }
        if (xiaomi) {
            try {
                java.lang.reflect.Method get = Class.forName("android.os.SystemProperties").getMethod("get", String.class);
                xiaomi = !((String) get.invoke(null, "ro.miui.ui.version.name")).isEmpty()
                        || !((String) get.invoke(null, "ro.mi.os.version.name")).isEmpty();
            } catch (Exception ignored) {
                // the firmware does not say: count it as MIUI
            }
        }
        return miui = xiaomi;
    }

    private static void session(Context c, File f, boolean background) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        params.setSize(f.length());
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(silent(c) ? PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED : PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        int id = pi.createSession(params);
        // written down before the commit: the install ends this process
        android.content.SharedPreferences.Editor e = Prefs.get(c).edit();
        if (background) e.putInt(Prefs.UPD_SESSION, id); else e.remove(Prefs.UPD_SESSION).putLong(Prefs.UPD_BY_HAND, System.currentTimeMillis());
        e.commit();
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("base.apk", 0, f.length())) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent i = new Intent(c, Result.class);
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent done = PendingIntent.getBroadcast(c, id, i, fl);
            s.commit(done.getIntentSender());
        }
    }

    static String sha256(File f) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            return hex(md.digest());
        } catch (Exception e) {
            return "";
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x & 0xFF));
        return sb.toString();
    }

    /** Installer callback: shows the system confirmation, or reports the outcome. */
    public static final class Result extends BroadcastReceiver {
        @SuppressWarnings("deprecation")
        @Override public void onReceive(Context c, Intent i) {
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            // the phone refused to install without a question: from now on it is asked in the installer's window
            boolean refused = msg != null && msg.contains("INSTALL_FAILED_ABORTED") && msg.contains("Permission denied") && silent(c);
            if (refused) Prefs.get(c).edit().putBoolean(Prefs.UPD_REFUSED, true).apply();
            int id = i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -2);
            if (status != PackageInstaller.STATUS_SUCCESS && id == Prefs.get(c).getInt(Prefs.UPD_SESSION, -1)) {
                // the automatic update did not go through: drop it and tell about the version
                try { c.getPackageManager().getPackageInstaller().abandonSession(id); } catch (RuntimeException ignored) {}
                Release r = pending(c);
                Prefs.get(c).edit().remove(Prefs.UPD_SESSION).putString(Prefs.UPD_AUTO_FAILED, r != null ? r.version : null).apply();
                if (r != null) tell(c, r);
                return;
            }
            if (refused) {
                Release r = pending(c);
                if (r != null && file(c, r).isFile()) {
                    try {
                        session(c, file(c, r), false);
                        return;
                    } catch (Exception ignored) {}
                }
            }
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm == null) {
                    set(FAILED);
                    return;
                }
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (SettingsActivity.resumed) {
                    try {
                        c.startActivity(confirm);
                        return;
                    } catch (RuntimeException ignored) {
                    }
                }
                // the app is in the background, where Android blocks the dialog: wait for the user to come back
                pendingConfirm = confirm;
                notifyReady(c);
            } else if (status == PackageInstaller.STATUS_SUCCESS) {
                pendingConfirm = null;
                set(IDLE);
            } else {
                // cancelled by the user or refused by the system; the file stays for a retry
                pendingConfirm = null;
                error = status == PackageInstaller.STATUS_FAILURE_ABORTED ? null : msg;
                set(status == PackageInstaller.STATUS_FAILURE_ABORTED ? AVAILABLE : FAILED);
            }
        }
    }

    private Updater() {}
}
