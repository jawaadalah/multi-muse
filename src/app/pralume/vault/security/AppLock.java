package app.pralume.vault.security;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;

/**
 * Kunci aplikasi: gerbang akses memakai biometrik / kredensial perangkat
 * yang sudah diatur user di Android. Tanpa PIN buatan sendiri.
 *
 * <p>Batas jujur: ini gerbang akses di depan aplikasi, BUKAN enkripsi
 * ulang atas cookie/data WebView.</p>
 *
 * <p>Jalur per API:
 * API &gt;= 30 -- BiometricPrompt framework dengan
 * setAllowedAuthenticators(BIOMETRIC_WEAK | DEVICE_CREDENTIAL);
 * API 28-29 -- BiometricPrompt framework dengan
 * setDeviceCredentialAllowed(true);
 * API &lt; 28 -- KeyguardManager.createConfirmDeviceCredentialIntent lewat
 * startActivityForResult({@link #REQ_KEYGUARD}), hasil diteruskan
 * koordinator ke {@link #handleActivityResult(int, int)}.</p>
 *
 * <p>Semua kegagalan dilaporkan lewat {@link Callback#onFailed(String)}
 * dengan pesan Bahasa Indonesia; kelas ini tidak pernah crash.</p>
 */
public final class AppLock {

    public interface Callback {
        void onUnlocked();

        void onFailed(String msg);
    }

    public static final int REQ_KEYGUARD = 4711;

    /** Callback menunggu hasil keyguard (jalur API &lt; 28 / fallback). */
    private static volatile Callback pendingKeyguardCallback;
    private static volatile long pendingKeyguardSinceMs;

    private AppLock() {
    }

    /**
     * True bila perangkat punya kunci layar (PIN/pola/sandi/biometrik
     * yang terikat kredensial). Berlaku juga API &lt; 28 lewat jalur
     * keyguard. Tanpa kunci layar, prompt tidak bisa membuktikan apa pun
     * sehingga pemanggil sebaiknya menampilkan penjelasan, bukan
     * berpura-pura terkunci.
     */
    public static boolean canUse(Context context) {
        if (context == null) {
            return false;
        }
        try {
            KeyguardManager keyguard = (KeyguardManager) context
                    .getSystemService(Context.KEYGUARD_SERVICE);
            return keyguard != null && keyguard.isDeviceSecure();
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * Minta verifikasi biometrik/kredensial perangkat. Tepat satu dari
     * onUnlocked/onFailed dipanggil untuk kegagalan terminal; percobaan
     * biometrik yang salah sesaat (prompt masih terbuka) bukan kegagalan
     * terminal dan tidak memanggil callback.
     */
    public static void prompt(Activity activity, Callback cb) {
        if (cb == null) {
            return;
        }
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            cb.onFailed("Layar aplikasi tidak siap untuk membuka kunci.");
            return;
        }
        if (!canUse(activity)) {
            cb.onFailed("Kunci layar perangkat belum diatur. Aktifkan "
                    + "PIN/pola/sandi atau biometrik di Pengaturan Android dulu.");
            return;
        }

        if (Build.VERSION.SDK_INT >= 28) {
            try {
                promptBiometric(activity, cb);
                return;
            } catch (Throwable e) {
                // BiometricPrompt framework gagal dibangun/dijalankan di
                // perangkat ini: jatuh ke konfirmasi kredensial keyguard
                // yang setara, jangan langsung menyerah atau crash.
            }
        }
        promptKeyguard(activity, cb);
    }

    /**
     * Teruskan hasil startActivityForResult dari koordinator ke sini.
     *
     * @return true bila requestCode adalah {@link #REQ_KEYGUARD} (hasil
     *         sudah diteruskan ke callback yang menunggu, bila ada).
     */
    public static boolean handleActivityResult(int requestCode, int resultCode) {
        if (requestCode != REQ_KEYGUARD) {
            return false;
        }
        Callback cb = pendingKeyguardCallback;
        pendingKeyguardCallback = null;
        if (cb != null && System.currentTimeMillis()
                - pendingKeyguardSinceMs > 120_000L) {
            cb = null; // hasil lama kedaluwarsa, jangan buka kunci
        }
        if (cb != null) {
            try {
                if (resultCode == Activity.RESULT_OK) {
                    cb.onUnlocked();
                } else {
                    cb.onFailed("Verifikasi kunci layar dibatalkan atau gagal.");
                }
            } catch (Throwable ignored) {
            }
        }
        return true;
    }

    // API >= 28 saja; pemanggil menjaga Build.VERSION.SDK_INT.
    private static void promptBiometric(Activity activity, final Callback cb) {
        BiometricPrompt.Builder builder = new BiometricPrompt.Builder(activity)
                .setTitle("Buka kunci Privat Muse")
                .setSubtitle("Gunakan biometrik atau kredensial perangkat");
        if (Build.VERSION.SDK_INT >= 30) {
            // setAllowedAuthenticators hanya ada API 30+. Dengan
            // DEVICE_CREDENTIAL, tombol negatif tidak boleh dipasang.
            builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
                            | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        } else {
            // API 28-29: jalur lama yang setara. Dengan kredensial
            // perangkat diizinkan, tombol negatif juga tidak boleh ada.
            builder.setDeviceCredentialAllowed(true);
        }
        BiometricPrompt prompt = builder.build();
        prompt.authenticate(new CancellationSignal(), activity.getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                || errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) {
                            cb.onFailed("Buka kunci dibatalkan.");
                        } else if (errString != null
                                && errString.toString().trim().length() > 0) {
                            cb.onFailed("Verifikasi gagal: " + errString);
                        } else {
                            cb.onFailed("Verifikasi biometrik/kredensial gagal.");
                        }
                    }

                    @Override
                    public void onAuthenticationSucceeded(
                            BiometricPrompt.AuthenticationResult result) {
                        cb.onUnlocked();
                    }

                    @Override
                    public void onAuthenticationFailed() {
                        // Satu percobaan biometrik tidak cocok; prompt sistem
                        // masih terbuka dan user bisa mencoba lagi atau memakai
                        // kredensial perangkat. Ini bukan kegagalan terminal,
                        // jadi callback sengaja tidak dipanggil di sini.
                    }
                });
    }

    // Jalur API < 28 dan fallback bila BiometricPrompt framework gagal.
    private static void promptKeyguard(Activity activity, Callback cb) {
        try {
            KeyguardManager keyguard = (KeyguardManager) activity
                    .getSystemService(Context.KEYGUARD_SERVICE);
            if (keyguard == null) {
                cb.onFailed("Layanan kunci layar perangkat tidak tersedia.");
                return;
            }
            Intent intent = keyguard.createConfirmDeviceCredentialIntent(
                    "Buka kunci Privat Muse",
                    "Gunakan PIN/pola/sandi perangkat untuk melanjutkan");
            if (intent == null) {
                cb.onFailed("Kunci layar perangkat belum diatur. Aktifkan "
                        + "PIN/pola/sandi atau biometrik di Pengaturan Android dulu.");
                return;
            }
            pendingKeyguardCallback = cb;
            pendingKeyguardSinceMs = System.currentTimeMillis();
            activity.startActivityForResult(intent, REQ_KEYGUARD);
        } catch (Throwable e) {
            pendingKeyguardCallback = null;
            cb.onFailed("Tidak dapat membuka verifikasi kunci layar perangkat.");
        }
    }
}
