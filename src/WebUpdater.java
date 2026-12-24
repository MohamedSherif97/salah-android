package com.mohamed.salah;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * The page, kept current without a reinstall.
 *
 * The copy inside the APK is the floor: it is what opens when there is no
 * network, when a download is half done, and when a downloaded copy fails to
 * prove itself.
 *
 * What travels is one self-contained page, exactly the same file that is
 * packed inside the APK. It has to be one file: a WebView refuses to load a
 * module script from file://, so a downloaded page that pulls its own .js
 * files renders as an empty skeleton with no data in it. One file, inline,
 * no fetches, no surprises.
 *
 * A download only replaces the previous one after the bytes match the length
 * and the hash in the manifest, and the new copy is only trusted after the
 * page itself has said it is alive.
 */
final class WebUpdater {

    static final String BASE = "https://mohamedsherif97.github.io/salah-counter/";
    static final String MANIFEST = "app-manifest.json";
    private static final String LOCAL_PAGE = "index.html";

    private static final String PREFS = "salah";
    private static final String KEY_INSTALLED = "webVersion";
    private static final String KEY_PROVEN = "webProven";

    private WebUpdater() { }

    /** The folder the WebView should load from, or null to use the bundled copy. */
    static File activeDir(Context c) {
        File dir = new File(c.getFilesDir(), "web/current");
        return new File(dir, ".ok").exists() && new File(dir, LOCAL_PAGE).exists() ? dir : null;
    }

    static int installedVersion(Context c) {
        return prefs(c).getInt(KEY_INSTALLED, 0);
    }

    static boolean isProven(Context c) {
        return prefs(c).getInt(KEY_PROVEN, 0) == installedVersion(c);
    }

    /** Called by the page once it is actually running, not when a document loads. */
    static void markProven(Context c) {
        prefs(c).edit().putInt(KEY_PROVEN, installedVersion(c)).apply();
    }

    /** A downloaded copy that never came alive is thrown away and the floor is used again. */
    static void discard(Context c) {
        deleteTree(new File(c.getFilesDir(), "web/current"));
        deleteTree(new File(c.getFilesDir(), "web/staging"));
        prefs(c).edit().putInt(KEY_INSTALLED, 0).putInt(KEY_PROVEN, 0).apply();
    }

    /**
     * Runs on a worker thread. Silent on every failure: the floor is always there.
     *
     * The manifest is one page and its hash:
     * {"version": 20, "page": {"name": "offline.html", "bytes": 131095, "sha256": "..."}}
     */
    static void check(Context c) {
        try {
            JSONObject man = new JSONObject(get(BASE + MANIFEST + "?t=" + System.currentTimeMillis()));
            int version = man.getInt("version");
            if (version <= installedVersion(c)) return;

            JSONObject page = man.getJSONObject("page");
            String name = page.getString("name");
            long bytes = page.getLong("bytes");
            String sha = page.getString("sha256");

            byte[] data = getBytes(BASE + name + "?v=" + version);
            if (data == null || data.length != bytes) return;
            if (!sha.equals(sha256(data))) return;

            File staging = new File(c.getFilesDir(), "web/staging");
            deleteTree(staging);
            if (!staging.mkdirs()) return;

            FileOutputStream fos = new FileOutputStream(new File(staging, LOCAL_PAGE));
            fos.write(data);
            fos.close();

            fos = new FileOutputStream(new File(staging, ".ok"));
            fos.write(String.valueOf(version).getBytes("UTF-8"));
            fos.close();

            File current = new File(c.getFilesDir(), "web/current");
            deleteTree(current);
            if (!staging.renameTo(current)) return;

            prefs(c).edit().putInt(KEY_INSTALLED, version).putInt(KEY_PROVEN, 0).apply();
        } catch (Exception e) {
            // Anything wrong with the download leaves the floor exactly as it was.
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
            conn.setReadTimeout(20000);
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
}
