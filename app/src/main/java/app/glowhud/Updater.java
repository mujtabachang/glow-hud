package app.glowhud;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;

/**
 * Finds a newer version among the project's GitHub releases and installs it when the user asks for it.
 * Only the start screen uses this, so it never gets in the way of driving.
 */
final class Updater {
    private static final String SITE = "https://github.com/", API = "https://api.github.com/repos/";
    static final String PAGE = SITE + BuildConfig.REPO + "/releases/latest";
    private static final long EVERY = 12 * 3600 * 1000L, MOST = 30 << 20;

    static final class Release { String version, notes, url, sha; long size; }

    /** For the user to read. */
    private static final class Problem extends Exception { Problem(String s) { super(s); } }

    static Release found;           // newer than this app, or null
    static String note = "";
    static boolean busy;
    static Runnable changed;        // the start screen, while it shows
    private static final Handler main = new Handler(Looper.getMainLooper());

    private static void say(String s, boolean working) {
        main.post(() -> { note = s; busy = working; if (changed != null) changed.run(); });
    }

    /** Asks GitHub now and then, or at once when the user asked. */
    static void check(Context c, boolean asked) {
        if (busy) return;
        Prefs p = new Prefs(c);
        if (!asked) {
            if (!p.on("updates", true) || BuildConfig.DEBUG) { found = null; return; }
            if (found == null) found = read(p.p.getString("release", ""));
            if (Math.abs(System.currentTimeMillis() - p.p.getLong("checked", 0)) < EVERY) return;
        }
        busy = true;
        if (asked) say("Checking…", true);
        new Thread(() -> {
            String s = "", words;
            try {
                s = Net.http(API + BuildConfig.REPO + "/releases/latest", null);
                words = read(s) == null ? "You have the newest version." : "";
            } catch (IOException e) {
                words = "HTTP 404".equals(e.getMessage()) ? "No version has been published yet." : "Could not ask GitHub. Check the internet connection, or try later.";
                if (!"HTTP 404".equals(e.getMessage())) s = null;
            }
            if (s != null) {
                p.p.edit().putString("release", s).putLong("checked", System.currentTimeMillis()).apply();
                Release r = read(s);
                main.post(() -> found = r);
            }
            say(asked ? words : "", false);
        }).start();
    }

    private static Release read(String json) {
        try {
            JSONObject o = new JSONObject(json);
            Release r = new Release();
            r.version = o.getString("tag_name").replaceFirst("^[vV]", "");
            if (!Version.newer(r.version, BuildConfig.VERSION_NAME)) return null;
            r.notes = o.isNull("body") ? "" : o.optString("body").replaceAll("(?m)^#+ *|\\*\\*|\r", "").replaceAll("(?m)^[-*] ", "• ").trim();
            JSONArray files = o.getJSONArray("assets");
            for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.getJSONObject(i);
                String url = f.getString("browser_download_url"), sum = f.optString("digest");
                if (!f.getString("name").endsWith(".apk") || !url.startsWith(SITE)) continue;
                r.url = url;
                r.size = f.getLong("size");
                r.sha = sum.startsWith("sha256:") ? sum.substring(7) : null;
                return r;
            }
        } catch (Exception ignored) { }
        return null;
    }

    static void install(Activity a) {
        if (busy || found == null) return;
        Context c = a.getApplicationContext();
        Prefs p = new Prefs(c);
        if (!c.getPackageManager().canRequestPackageInstalls()) {
            // Android may restart the app when this is switched on, so remember what the user wanted.
            p.p.edit().putLong("wanted", System.currentTimeMillis()).apply();
            say("Allow Glow HUD to install apps, then come back here.", false);
            try { a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.getPackageName()))); }
            catch (Exception e) { say("This phone does not let apps update themselves. Use the download page.", false); }
            return;
        }
        p.p.edit().remove("wanted").apply();
        Release r = found;
        busy = true;
        say("Downloading…", true);
        new Thread(() -> {
            File f = new File(c.getCacheDir(), "update.apk");
            try {
                download(r, f);
                verify(c, f);
                hand(c, f);
                say("Android now asks you to confirm. The app closes while it updates; open it again afterwards.", false);
            } catch (Problem e) { say(e.getMessage(), false); }
            catch (Exception e) { say("The download did not work. Check the internet connection and try again.", false); }
            finally { f.delete(); }
        }).start();
    }

    /** Back from Android's settings: carry on if the user has just allowed installing. */
    static void resume(Activity a) {
        long at = new Prefs(a).p.getLong("wanted", 0);
        if (at != 0 && Math.abs(System.currentTimeMillis() - at) < 300000 && a.getPackageManager().canRequestPackageInstalls()) install(a);
    }

    private static void download(Release r, File to) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(r.url).openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(20000);
        h.setRequestProperty("User-Agent", "GlowHUD/1.0");
        MessageDigest sum = MessageDigest.getInstance("SHA-256");
        long got = 0;
        try {
            if (h.getResponseCode() != 200) throw new IOException("HTTP " + h.getResponseCode());
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(to)) {
                byte[] b = new byte[1 << 14];
                for (int n; (n = in.read(b)) > 0; ) {
                    if ((got += n) > MOST) throw new Problem("The download is far too large, so it was stopped.");
                    sum.update(b, 0, n);
                    out.write(b, 0, n);
                }
            }
        } finally { h.disconnect(); }
        StringBuilder hex = new StringBuilder();
        for (byte b : sum.digest()) hex.append(String.format("%02x", b));
        if (got != r.size || r.sha != null && !r.sha.equalsIgnoreCase(hex.toString()))
            throw new Problem("The download was damaged, so it was not installed. Try again.");
    }

    /** Android checks the key as well. Checking first gives a clear answer instead of an error code. */
    @SuppressWarnings("deprecation")
    private static void verify(Context c, File f) throws Exception {
        PackageManager m = c.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo mine = m.getPackageInfo(c.getPackageName(), flags), theirs = m.getPackageArchiveInfo(f.getPath(), flags);
        if (theirs == null || !mine.packageName.equals(theirs.packageName)) throw new Problem("The download is not Glow HUD, so it was not installed.");
        if (theirs.versionCode <= mine.versionCode) throw new Problem("The download is not newer than this version, so it was not installed.");
        Signature[] a = signers(mine), b = signers(theirs);
        if (a == null || b == null || !new HashSet<>(Arrays.asList(a)).equals(new HashSet<>(Arrays.asList(b))))
            throw new Problem("The download is signed with a different key than this app, so it was not installed.");
    }

    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo p) {
        if (Build.VERSION.SDK_INT < 28) return p.signatures;
        return p.signingInfo == null ? null : p.signingInfo.getApkContentsSigners();
    }

    private static void hand(Context c, File f) throws IOException {
        PackageInstaller all = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        p.setSize(f.length());
        int id = all.createSession(p);
        try (PackageInstaller.Session s = all.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("app", 0, f.length())) {
                byte[] b = new byte[1 << 14];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                s.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Answer.class), flags).getIntentSender());
        }
    }

    /** Android's answer to the install. Not open to other apps, since it starts the screen it is given. */
    public static final class Answer extends BroadcastReceiver {
        @SuppressWarnings("deprecation")
        @Override public void onReceive(Context c, Intent i) {
            int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (ask != null) c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else if (s == PackageInstaller.STATUS_FAILURE_ABORTED) say("The update was cancelled.", false);
            else if (s == PackageInstaller.STATUS_FAILURE_STORAGE) say("There is not enough space for the update.", false);
            else if (s != PackageInstaller.STATUS_SUCCESS) say("Android did not install the update. Use the download page instead.", false);
        }
    }
}
