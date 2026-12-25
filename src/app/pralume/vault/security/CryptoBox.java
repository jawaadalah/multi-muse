package app.pralume.vault.security;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Enkripsi metadata kecil (label profil) dengan AES-256-GCM.
 *
 * <p>Kunci dibuat dan disimpan di AndroidKeyStore dengan alias
 * {@code pralume_metadata_v1}; kunci tidak pernah keluar dari keystore.
 * IV acak dibuat cipher untuk setiap enkripsi. Format tersimpan:
 * {@code Base64(iv) + ":" + Base64(ciphertext)} (Base64 NO_WRAP).</p>
 *
 * <p>Kelas ini TIDAK dipakai untuk password/cookie/token/OTP -- aplikasi
 * memang tidak menyimpan hal-hal itu sama sekali.</p>
 */
public final class CryptoBox {

    private static final String KEY_ALIAS = "pralume_metadata_v1";
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;
    private static final int KEY_SIZE_BITS = 256;

    private CryptoBox() {
    }

    /**
     * Enkripsi teks biasa menjadi format tersimpan "iv:cipher" (Base64).
     *
     * @throws Exception bila keystore/cipher gagal; pemanggil wajib
     *                   menangani (mis. fallback "plain:" di repository).
     */
    public static synchronized String encrypt(String plain) throws Exception {
        if (plain == null) {
            throw new IllegalArgumentException("teks yang dienkripsi tidak boleh null");
        }
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        byte[] iv = cipher.getIV();
        byte[] cipherBytes = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(iv, Base64.NO_WRAP)
                + ":"
                + Base64.encodeToString(cipherBytes, Base64.NO_WRAP);
    }

    /**
     * Dekripsi format tersimpan "iv:cipher" (Base64) kembali ke teks biasa.
     *
     * @throws Exception bila format rusak, kunci hilang/berubah, atau
     *                   ciphertext tidak lolos verifikasi GCM. Pemanggil
     *                   wajib menangkap dan tidak crash.
     */
    public static synchronized String decrypt(String stored) throws Exception {
        if (stored == null) {
            throw new IllegalArgumentException("data terenkripsi tidak boleh null");
        }
        int sep = stored.indexOf(':');
        if (sep <= 0 || sep >= stored.length() - 1) {
            throw new IllegalArgumentException("format data terenkripsi tidak valid");
        }
        byte[] iv = Base64.decode(stored.substring(0, sep), Base64.NO_WRAP);
        byte[] cipherBytes = Base64.decode(stored.substring(sep + 1), Base64.NO_WRAP);
        if (iv.length == 0 || cipherBytes.length == 0) {
            throw new IllegalArgumentException("format data terenkripsi tidak valid");
        }
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(),
                new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] plainBytes = cipher.doFinal(cipherBytes);
        return new String(plainBytes, StandardCharsets.UTF_8);
    }

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(KEYSTORE);
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry) {
                return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
            }
            // Alias ada tapi bukan kunci rahasia: jangan ditimpa diam-diam,
            // laporkan sebagai kegagalan agar pemanggil memakai fallback.
            throw new IllegalStateException("alias kunci metadata tidak valid");
        }
        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .setRandomizedEncryptionRequired(true)
                .build();
        generator.init(spec);
        return generator.generateKey();
    }
}
