package app.pralume.vault.security;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.webkit.WebView;

import androidx.webkit.WebViewFeature;

/**
 * Status perangkat untuk layar Keamanan: versi Android, paket+versi
 * WebView, dukungan Multi-Profile, dan tingkat kompatibilitas (tier).
 *
 * <p>Tier persis kontrak/spesifikasi:
 * D bila WebView tidak mendukung MULTI_PROFILE (Android berapa pun,
 * multi-akun fail-closed mode satu profil);
 * A API &gt;= 29 + MULTI_PROFILE;
 * B API 26-28 + MULTI_PROFILE;
 * C API 24-25 + MULTI_PROFILE.</p>
 */
public final class DeviceInfo {

    public static class Info {
        public int api;
        public String androidVersion;
        public String webViewPackage;
        public String webViewVersion;
        public boolean multiProfile;
        public String tier;
    }

    private static final String UNKNOWN = "tidak diketahui";

    private DeviceInfo() {
    }

    /**
     * Kumpulkan status perangkat. Tidak pernah melempar: kegagalan
     * membaca WebView menghasilkan nilai "tidak diketahui" dan
     * multiProfile=false (tier D, fail-closed).
     */
    public static Info collect(Context context) {
        Info info = new Info();
        info.api = Build.VERSION.SDK_INT;
        info.androidVersion = Build.VERSION.RELEASE != null
                && !Build.VERSION.RELEASE.trim().isEmpty()
                ? Build.VERSION.RELEASE
                : UNKNOWN;
        info.webViewPackage = UNKNOWN;
        info.webViewVersion = UNKNOWN;
        info.multiProfile = false;

        // WebView.getCurrentWebViewPackage() baru ada API 26+.
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                PackageInfo webViewPackage = WebView.getCurrentWebViewPackage();
                if (webViewPackage != null) {
                    if (webViewPackage.packageName != null
                            && !webViewPackage.packageName.trim().isEmpty()) {
                        info.webViewPackage = webViewPackage.packageName;
                    }
                    if (webViewPackage.versionName != null
                            && !webViewPackage.versionName.trim().isEmpty()) {
                        info.webViewVersion = webViewPackage.versionName;
                    }
                }
            } catch (Throwable ignored) {
                // WebView bisa tidak ada/nonaktif di sebagian perangkat;
                // tampilkan "tidak diketahui", jangan crash layar Keamanan.
            }
        }

        try {
            info.multiProfile = WebViewFeature.isFeatureSupported(
                    WebViewFeature.MULTI_PROFILE);
        } catch (Throwable ignored) {
            // Tanpa bukti dukungan, anggap tidak didukung (fail-closed).
            info.multiProfile = false;
        }

        if (!info.multiProfile) {
            info.tier = "D";
        } else if (info.api >= 29) {
            info.tier = "A";
        } else if (info.api >= 26) {
            info.tier = "B";
        } else {
            info.tier = "C";
        }
        return info;
    }
}
