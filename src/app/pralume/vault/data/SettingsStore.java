package app.pralume.vault.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pengaturan aplikasi di satu berkas prefs tunggal {@code pralume_settings}
 * (berkas yang sama dipakai pilihan bahasa di ui.Lang).
 *
 * <p>Log domain bersifat opsional dan mati secara default. Bila menyala,
 * yang dicatat hanya nama host bersih -- tidak pernah URL lengkap, query,
 * isi halaman, atau kredensial -- untuk membuktikan rantai login di
 * perangkat. Maksimum 200 entri, entri tertua dibuang.</p>
 */
public class SettingsStore {

    private static final String PREFS_NAME = "pralume_settings";

    private static final String KEY_APP_LOCK = "app_lock_enabled";
    private static final String KEY_META_LOGIN = "meta_login_allowed";
    private static final String KEY_BLOCK_WEBRTC = "block_webrtc";
    private static final String KEY_DOMAIN_LOG_ENABLED = "domain_log_enabled";
    private static final String KEY_DOMAIN_LOG = "domain_log";
    private static final String KEY_ACTIVE_PROFILE = "active_profile_id";
    private static final String KEY_THEME = "theme_id";
    private static final String KEY_BATTERY_MODE = "battery_mode";
    private static final String KEY_AUTO_OPEN_LAST = "auto_open_last";
    private static final String KEY_RESTORE_LAST_PAGE = "restore_last_page";
    private static final String KEY_TOOL_DESKTOP = "tool_desktop_mode";
    private static final String KEY_TOOL_JS = "tool_javascript";
    private static final String KEY_TOOL_IMAGES = "tool_images";
    private static final String KEY_TOOL_FORCE_DARK = "tool_force_dark";
    private static final String KEY_TOOL_COOKIE3 = "tool_cookie_third";
    private static final String KEY_TOOL_AUTOPLAY = "tool_autoplay";
    private static final String KEY_TOOL_DATA_SAVER = "tool_data_saver";
    private static final String KEY_TOOL_BLOCK_POPUP = "tool_block_popup";

    private static final int MAX_DOMAIN_LOG = 200;

    private final SharedPreferences prefs;

    public SettingsStore(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("Context tidak boleh null");
        }
        Context app = context.getApplicationContext();
        this.prefs = (app != null ? app : context)
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Kunci aplikasi (biometrik/kredensial perangkat). Default menyala. */
    public boolean appLockEnabled() {
        try {
            return prefs.getBoolean(KEY_APP_LOCK, true);
        } catch (RuntimeException e) {
            return true;
        }
    }

    public void setAppLockEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_APP_LOCK, enabled).apply();
    }

    /**
     * Izin membuka facebook.com &amp; instagram.com di dalam profil.
     * Default mati; host inti muse.ai/auth.meta.com selalu internal
     * terlepas dari sakelar ini (diatur NavigationPolicy).
     */
    public boolean metaLoginAllowed() {
        try {
            return prefs.getBoolean(KEY_META_LOGIN, false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public void setMetaLoginAllowed(boolean allowed) {
        prefs.edit().putBoolean(KEY_META_LOGIN, allowed).apply();
    }

    /**
     * Blokir WebRTC agar IP lokal WiFi/HP tidak bocor ke halaman lewat
     * kandidat ICE. Default menyala (terblokir); matikan hanya bila
     * panggilan suara/video di halaman web benar-benar dibutuhkan.
     * IP publik tetap terlihat situs apa adanya -- ini bukan proxy
     * dan bukan penyembunyi IP.
     */
    public boolean blockWebRtc() {
        try {
            return prefs.getBoolean(KEY_BLOCK_WEBRTC, true);
        } catch (RuntimeException e) {
            return true;
        }
    }

    public void setBlockWebRtc(boolean block) {
        prefs.edit().putBoolean(KEY_BLOCK_WEBRTC, block).apply();
    }

    // Tools WebView profesional. Default: desktop mati, JS menyala,
    // gambar menyala, force dark mati.
    public boolean toolDesktopMode() {
        return prefs.getBoolean(KEY_TOOL_DESKTOP, false);
    }

    public boolean toolJavaScript() {
        return prefs.getBoolean(KEY_TOOL_JS, true);
    }

    public boolean toolImages() {
        return prefs.getBoolean(KEY_TOOL_IMAGES, true);
    }

    public boolean toolForceDark() {
        return prefs.getBoolean(KEY_TOOL_FORCE_DARK, false);
    }

    public boolean toolCookieThird() {
        return prefs.getBoolean(KEY_TOOL_COOKIE3, true);
    }

    public boolean toolAutoplay() {
        return prefs.getBoolean(KEY_TOOL_AUTOPLAY, true);
    }

    public boolean toolDataSaver() {
        return prefs.getBoolean(KEY_TOOL_DATA_SAVER, false);
    }

    public boolean toolBlockPopup() {
        return prefs.getBoolean(KEY_TOOL_BLOCK_POPUP, false);
    }

    public void setWebTool(String tool, boolean v) {
        String key;
        if ("desktop".equals(tool)) {
            key = KEY_TOOL_DESKTOP;
        } else if ("js".equals(tool)) {
            key = KEY_TOOL_JS;
        } else if ("images".equals(tool)) {
            key = KEY_TOOL_IMAGES;
        } else if ("cookie3".equals(tool)) {
            key = KEY_TOOL_COOKIE3;
        } else if ("autoplay".equals(tool)) {
            key = KEY_TOOL_AUTOPLAY;
        } else if ("datasaver".equals(tool)) {
            key = KEY_TOOL_DATA_SAVER;
        } else if ("popup".equals(tool)) {
            key = KEY_TOOL_BLOCK_POPUP;
        } else {
            key = KEY_TOOL_FORCE_DARK;
        }
        prefs.edit().putBoolean(key, v).apply();
    }

    /** Catat nama host yang dikunjungi. Default mati. */
    public boolean domainLogEnabled() {
        try {
            return prefs.getBoolean(KEY_DOMAIN_LOG_ENABLED, false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public void setDomainLogEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_DOMAIN_LOG_ENABLED, enabled).apply();
    }

    /**
     * Catat satu host bersih ke log domain. Tidak melakukan apa pun bila
     * log mati atau host tidak valid (mengandung skema, path, port,
     * kredensial, spasi, dsb). Dedup berurutan: host yang sama persis
     * dengan entri terakhir tidak dicatat ulang. Maksimum 200 entri,
     * yang tertua dibuang.
     */
    public synchronized void addDomain(String host) {
        if (!domainLogEnabled()) {
            return;
        }
        String clean = cleanHost(host);
        if (clean == null) {
            return;
        }
        List<String> log = domainLog();
        if (!log.isEmpty() && log.get(log.size() - 1).equals(clean)) {
            return;
        }
        log.add(clean);
        while (log.size() > MAX_DOMAIN_LOG) {
            log.remove(0);
        }
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < log.size(); i++) {
            if (i > 0) {
                joined.append('\n');
            }
            joined.append(log.get(i));
        }
        prefs.edit().putString(KEY_DOMAIN_LOG, joined.toString()).apply();
    }

    /** Daftar host tercatat, urut dari yang tertua ke terbaru. */
    public List<String> domainLog() {
        List<String> result = new ArrayList<>();
        String stored;
        try {
            stored = prefs.getString(KEY_DOMAIN_LOG, null);
        } catch (RuntimeException e) {
            return result;
        }
        if (stored == null || stored.isEmpty()) {
            return result;
        }
        for (String line : stored.split("\n")) {
            String host = line.trim();
            if (!host.isEmpty()) {
                result.add(host);
            }
        }
        return result;
    }

    public void clearDomainLog() {
        prefs.edit().remove(KEY_DOMAIN_LOG).apply();
    }

    /** Id profil aktif terakhir, atau null bila belum ada. */
    public String activeProfileId() {
        String id;
        try {
            id = prefs.getString(KEY_ACTIVE_PROFILE, null);
        } catch (RuntimeException e) {
            return null;
        }
        if (id == null || id.trim().isEmpty()) {
            return null;
        }
        return id;
    }

    public void setActiveProfileId(String id) {
        if (id == null || id.trim().isEmpty()) {
            prefs.edit().remove(KEY_ACTIVE_PROFILE).apply();
        } else {
            prefs.edit().putString(KEY_ACTIVE_PROFILE, id).apply();
        }
    }

    /** Id palet tema warna (ui.Theme). Default "samudra" (Biru Samudra). */
    public String themeId() {
        String id;
        try {
            id = prefs.getString(KEY_THEME, "samudra");
        } catch (RuntimeException e) {
            return "samudra";
        }
        return (id == null || id.trim().isEmpty()) ? "samudra" : id;
    }

    public void setThemeId(String id) {
        // commit (bukan apply) agar pilihan tema tidak hilang bila aplikasi
        // langsung ditutup sesudah memilih.
        prefs.edit().putString(KEY_THEME,
                (id == null || id.trim().isEmpty()) ? "samudra" : id).commit();
    }

    /** Mode baterai: "irit", "seimbang" (default), atau "performa". */
    public String batteryMode() {
        try {
            String mode = prefs.getString(KEY_BATTERY_MODE, "seimbang");
            if ("irit".equals(mode) || "performa".equals(mode)) {
                return mode;
            }
            return "seimbang";
        } catch (RuntimeException e) {
            return "seimbang";
        }
    }

    public void setBatteryMode(String mode) {
        String clean = ("irit".equals(mode) || "performa".equals(mode))
                ? mode : "seimbang";
        prefs.edit().putString(KEY_BATTERY_MODE, clean).apply();
    }

    /** Buka profil terakhir otomatis saat aplikasi dibuka. Default mati. */
    public boolean autoOpenLast() {
        try {
            return prefs.getBoolean(KEY_AUTO_OPEN_LAST, false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public void setAutoOpenLast(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_OPEN_LAST, enabled).apply();
    }

    /**
     * Pulihkan halaman muse.ai terakhir sesudah aplikasi dibunuh.
     * Yang disimpan hanya path (tanpa query/fragment/token). Default menyala.
     */
    public boolean restoreLastPage() {
        try {
            return prefs.getBoolean(KEY_RESTORE_LAST_PAGE, true);
        } catch (RuntimeException e) {
            return true;
        }
    }

    public void setRestoreLastPage(boolean enabled) {
        prefs.edit().putBoolean(KEY_RESTORE_LAST_PAGE, enabled).apply();
        if (!enabled) {
            // Matikan = hapus semua path tersimpan, bukan sekadar berhenti.
            SharedPreferences.Editor editor = prefs.edit();
            for (String key : prefs.getAll().keySet()) {
                if (key.startsWith("profile_last_path_")) {
                    editor.remove(key);
                }
            }
            editor.apply();
        }
    }

    private static String profileKey(String prefix, String profileId) {
        return prefix + (profileId == null ? "" : profileId);
    }

    public boolean profilePinned(String profileId) {
        try {
            return profileId != null
                    && prefs.getBoolean(profileKey("profile_pinned_", profileId), false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public void setProfilePinned(String profileId, boolean pinned) {
        if (profileId == null) {
            return;
        }
        prefs.edit().putBoolean(profileKey("profile_pinned_", profileId), pinned).apply();
    }

    public long profileLastOpenedAt(String profileId) {
        try {
            return profileId == null ? 0L
                    : prefs.getLong(profileKey("profile_last_opened_", profileId), 0L);
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    public void setProfileLastOpenedAt(String profileId, long whenMs) {
        if (profileId == null) {
            return;
        }
        prefs.edit().putLong(profileKey("profile_last_opened_", profileId), whenMs).apply();
    }

    /** Path muse.ai terakhir (mis. "/chat/abc"), atau null. */
    public String profileLastPath(String profileId) {
        try {
            if (profileId == null || !restoreLastPage()) {
                return null;
            }
            String path = prefs.getString(
                    profileKey("profile_last_path_", profileId), null);
            if (path == null || !path.startsWith("/") || path.contains("?")
                    || path.contains("#") || path.contains("://")) {
                return null;
            }
            return path;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public void setProfileLastPath(String profileId, String path) {
        if (profileId == null || path == null || !restoreLastPage()) {
            return;
        }
        if (!path.startsWith("/") || path.contains("?") || path.contains("#")
                || path.contains("://") || path.length() > 512) {
            return;
        }
        prefs.edit().putString(profileKey("profile_last_path_", profileId), path).apply();
    }

    /** Zoom teks per profil, 80-150 persen. Default 100. */
    public int profileTextZoom(String profileId) {
        try {
            int zoom = profileId == null ? 100
                    : prefs.getInt(profileKey("profile_text_zoom_", profileId), 100);
            return Math.max(80, Math.min(150, zoom));
        } catch (RuntimeException e) {
            return 100;
        }
    }

    public void setProfileTextZoom(String profileId, int zoom) {
        if (profileId == null) {
            return;
        }
        prefs.edit().putInt(profileKey("profile_text_zoom_", profileId),
                Math.max(80, Math.min(150, zoom))).apply();
    }

    /** Hapus semua preferensi per-profil saat profil dihapus. */
    public void clearProfilePrefs(String profileId) {
        if (profileId == null) {
            return;
        }
        prefs.edit()
                .remove(profileKey("profile_pinned_", profileId))
                .remove(profileKey("profile_last_opened_", profileId))
                .remove(profileKey("profile_last_path_", profileId))
                .remove(profileKey("profile_text_zoom_", profileId))
                .apply();
    }

    /**
     * Normalisasi + validasi host: huruf kecil, tanpa titik akhir, hanya
     * karakter nama host [a-z0-9.-], tanpa label kosong, tanpa awalan/
     * akhiran titik atau strip. Mengembalikan null bila tidak bersih --
     * apa pun yang mirip URL lengkap ditolak, bukan dipotong diam-diam.
     */
    private static String cleanHost(String host) {
        if (host == null) {
            return null;
        }
        String clean = host.trim().toLowerCase(Locale.ROOT);
        while (clean.endsWith(".")) {
            clean = clean.substring(0, clean.length() - 1);
        }
        if (clean.isEmpty() || clean.length() > 253) {
            return null;
        }
        if (clean.startsWith(".") || clean.startsWith("-")
                || clean.endsWith("-") || clean.contains("..")
                || clean.contains(".-") || clean.contains("-.")) {
            return null;
        }
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '.' || c == '-';
            if (!ok) {
                return null;
            }
        }
        return clean;
    }
}
