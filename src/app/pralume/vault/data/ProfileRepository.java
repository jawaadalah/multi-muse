package app.pralume.vault.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Base64;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import app.pralume.vault.security.CryptoBox;

/**
 * Penyimpanan metadata profil: SQLite {@code metadata.db} untuk baris
 * profil + folder privat per profil di {@code files/profiles/<uuid>/}
 * berisi {@code downloads/}, {@code exports/}, {@code tmp/}.
 *
 * <p>Label profil terenkripsi AES-256-GCM lewat {@link CryptoBox}. Bila
 * enkripsi gagal (keystore bermasalah), label disimpan dengan prefix
 * {@code "plain:"} + Base64 agar aplikasi tidak crash -- itu BUKAN
 * enkripsi, hanya fallback ketersediaan untuk label tampilan. Label yang
 * gagal didekripsi tampil sebagai "Profil (label tidak terbaca)".</p>
 *
 * <p>Aplikasi tidak menyimpan password/cookie/token/OTP di sini maupun
 * di tempat lain; sesi hidup di profil WebView masing-masing.</p>
 */
public class ProfileRepository {

    private static final String DB_NAME = "metadata.db";
    private static final int DB_VERSION = 1;
    private static final String TABLE = "profiles";

    private static final String COL_ID = "id";
    private static final String COL_LABEL_ENC = "label_enc";
    private static final String COL_CREATED_AT = "created_at";

    private static final String PLAIN_PREFIX = "plain:";
    private static final String UNREADABLE_LABEL = "Profil (label tidak terbaca)";
    private static final int MAX_LABEL_LENGTH = 80;

    private static final Pattern UUID_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}"
                    + "-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final Context appContext;
    private final DbHelper helper;

    public ProfileRepository(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("Context tidak boleh null");
        }
        Context app = context.getApplicationContext();
        this.appContext = app != null ? app : context;
        this.helper = new DbHelper(this.appContext);
    }

    /** Semua profil, urut createdAt naik (yang dibuat duluan di atas). */
    public synchronized List<Profile> list() {
        List<Profile> result = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor cursor = db.query(TABLE,
                new String[]{COL_ID, COL_LABEL_ENC, COL_CREATED_AT},
                null, null, null, null,
                COL_CREATED_AT + " ASC, rowid ASC")) {
            while (cursor.moveToNext()) {
                result.add(readProfile(cursor));
            }
        }
        return result;
    }

    /** Satu profil berdasarkan id, atau null bila tidak ada. */
    public synchronized Profile get(String id) {
        if (id == null || id.trim().isEmpty()) {
            return null;
        }
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor cursor = db.query(TABLE,
                new String[]{COL_ID, COL_LABEL_ENC, COL_CREATED_AT},
                COL_ID + " = ?", new String[]{id},
                null, null, null)) {
            if (cursor.moveToFirst()) {
                return readProfile(cursor);
            }
            return null;
        }
    }

    public synchronized int count() {
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor cursor = db.rawQuery(
                "SELECT COUNT(*) FROM " + TABLE, null)) {
            if (cursor.moveToFirst()) {
                return cursor.getInt(0);
            }
            return 0;
        }
    }

    /**
     * Buat profil baru: UUID acak, folder downloads/exports/tmp, label
     * terenkripsi CryptoBox (fallback "plain:" + Base64 bila enkripsi
     * gagal -- tidak crash). Label kosong menjadi "Profil"; label dipotong
     * maksimum 80 karakter.
     *
     * @throws IllegalStateException bila baris metadata atau folder
     *                               gagal dibuat (keadaan dibersihkan).
     */
    public synchronized Profile create(String label) {
        String cleanLabel = label == null ? "" : label.trim();
        if (cleanLabel.isEmpty()) {
            cleanLabel = "Profil";
        }
        if (cleanLabel.length() > MAX_LABEL_LENGTH) {
            cleanLabel = cleanLabel.substring(0, MAX_LABEL_LENGTH).trim();
        }

        String id = UUID.randomUUID().toString();
        long createdAt = System.currentTimeMillis();

        String storedLabel = encryptLabel(cleanLabel);

        ContentValues values = new ContentValues();
        values.put(COL_ID, id);
        values.put(COL_LABEL_ENC, storedLabel);
        values.put(COL_CREATED_AT, createdAt);

        SQLiteDatabase db = helper.getWritableDatabase();
        long rowId = db.insert(TABLE, null, values);
        if (rowId < 0) {
            throw new IllegalStateException("Gagal menyimpan metadata profil");
        }

        try {
            File dir = profileDir(appContext, id);
            ensureDir(new File(dir, "downloads"));
            ensureDir(new File(dir, "exports"));
            ensureDir(new File(dir, "tmp"));
        } catch (RuntimeException e) {
            // Folder gagal: batalkan baris metadata + sisa folder agar
            // tidak ada profil setengah jadi.
            db.delete(TABLE, COL_ID + " = ?", new String[]{id});
            try {
                deleteRecursively(profileDir(appContext, id));
            } catch (RuntimeException ignored) {
                // Pembersihan best-effort; kegagalan asal yang dilaporkan.
            }
            throw e;
        }

        return new Profile(id, cleanLabel, createdAt);
    }

    /**
     * Ganti nama (label) profil. Id, folder, dan sesi WebView tidak berubah,
     * jadi akun yang sedang login tetap sama. Label baru terenkripsi dengan
     * cara yang sama seperti saat profil dibuat.
     *
     * @return true bila profil ditemukan dan namanya tersimpan.
     */
    public synchronized boolean rename(String id, String newLabel) {
        if (id == null || id.trim().isEmpty()) {
            return false;
        }
        String cleanLabel = newLabel == null ? "" : newLabel.trim();
        if (cleanLabel.isEmpty()) {
            return false;
        }
        if (cleanLabel.length() > MAX_LABEL_LENGTH) {
            cleanLabel = cleanLabel.substring(0, MAX_LABEL_LENGTH).trim();
        }
        ContentValues values = new ContentValues();
        values.put(COL_LABEL_ENC, encryptLabel(cleanLabel));
        SQLiteDatabase db = helper.getWritableDatabase();
        int rows = db.update(TABLE, values, COL_ID + " = ?", new String[]{id});
        return rows > 0;
    }

    private static String encryptLabel(String cleanLabel) {
        try {
            return CryptoBox.encrypt(cleanLabel);
        } catch (Exception e) {
            // Keystore gagal: simpan label apa adanya ter-Base64 dengan
            // penanda jelas, jangan crash dan jangan berpura-pura terenkripsi.
            return PLAIN_PREFIX + Base64.encodeToString(
                    cleanLabel.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        }
    }

    /**
     * Hapus metadata + folder profil secara rekursif. Mengembalikan true
     * bila profil/foldernya memang ada dan foldernya berhasil dibersihkan.
     * Id tidak valid mengembalikan false (tidak melempar, tidak menghapus
     * apa pun). Penghapusan profil WebView adalah tugas pemanggil
     * (BrowserEngine.deleteWebViewProfile) karena butuh dukungan runtime.
     */
    public synchronized boolean delete(String id) {
        File dir;
        try {
            dir = profileDir(appContext, id);
        } catch (IllegalArgumentException e) {
            return false;
        }
        boolean folderExisted = dir.exists();
        SQLiteDatabase db = helper.getWritableDatabase();
        int rows = db.delete(TABLE, COL_ID + " = ?", new String[]{dir.getName()});
        boolean folderGone = deleteRecursively(dir);
        return (rows > 0 || folderExisted) && folderGone;
    }

    /**
     * Folder privat profil {@code files/profiles/<uuid>/}.
     *
     * <p>Id wajib UUID kanonis dan path kanonis hasilnya wajib berada di
     * dalam {@code files/profiles/} -- anti path-traversal. Folder TIDAK
     * dibuat oleh metode ini.</p>
     *
     * @throws IllegalArgumentException bila id bukan UUID valid atau path
     *                                  keluar dari folder profiles.
     */
    public static File profileDir(Context context, String id) {
        if (context == null) {
            throw new IllegalArgumentException("Context tidak boleh null");
        }
        if (id == null || !UUID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException("id profil bukan UUID valid");
        }
        // Normalisasi ke bentuk kanonis huruf kecil agar satu profil
        // selalu menunjuk folder yang sama.
        String normalizedId = UUID.fromString(id).toString();
        File base = new File(context.getFilesDir(), "profiles");
        File dir = new File(base, normalizedId);
        try {
            String basePath = base.getCanonicalPath();
            File canonicalDir = dir.getCanonicalFile();
            String dirPath = canonicalDir.getPath();
            if (!dirPath.startsWith(basePath + File.separator)) {
                throw new IllegalArgumentException(
                        "path profil keluar dari folder profiles");
            }
            return canonicalDir;
        } catch (IOException e) {
            throw new IllegalArgumentException(
                    "path profil tidak dapat diverifikasi", e);
        }
    }

    /**
     * Folder unduhan profil {@code files/profiles/<uuid>/downloads/}.
     * Dibuat bila belum ada (best-effort) agar pengunduh dan daftar
     * unduhan selalu punya folder tujuan yang nyata.
     */
    public static File downloadsDir(Context context, String id) {
        File dir = new File(profileDir(context, id), "downloads");
        if (!dir.exists()) {
            // Best-effort: kegagalan membuat folder akan terlihat jelas
            // saat menulis berkas; di sini jangan crash hanya untuk membaca.
            dir.mkdirs();
        }
        return dir;
    }

    /**
     * Berkas foto profil pilihan user: {@code files/profiles/<uuid>/avatar.jpg}.
     * Dipilih manual dari galeri, dipotong persegi 256x256 oleh pemanggil,
     * hanya tersimpan lokal di folder profil. Aplikasi tidak mengambil
     * foto akun dari halaman muse.ai (tidak ada API resmi, dan aplikasi
     * sengaja tidak membaca cookie/isi halaman WebView).
     */
    public static File avatarFile(Context context, String id) {
        return new File(profileDir(context, id), "avatar.jpg");
    }

    private Profile readProfile(Cursor cursor) {
        String id = cursor.getString(0);
        String storedLabel = cursor.getString(1);
        long createdAt = cursor.getLong(2);
        return new Profile(id, decodeLabel(storedLabel), createdAt);
    }

    /**
     * Baca label tersimpan. Kegagalan apa pun (format rusak, kunci
     * hilang, Base64 rusak) menghasilkan label penanda yang jujur,
     * tidak pernah crash dan tidak mengarang label asli.
     */
    private static String decodeLabel(String stored) {
        if (stored == null || stored.isEmpty()) {
            return UNREADABLE_LABEL;
        }
        try {
            String label;
            if (stored.startsWith(PLAIN_PREFIX)) {
                byte[] bytes = Base64.decode(
                        stored.substring(PLAIN_PREFIX.length()), Base64.NO_WRAP);
                label = new String(bytes, StandardCharsets.UTF_8);
            } else {
                label = CryptoBox.decrypt(stored);
            }
            if (label == null || label.trim().isEmpty()) {
                return UNREADABLE_LABEL;
            }
            return label;
        } catch (Exception e) {
            return UNREADABLE_LABEL;
        }
    }

    private static void ensureDir(File dir) {
        if (dir.isDirectory()) {
            return;
        }
        if (!dir.mkdirs() && !dir.isDirectory()) {
            throw new IllegalStateException(
                    "Gagal membuat folder profil: " + dir.getName());
        }
    }

    /**
     * Hapus rekursif best-effort. Tautan simbolik tidak diikuti: entri
     * yang path kanonisnya keluar dari akar profil hanya dihapus
     * tautannya sendiri, isinya di luar tidak disentuh.
     */
    private static boolean deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return true;
        }
        String rootPath;
        try {
            rootPath = file.getCanonicalPath();
        } catch (IOException e) {
            return false;
        }
        return deleteRecursively(file, rootPath);
    }

    private static boolean deleteRecursively(File file, String rootPath) {
        boolean ok = true;
        if (file.isDirectory()) {
            boolean insideRoot;
            try {
                String path = file.getCanonicalPath();
                insideRoot = path.equals(rootPath)
                        || path.startsWith(rootPath + File.separator);
            } catch (IOException e) {
                insideRoot = false;
            }
            if (insideRoot) {
                File[] children = file.listFiles();
                if (children != null) {
                    for (File child : children) {
                        if (!deleteRecursively(child, rootPath)) {
                            ok = false;
                        }
                    }
                }
            }
            // Di luar akar = tautan simbolik: jangan ikuti, hapus tautannya.
        }
        if (file.exists() && !file.delete()) {
            ok = false;
        }
        return ok && !file.exists();
    }

    private static final class DbHelper extends SQLiteOpenHelper {

        DbHelper(Context context) {
            super(context, DB_NAME, null, DB_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE + " ("
                    + COL_ID + " TEXT PRIMARY KEY, "
                    + COL_LABEL_ENC + " TEXT, "
                    + COL_CREATED_AT + " INTEGER)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            // Versi 1 adalah versi pertama. Naik versi kelak wajib migrasi
            // yang menjaga baris profil; jangan pernah DROP tabel metadata.
            onCreate(db);
        }
    }
}
