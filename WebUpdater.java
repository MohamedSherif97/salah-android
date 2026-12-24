package com.mohamed.salah;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * The pages, kept current without a reinstall.
 *
 * The copy inside the APK is the floor: it is what opens when there is no
 * network, when a download is half done, and when a downloaded copy fails to
 * prove itself. A download only replaces the previous one after every file has
 * arrived with the right length and the right hash, and the new copy is only
 * trusted after it has loaded once.
 */
final class WebUpdater {

    static final String BASE = "https://mohamedsherif97.github.io/salah-counter/";
    static final String MANIFEST = "app-manifest.json";

    private static final String PREFS = "salah";
    private static final String KEY_INSTALLED = "webVersion";
    private static final String KEY_PROVEN = "webProven";

    private WebUpdater() { }

    /** The folder the WebView should load from, or null to use the bundled copy. */
    static File activeDir(Context c) {
        File dir = new File(c.getFilesDir(), "web/current");
        return new File(dir, ".ok").exists() && new File(dir, "index.html").exists() ? dir : null;
    }

    static int installedVersion(Context c) {
        return prefs(c).getInt(KEY_INSTALLED, 0);
    }

    static boolean isProven(Context c) {
        return prefs(c).getInt(KEY_PROVEN, 0) == installedVersion(c);
    }

    /** Called once the page has actually rendered, so a bad download is never trusted twice. */
    static void markProven(Context c) {
        prefs(c).edit().putInt(KEY_PROVEN, installedVersion(c)).apply();
    }

    /** A downloaded copy that never rendered is thrown away and the floor is used again. */
    static void discard(Context c) {
        deleteTree(new File(c.getFilesDir(), "web/current"));
        deleteTree(new File(c.getFilesDir(), "web/staging"));
        prefs(c).edit().putInt(KEY_INSTALLED, 0).putInt(KEY_PROVEN, 0).apply();
    }

    /** Runs on a worker thread. Silent on every failure: the floor is always there. */
    static void check(Context c) {
        HttpURLConnection conn = null;
        try {
            JSONObject man = new JSONObject(get(BASE + MANIFEST + "?t=" + System.currentTimeMillis()));
            int version = man.getInt("version");
            if (version <= installedVersion(c)) return;

            JSONArray files = man.getJSONArray("files");
            File staging = new File(c.getFilesDir(), "web/staging");
            deleteTree(staging);
            if (!staging.mkdirs()) return;

            for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.getJSONObject(i);
                String name = f.getString("name");
                long bytes = f.getLong("bytes");
                String sha = f.getString("sha256");

                byte[] data = getBytes(BASE + name + "?v=" + version);
                if (data == null || data.length != bytes) return;
                if (!sha.equals(sha256(data))) return;

                File out = new File(staging, name);
                File parent = out.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) return;
                FileOutputStream fos = new FileOutputStream(out);
                fos.write(data);
                fos.close();
            }

            File ok = new File(staging, ".ok");
            FileOutputStream fos = new FileOutputStream(ok);
            fos.write(String.valueOf(version).getBytes("UTF-8"));
            fos.close();

            File current = new File(c.getFilesDir(), "web/current");
            deleteTree(current);
            if (!staging.renameTo(current)) return;

            prefs(c).edit().putInt(KEY_INSTALLED, version).putInt(KEY_PROVEN, 0).apply();
        } catch (Exception e) {
            // Anything wrong with the download leaves the floor exactly as it was.
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /* ------------------------------------------------------------- plumbing */

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static byte[] getBytes(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(true);
            if (conn.getResponseCode() != 200) return null;
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String get(String url) throws Exception {
        byte[] b = getBytes(url);
        if (b == null) throw new Exception("no body");
        return new String(b, "UTF-8");
    }

    private static String sha256(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] d = md.digest(data);
        StringBuilder sb = new StringBuilder();
        for (byte x : d) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

    /** The list of files the manifest must carry, kept here so a missing one is obvious. */
    static List<String> required() {
        List<String> l = new ArrayList<>();
        l.add("index.html");
        l.add("app.js");
        l.add("prayer.js");
        l.add("adhkar.js");
        l.add("styles.css");
        l.add("manifest.webmanifest");
        return l;
    }
}
