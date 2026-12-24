package id.camuse.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Updater CA Muse lewat GitHub Releases publik.
 *
 * Hanya membaca API publik GitHub, mengunduh asset APK lewat HTTPS dari
 * host GitHub, memverifikasi ukuran/SHA-256 bila tersedia, lalu menyerahkan
 * file ke installer Android. APK tidak pernah dijalankan otomatis dan
 * downgrade ditolak.
 */
final class GitHubUpdater {
    interface Listener {
        void onStatus(String message);
        void onUpdateAvailable(Release release);
        void onNoUpdate(String message);
        void onProgress(int percent, long downloaded, long total);
        void onReadyToInstall(File apk, Release release);
        void onError(String message);
    }

    static final class Release {
        String tag;
        String version;
        String notes;
        String assetName;
        String downloadUrl;
        long assetSize;
        String sha256; // boleh null bila API tidak menyediakan digest
    }

    private static final Pattern REPO_PATTERN = Pattern.compile(
            "^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)$");
    private final Activity activity;
    private final Handler main = new Handler(Looper.getMainLooper());

    GitHubUpdater(Activity activity) {
        this.activity = activity;
    }

    String installedVersion() {
        try {
            PackageInfo info = activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0);
            return info.versionName == null ? "0" : info.versionName;
        } catch (Exception e) {
            return "0";
        }
    }

    /** Terima "owner/repo" atau URL repo GitHub; hasilkan "owner/repo" atau null. */
    static String normalizeRepo(String input) {
        if (input == null) return null;
        String value = input.trim();
        value = value.replaceFirst("(?i)^https?://(www\\.)?github\\.com/", "");
        value = value.replaceFirst("(?i)^github\\.com/", "");
        value = value.replaceFirst("/+$", "");
        value = value.replaceFirst("(?i)\\.git$", "");
        Matcher matcher = REPO_PATTERN.matcher(value);
        if (!matcher.matches()) return null;
        return matcher.group(1) + "/" + matcher.group(2);
    }

    void check(String repoInput, Listener listener) {
        String repo = normalizeRepo(repoInput);
        if (repo == null) {
            listener.onError("Format repo belum benar. Isi owner/repo, "
                    + "misalnya namakamu/ca-muse, atau URL repo GitHub.");
            return;
        }
        listener.onStatus("Mengecek rilis terbaru di GitHub…");
        new Thread(() -> {
            try {
                String api = "https://api.github.com/repos/" + repo + "/releases/latest";
                JSONObject json = new JSONObject(readHttpsText(api));
                Release release = parseRelease(json);
                if (release == null) {
                    post(() -> listener.onError("Rilis terbaru tidak mempunyai asset APK. "
                            + "Unggah CA-Muse-debug.apk sebagai asset rilis."));
                    return;
                }
                int cmp = compareVersions(release.version, installedVersion());
                if (cmp > 0) {
                    post(() -> listener.onUpdateAvailable(release));
                } else if (cmp == 0) {
                    post(() -> listener.onNoUpdate("Sudah versi terbaru ("
                            + installedVersion() + ")."));
                } else {
                    post(() -> listener.onNoUpdate("Rilis GitHub (" + release.version
                            + ") lebih lama dari versi terpasang (" + installedVersion()
                            + "); downgrade ditolak."));
                }
            } catch (Exception e) {
                post(() -> listener.onError(friendlyError(e)));
            }
        }, "ca-muse-update-check").start();
    }

    void download(Release release, Listener listener) {
        listener.onStatus("Mengunduh " + release.assetName + "…");
        new Thread(() -> {
            File tmp = null;
            try {
                File dir = new File(activity.getCacheDir(), "updates");
                if (!dir.exists() && !dir.mkdirs()) {
                    throw new IllegalStateException("Folder cache update tidak bisa dibuat");
                }
                tmp = new File(dir, "CA-Muse-update.apk.tmp");
                File apk = new File(dir, "CA-Muse-update.apk");
                long downloaded = downloadHttps(release.downloadUrl, tmp, release.assetSize,
                        (done, total) -> {
                            int percent = total > 0
                                    ? (int) Math.min(100, done * 100 / total) : -1;
                            post(() -> listener.onProgress(percent, done, total));
                        });
                if (release.assetSize > 0 && downloaded != release.assetSize) {
                    throw new IllegalStateException("Ukuran APK tidak cocok dengan data GitHub");
                }
                if (release.sha256 != null && !release.sha256.isEmpty()) {
                    String actual = sha256(tmp);
                    if (!actual.equalsIgnoreCase(release.sha256)) {
                        throw new IllegalStateException(
                                "SHA-256 APK tidak cocok; unduhan dibatalkan demi keamanan");
                    }
                }
                if (apk.exists() && !apk.delete()) {
                    throw new IllegalStateException("File update lama tidak bisa diganti");
                }
                if (!tmp.renameTo(apk)) {
                    throw new IllegalStateException("File update tidak bisa disiapkan");
                }
                post(() -> listener.onReadyToInstall(apk, release));
            } catch (Exception e) {
                if (tmp != null && tmp.exists()) tmp.delete();
                post(() -> listener.onError(friendlyError(e)));
            }
        }, "ca-muse-update-download").start();
    }

    /** Buka installer Android; Android tetap meminta konfirmasi pengguna. */
    void install(File apk, Listener listener) {
        if (Build.VERSION.SDK_INT >= 26
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            listener.onStatus("Izinkan CA Muse memasang aplikasi, lalu ketuk "
                    + "Unduh & Pasang lagi.");
            Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            try {
                activity.startActivity(settings);
            } catch (Exception e) {
                listener.onError("Halaman izin pasang aplikasi tidak bisa dibuka. "
                        + "Buka Pengaturan Android > Aplikasi > CA Muse > "
                        + "Pasang aplikasi tidak dikenal, lalu izinkan.");
            }
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(activity,
                    activity.getPackageName() + ".fileprovider", apk);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
            listener.onStatus("Installer Android dibuka. Ketuk Update/Pasang untuk "
                    + "menyelesaikan; Android meminta konfirmasimu.");
        } catch (Exception e) {
            listener.onError("Installer Android tidak bisa dibuka: " + e.getMessage());
        }
    }

    private Release parseRelease(JSONObject json) throws Exception {
        Release release = new Release();
        release.tag = json.optString("tag_name", "");
        release.version = release.tag.replaceFirst("(?i)^v", "").trim();
        if (release.version.isEmpty()) return null;
        release.notes = json.optString("body", "").trim();
        JSONArray assets = json.optJSONArray("assets");
        if (assets == null) return null;
        JSONObject chosen = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null) continue;
            String name = asset.optString("name", "");
            if (!name.toLowerCase(Locale.US).endsWith(".apk")) continue;
            if (chosen == null || name.equalsIgnoreCase("CA-Muse-debug.apk")) {
                chosen = asset;
                if (name.equalsIgnoreCase("CA-Muse-debug.apk")) break;
            }
        }
        if (chosen == null) return null;
        release.assetName = chosen.optString("name", "CA-Muse-debug.apk");
        release.downloadUrl = chosen.optString("browser_download_url", "");
        release.assetSize = chosen.optLong("size", 0);
        String digest = chosen.optString("digest", "");
        if (digest.toLowerCase(Locale.US).startsWith("sha256:")) {
            release.sha256 = digest.substring("sha256:".length()).trim();
        }
        if (release.downloadUrl.isEmpty()) return null;
        return release;
    }

    private interface Progress {
        void onProgress(long downloaded, long total);
    }

    private String readHttpsText(String url) throws Exception {
        HttpURLConnection conn = openHttps(url, true);
        try {
            int code = conn.getResponseCode();
            if (code == 404) {
                throw new IllegalStateException("Repo/rilis tidak ditemukan. Pastikan repo "
                        + "publik, nama owner/repo benar, dan sudah ada rilis terbaru.");
            }
            if (code < 200 || code >= 300) {
                throw new IllegalStateException("GitHub menjawab HTTP " + code);
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) sb.append(line);
            }
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

    private long downloadHttps(String url, File target, long expectedSize,
                               Progress progress) throws Exception {
        HttpURLConnection conn = openHttps(url, true);
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IllegalStateException("Unduhan GitHub menjawab HTTP " + code);
            }
            long total = conn.getContentLengthLong();
            if (total <= 0) total = expectedSize;
            long done = 0;
            byte[] buffer = new byte[64 * 1024];
            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(target)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    done += read;
                    progress.onProgress(done, total);
                }
            }
            return done;
        } finally {
            conn.disconnect();
        }
    }

    /**
     * Ikuti redirect manual, hanya HTTPS ke host GitHub resmi:
     * api.github.com, github.com, dan host asset GitHub.
     */
    private HttpURLConnection openHttps(String url, boolean api) throws Exception {
        String current = url;
        for (int hop = 0; hop <= 5; hop++) {
            URL parsed = new URL(current);
            if (!"https".equalsIgnoreCase(parsed.getProtocol())
                    || !isAllowedGitHubHost(parsed.getHost())) {
                throw new IllegalStateException("Alamat unduhan bukan host GitHub resmi: "
                        + parsed.getHost());
            }
            HttpURLConnection conn = (HttpURLConnection) parsed.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);
            conn.setRequestProperty("User-Agent", "CA-Muse-Updater");
            if (api && "api.github.com".equalsIgnoreCase(parsed.getHost())) {
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            }
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.isEmpty()) {
                    throw new IllegalStateException("Redirect GitHub tidak mempunyai tujuan");
                }
                current = new URL(parsed, location).toString();
                continue;
            }
            return conn;
        }
        throw new IllegalStateException("Terlalu banyak redirect dari GitHub");
    }

    private boolean isAllowedGitHubHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.US);
        return h.equals("api.github.com")
                || h.equals("github.com")
                || h.equals("objects.githubusercontent.com")
                || h.equals("release-assets.githubusercontent.com");
    }

    static int compareVersions(String left, String right) {
        String[] a = left.replaceFirst("(?i)^v", "").split("[^0-9]+");
        String[] b = right.replaceFirst("(?i)^v", "").split("[^0-9]+");
        int len = Math.max(a.length, b.length);
        for (int i = 0; i < len; i++) {
            int av = i < a.length && !a[i].isEmpty() ? Integer.parseInt(a[i]) : 0;
            int bv = i < b.length && !b[i].isEmpty() ? Integer.parseInt(b[i]) : 0;
            if (av != bv) return Integer.compare(av, bv);
        }
        return 0;
    }

    private String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[64 * 1024];
        try (InputStream in = new FileInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) != -1) digest.update(buffer, 0, read);
        }
        StringBuilder sb = new StringBuilder();
        for (byte value : digest.digest()) {
            sb.append(String.format(Locale.US, "%02x", value));
        }
        return sb.toString();
    }

    private String friendlyError(Exception e) {
        String message = e.getMessage();
        if (message == null || message.isEmpty()) message = e.getClass().getSimpleName();
        return "Update gagal: " + message;
    }

    private void post(Runnable runnable) {
        main.post(runnable);
    }
}
