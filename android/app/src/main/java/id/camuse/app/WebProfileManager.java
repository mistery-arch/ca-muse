package id.camuse.app;

import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebView;

import androidx.webkit.Profile;
import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.util.Locale;

/**
 * Mengelola sesi WebView terpisah per profil lokal CA Muse.
 *
 * Nama profil WebView diturunkan dari ID stabil profil lokal, bukan nama
 * tampil, sehingga edit nama tidak memindahkan sesi. Cookie tidak pernah
 * disalin antarprofil oleh aplikasi.
 */
final class WebProfileManager {
    private WebProfileManager() {}

    static boolean isMultiProfileSupported() {
        try {
            return WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static String webProfileName(String stableId) {
        String clean = stableId == null ? "" : stableId.toLowerCase(Locale.US)
                .replaceAll("[^a-z0-9_-]", "_");
        if (clean.isEmpty()) clean = "tanpa_id";
        return "ca_muse_" + clean;
    }

    /**
     * Tetapkan profil ke WebView baru. Harus dipanggil sebelum settings,
     * client, restore state, atau load URL apa pun.
     */
    static Profile attachProfile(WebView webView, String stableId) {
        Profile profile = ProfileStore.getInstance()
                .getOrCreateProfile(webProfileName(stableId));
        WebViewCompat.setProfile(webView, profile.getName());
        return profile;
    }

    /** Hapus cookie/storage/service worker profil terpisah. */
    static boolean deleteSeparateProfile(String stableId) {
        if (!isMultiProfileSupported()) return false;
        try {
            return ProfileStore.getInstance().deleteProfile(webProfileName(stableId));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Reset sesi profil terpisah. Menghapus profil adalah jalur utama;
     * bila WebView menolak karena profil masih dianggap dipakai, cookie
     * dan storage profil itu dibersihkan langsung.
     */
    static boolean resetSeparateProfile(String stableId) {
        if (!isMultiProfileSupported()) return false;
        String name = webProfileName(stableId);
        try {
            ProfileStore store = ProfileStore.getInstance();
            if (store.deleteProfile(name)) return true;
            Profile profile = store.getProfile(name);
            if (profile == null) return true;
            clearCookieAndStorage(profile.getCookieManager(), profile.getWebStorage());
            try {
                profile.getGeolocationPermissions().clearAll();
            } catch (Throwable ignored) {}
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Profil pertama hasil migrasi dari v1.1 memakai profil default lama
     * agar login yang sudah ada tidak hilang. Profil default tidak dapat
     * dihapus sebagai profil, jadi reset/hapus membersihkan isinya.
     */
    static void clearDefaultProfileSession() {
        CookieManager cookies = CookieManager.getInstance();
        clearCookieAndStorage(cookies, WebStorage.getInstance());
        if (isMultiProfileSupported()) {
            try {
                Profile profile = ProfileStore.getInstance()
                        .getProfile(Profile.DEFAULT_PROFILE_NAME);
                if (profile != null) {
                    profile.getGeolocationPermissions().clearAll();
                }
            } catch (Throwable ignored) {}
        }
    }

    private static void clearCookieAndStorage(CookieManager cookies, WebStorage storage) {
        try {
            cookies.removeAllCookies(null);
            cookies.flush();
        } catch (Throwable ignored) {}
        try {
            storage.deleteAllData();
        } catch (Throwable ignored) {}
    }
}
