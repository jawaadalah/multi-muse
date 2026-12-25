package app.pralume.vault.data;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Objects;

/**
 * Model profil Pralume Vault.
 *
 * <p>Profil hanya menyimpan metadata tampilan (id, label, waktu buat).
 * Sesi login hidup di profil WebView masing-masing; aplikasi tidak
 * menyimpan password, cookie, token, atau OTP di model ini.</p>
 */
public class Profile {

    public final String id;
    public String label;
    public final long createdAt;

    public Profile(String id, String label, long createdAt) {
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException("id profil tidak boleh kosong");
        }
        this.id = id;
        this.label = label == null ? "" : label;
        this.createdAt = createdAt;
    }

    /**
     * Kode tampil profil: "PRA-XXXX" dengan 4 hex kapital pertama
     * dari SHA-256(id). Deterministik, bukan rahasia, hanya penanda visual.
     */
    public String code() {
        if (id == null) {
            return "PRA-0000";
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(id.getBytes(StandardCharsets.UTF_8));
            return String.format(Locale.ROOT, "PRA-%02X%02X", hash[0], hash[1]);
        } catch (Exception e) {
            // SHA-256 wajib ada di setiap runtime Java/Android; cabang ini
            // hanya pengaman agar UI tidak pernah crash karena kode tampil.
            int h = id.hashCode();
            return String.format(Locale.ROOT, "PRA-%04X", h & 0xFFFF);
        }
    }

    /** Nama profil WebView (AndroidX WebKit Multi-Profile): "p_" + UUID tanpa strip. */
    public String webViewProfileName() {
        return "p_" + (id == null ? "unknown" : id.replace("-", ""));
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Profile)) {
            return false;
        }
        return id == null ? ((Profile) other).id == null
                : id.equals(((Profile) other).id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "Profile{" + code() + ", label=" + label + "}";
    }
}
