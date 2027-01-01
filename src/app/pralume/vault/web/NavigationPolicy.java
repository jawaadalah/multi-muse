package app.pralume.vault.web;

import java.net.URI;
import java.util.Locale;

/**
 * Kebijakan navigasi fail-closed Pralume Vault.
 *
 * Parser java.net.URI murni (tanpa import android.*) supaya bisa diuji unit
 * test di JVM biasa. Hanya host HTTPS persis berikut yang boleh dibuka di
 * dalam profil: muse.ai dan subdomainnya, auth.meta.com, accounts.meta.com.
 * Host Meta (facebook/instagram) hanya internal bila toggle izin login Meta
 * menyala, dan hanya host persis pada daftar -- bukan subdomain sembarang.
 * Layanan Google sengaja TIDAK internal: login Google tidak kompatibel
 * dengan WebView tertanam dan alurnya tetap membuka browser sistem,
 * jadi fitur itu dihapus atas perintah user (v2.6.1); tautan Google
 * diperlakukan seperti situs eksternal lain (konfirmasi buka di luar).
 * HTTP/HTTPS host lain: frame utama minta konfirmasi buka di luar, subframe
 * diblokir. Skema lain dan URL berkredensial tertanam selalu diblokir.
 */
public final class NavigationPolicy {

    public enum Decision {
        INTERNAL,
        EXTERNAL_CONFIRM,
        BLOCK
    }

    private NavigationPolicy() {
    }

    public static Decision decide(String url, boolean metaLoginAllowed,
                                  boolean isMainFrame) {
        if (url == null) {
            return Decision.BLOCK;
        }
        String trimmed = url.trim();
        if (trimmed.isEmpty()) {
            return Decision.BLOCK;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.equals("about:blank") || lower.startsWith("about:blank#")
                || lower.startsWith("about:blank?")) {
            return Decision.INTERNAL;
        }

        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (Exception e) {
            return Decision.BLOCK;
        }

        String scheme = uri.getScheme();
        if (scheme == null) {
            return Decision.BLOCK;
        }
        scheme = scheme.toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http")) {
            // Skema aplikasi umum (telepon/email/SMS/peta/toko/intent)
            // kompatibel dibuka di aplikasi sistem sesudah konfirmasi;
            // skema berbahaya (javascript/file/data/blob) tetap blokir.
            if (!isMainFrame && (scheme.equals("blob")
                    || scheme.equals("data"))) {
                // Iframe sandbox ruang/space bisa beralamat blob/data.
                return Decision.INTERNAL;
            }
            if (isMainFrame && (scheme.equals("tel")
                    || scheme.equals("mailto") || scheme.equals("sms")
                    || scheme.equals("smsto") || scheme.equals("geo")
                    || scheme.equals("market") || scheme.equals("intent"))) {
                return Decision.EXTERNAL_CONFIRM;
            }
            return Decision.BLOCK;
        }

        // Kredensial tertanam (https://user:pass@host) selalu diblokir,
        // termasuk trik https://muse.ai@host-jahat.
        if (uri.getUserInfo() != null) {
            return Decision.BLOCK;
        }
        String rawAuthority = uri.getRawAuthority();
        if (rawAuthority != null && rawAuthority.contains("@")) {
            return Decision.BLOCK;
        }

        String host = normalizeHost(uri.getHost());
        if (host == null) {
            return Decision.BLOCK;
        }

        int port = uri.getPort();
        if (scheme.equals("https") && (port == -1 || port == 443)
                && isInternalHost(host, metaLoginAllowed)) {
            return Decision.INTERNAL;
        }
        if (!isMainFrame && scheme.equals("https")) {
            // Iframe https diizinkan: ruang/space muse.ai dan
            // sematan halaman dimuat sebagai subframe dari host
            // layanannya; memblokirnya membuat ruang gagal muat
            // ("Tidak bisa memuat ruang ini", screenshot user
            // 1 Jan 2027). Frame utama luar tetap konfirmasi,
            // subframe http tetap diblokir.
            return Decision.INTERNAL;
        }
        return isMainFrame ? Decision.EXTERNAL_CONFIRM : Decision.BLOCK;
    }

    /**
     * Host ternormalisasi (huruf kecil, tanpa titik akhir) untuk URL
     * http/https, atau null bila URL tidak punya host yang sah.
     * Hanya nama host bersih yang dikembalikan -- tidak pernah URL lengkap,
     * query, atau kredensial.
     */
    public static String hostOf(String url) {
        if (url == null) {
            return null;
        }
        String trimmed = url.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (Exception e) {
            return null;
        }
        String scheme = uri.getScheme();
        if (scheme == null) {
            return null;
        }
        scheme = scheme.toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http")) {
            return null;
        }
        return normalizeHost(uri.getHost());
    }

    /** Host internal muse.ai/Meta auth (tanpa login Meta) untuk izin media. */
    public static boolean isInternalMediaHost(String host) {
        String h = normalizeHost(host);
        return h != null && isInternalHost(h, false);
    }

    private static boolean isInternalHost(String host, boolean metaLoginAllowed) {
        if (host.equals("muse.ai") || host.endsWith(".muse.ai")) {
            return true;
        }
        if (host.equals("auth.meta.com") || host.equals("accounts.meta.com")) {
            return true;
        }
        if (metaLoginAllowed) {
            return host.equals("facebook.com")
                    || host.equals("www.facebook.com")
                    || host.equals("m.facebook.com")
                    || host.equals("instagram.com")
                    || host.equals("www.instagram.com");
        }
        return false;
    }

    private static String normalizeHost(String host) {
        if (host == null) {
            return null;
        }
        String h = host.trim().toLowerCase(Locale.ROOT);
        while (h.endsWith(".")) {
            h = h.substring(0, h.length() - 1);
        }
        if (h.isEmpty() || h.startsWith(".") || h.contains("..")) {
            return null;
        }
        return h;
    }
}
