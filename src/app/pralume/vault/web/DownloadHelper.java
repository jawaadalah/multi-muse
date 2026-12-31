package app.pralume.vault.web;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import app.pralume.vault.data.Profile;
import app.pralume.vault.data.ProfileRepository;

/**
 * Pengunduh berkas ke folder downloads profil aktif.
 *
 * Unduhan HTTPS membawa cookie sesi profil ini HANYA selama unduhan
 * berjalan (diambil sesaat dari CookieManager profil untuk URL tujuan
 * tiap redirect, tidak disimpan, tidak ditampilkan, tidak dicatat),
 * agar berkas yang butuh login tidak ditolak server. Cookie tidak
 * pernah dikirim ke host yang tidak berhak menurut CookieManager.
 * Hanya HTTPS tanpa kredensial tertanam yang diterima, termasuk
 * pada setiap redirect. URL data: didekode lokal. Nama berkas
 * disanitasi (RFC 5987, anti
 * path-traversal), tabrakan diberi akhiran (1), (2), dst, ukuran maksimum
 * 200 MB, dan tujuan diverifikasi kanonis di dalam folder downloads profil.
 */
public final class DownloadHelper {

    /** Penyedia cookie sesi sesaat untuk satu URL (tidak disimpan). */
    public interface CookieProvider {
        String cookieFor(String url);
    }

    public interface Callback {
        /** Progres di main thread; total -1 bila server tidak memberi ukuran. */
        void onProgress(String fileName, long downloaded, long total);

        void onDone(File file);

        void onError(String msg);
    }

    /** Pegangan untuk membatalkan unduhan yang sedang berjalan. */
    public static final class CancellationToken {
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private volatile HttpURLConnection connection;

        public void cancel() {
            cancelled.set(true);
            HttpURLConnection conn = connection;
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Throwable ignored) {
                }
            }
        }

        public boolean isCancelled() {
            return cancelled.get();
        }

        private void setConnection(HttpURLConnection conn) {
            connection = conn;
            if (cancelled.get() && conn != null) {
                try {
                    conn.disconnect();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static final long MAX_BYTES = 200L * 1024L * 1024L;
    private static final int MAX_REDIRECTS = 5;
    private static final int MAX_NAME_LENGTH = 180;

    private DownloadHelper() {
    }

    /**
     * Nama berkas aman dari Content-Disposition (filename*= RFC 5987
     * didahulukan, lalu filename=) atau segmen terakhir path URL.
     * Path traversal dan karakter ilegal dibuang/diganti "_"; nama kosong
     * menjadi "unduhan" + ekstensi dari mimeType bila dikenal.
     */
    public static String sanitizeFileName(String url, String contentDisposition,
                                          String mimeType) {
        return sanitizeFileName(url, contentDisposition, mimeType, null);
    }

    /**
     * Nama berkas sesuai berkas aslinya. Prioritas: nama yang dimaksud
     * halaman (atribut download pada anchor / File.name / label tombol,
     * ditangkap hook BrowserEngine) karena unduhan blob tidak membawa
     * nama apa pun di URL maupun Content-Disposition; sesudah itu
     * Content-Disposition server, lalu segmen terakhir URL. Nama
     * generik ("unduhan"/"download" tanpa ekstensi) tidak pernah
     * mengalahkan nama asli dari sumber lain.
     */
    public static String sanitizeFileName(String url, String contentDisposition,
                                          String mimeType, String suggestedName) {
        String suggested = cleanSuggestedName(suggestedName);
        String name = null;
        if (!suggested.isEmpty() && !isGenericDownloadName(suggested)) {
            name = suggested;
        }
        if (name == null) {
            name = cleanName(nameFromContentDisposition(contentDisposition));
        }
        if (name == null || name.isEmpty() || isGenericDownloadName(name)) {
            String fromUrl = cleanName(nameFromUrl(url));
            if (!fromUrl.isEmpty() && !isGenericDownloadName(fromUrl)) {
                name = fromUrl;
            }
        }
        if (name == null || name.isEmpty()) {
            name = suggested;
        }
        if (name == null || name.isEmpty()) {
            name = "unduhan";
        }
        if (!hasPlausibleExtension(name)) {
            name = name + extensionForMime(mimeType);
        }
        return limitLength(name);
    }

    /** True untuk nama cadangan generik tanpa identitas berkas asli. */
    public static boolean isGenericDownloadName(String name) {
        if (name == null) {
            return true;
        }
        String base = cleanName(name).toLowerCase(Locale.ROOT);
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        switch (base) {
            case "":
            case "unduhan":
            case "download":
            case "downloads":
            case "file":
            case "files":
            case "blob":
            case "data":
            case "unnamed":
            case "untitled":
            case "tanpa nama":
            case "berkas":
                return true;
            default:
                return false;
        }
    }

    public static boolean hasPlausibleExtension(String name) {
        if (name == null) {
            return false;
        }
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) {
            return false;
        }
        String ext = name.substring(dot + 1);
        if (ext.length() > 12) {
            return false;
        }
        for (int i = 0; i < ext.length(); i++) {
            if (!Character.isLetterOrDigit(ext.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Lengkapi/koreksi ekstensi dari isi berkas nyata (magic bytes),
     * bukan hanya MIME yang sering generik application/octet-stream
     * pada unduhan blob. Nama asli yang sudah berekstensi masuk akal
     * tidak diubah, kecuali nama generik yang ekstensinya terbukti
     * salah dari isinya (mis. "unduhan.zip" yang isinya APK).
     */
    public static String ensureExtension(String name, String mimeType,
                                         byte[] firstBytes, int length) {
        String clean = cleanName(name);
        if (clean.isEmpty()) {
            clean = "unduhan";
        }
        String sniffed = extensionForBytes(firstBytes, length);
        if (hasPlausibleExtension(clean)) {
            if (isGenericDownloadName(clean) && !sniffed.isEmpty()
                    && !clean.toLowerCase(Locale.ROOT).endsWith(sniffed)) {
                int dot = clean.lastIndexOf('.');
                return limitLength(clean.substring(0, dot) + sniffed);
            }
            return limitLength(clean);
        }
        String ext = !sniffed.isEmpty() ? sniffed : extensionForMime(mimeType);
        return limitLength(clean + ext);
    }

    /** Ekstensi dari tanda tangan isi berkas; "" bila tidak dikenal. */
    public static String extensionForBytes(byte[] data, int length) {
        if (data == null || length <= 0) {
            return "";
        }
        int len = Math.min(length, data.length);
        if (startsWith(data, len, 0x89, 0x50, 0x4E, 0x47)) {
            return ".png";
        }
        if (startsWith(data, len, 0xFF, 0xD8, 0xFF)) {
            return ".jpg";
        }
        if (startsWithAscii(data, len, "GIF87a")
                || startsWithAscii(data, len, "GIF89a")) {
            return ".gif";
        }
        if (startsWithAscii(data, len, "%PDF-")) {
            return ".pdf";
        }
        if (startsWith(data, len, 0x50, 0x4B, 0x03, 0x04)
                || startsWith(data, len, 0x50, 0x4B, 0x05, 0x06)
                || startsWith(data, len, 0x50, 0x4B, 0x07, 0x08)) {
            // ZIP adalah wadah banyak format: bedakan dari nama entri
            // yang terbaca di potongan pertama / direktori ZIP.
            String head = new String(data, 0, len,
                    java.nio.charset.StandardCharsets.ISO_8859_1);
            if (head.contains("AndroidManifest.xml")) {
                return ".apk";
            }
            if (head.contains("word/document.xml")) {
                return ".docx";
            }
            if (head.contains("xl/workbook.xml")) {
                return ".xlsx";
            }
            if (head.contains("ppt/presentation.xml")) {
                return ".pptx";
            }
            if (head.contains("META-INF/MANIFEST.MF")
                    && head.contains(".class")) {
                return ".jar";
            }
            return ".zip";
        }
        if (startsWithAscii(data, len, "Rar!")) {
            return ".rar";
        }
        if (startsWith(data, len, 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C)) {
            return ".7z";
        }
        if (startsWith(data, len, 0x1F, 0x8B)) {
            return ".gz";
        }
        if (startsWithAscii(data, len, "ID3")
                || startsWith(data, len, 0xFF, 0xFB)
                || startsWith(data, len, 0xFF, 0xF3)
                || startsWith(data, len, 0xFF, 0xF2)) {
            return ".mp3";
        }
        if (startsWithAscii(data, len, "OggS")) {
            return ".ogg";
        }
        if (startsWithAscii(data, len, "fLaC")) {
            return ".flac";
        }
        if (startsWithAscii(data, len, "RIFF") && len >= 12) {
            String kind = new String(data, 8, 4,
                    java.nio.charset.StandardCharsets.ISO_8859_1);
            if ("WEBP".equals(kind)) {
                return ".webp";
            }
            if ("WAVE".equals(kind)) {
                return ".wav";
            }
            if ("AVI ".equals(kind)) {
                return ".avi";
            }
        }
        if (len >= 12 && "ftyp".equals(new String(data, 4, 4,
                java.nio.charset.StandardCharsets.ISO_8859_1))) {
            String brand = new String(data, 8, 4,
                    java.nio.charset.StandardCharsets.ISO_8859_1);
            return brand.startsWith("qt") ? ".mov" : ".mp4";
        }
        if (startsWith(data, len, 0x1A, 0x45, 0xDF, 0xA3)) {
            return ".webm";
        }
        if (startsWithAscii(data, len, "SQLite format 3")) {
            return ".sqlite";
        }
        return "";
    }

    private static boolean startsWith(byte[] data, int len, int... magic) {
        if (len < magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if ((data[i] & 0xFF) != magic[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean startsWithAscii(byte[] data, int len, String magic) {
        if (len < magic.length()) {
            return false;
        }
        for (int i = 0; i < magic.length(); i++) {
            if (data[i] != (byte) magic.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Bersihkan nama saran dari halaman: buang kutip, baris tambahan,
     * awalan label tombol ("Download MultiMuse-v2.8.2.apk") dan ekor
     * keterangan ukuran ("file.pdf · 1,2 MB"). Nama asli berspasi dari
     * atribut download dipertahankan apa adanya.
     */
    private static String cleanSuggestedName(String suggested) {
        if (suggested == null) {
            return "";
        }
        String name = suggested.trim();
        int newline = name.indexOf('\n');
        if (newline >= 0) {
            name = name.substring(0, newline).trim();
        }
        if (name.length() >= 2
                && ((name.startsWith("\"") && name.endsWith("\""))
                || (name.startsWith("'") && name.endsWith("'")))) {
            name = name.substring(1, name.length() - 1).trim();
        }
        int middleDot = name.indexOf(" \u00B7 ");
        if (middleDot > 0 && hasPlausibleExtension(name.substring(0, middleDot))) {
            name = name.substring(0, middleDot).trim();
        }
        java.util.regex.Matcher sizeTail = java.util.regex.Pattern.compile(
                "^(\\S+\\.[A-Za-z0-9]{1,12})\\s+\\(.+\\)$").matcher(name);
        if (sizeTail.matches()) {
            name = sizeTail.group(1);
        }
        String lower = name.toLowerCase(Locale.ROOT);
        String[] prefixes = {"download: ", "download ", "unduh: ", "unduh ",
                "save: ", "save ", "simpan: ", "simpan "};
        for (String prefix : prefixes) {
            if (lower.startsWith(prefix)) {
                String rest = name.substring(prefix.length()).trim();
                // Hanya kupas awalan label bila sisanya satu token nama
                // berkas; nama asli berspasi tidak boleh terpotong.
                if (!rest.contains(" ") && hasPlausibleExtension(rest)) {
                    name = rest;
                }
                break;
            }
        }
        return cleanName(name);
    }

    /** Berkas di dir dengan nama itu, atau "nama (1).ext", "(2)", dst bila tabrakan. */
    public static synchronized File uniqueFile(File dir, String name) {
        String safe = cleanName(name);
        if (safe.isEmpty()) {
            safe = "unduhan";
        }
        // Reservasi atomik: buat placeholder kosong agar dua unduhan
        // bersamaan bernama sama tidak memperoleh target yang sama
        // lalu saling menimpa saat selesai.
        File candidate = new File(dir, safe);
        try {
            if (candidate.createNewFile()) {
                return candidate;
            }
        } catch (Throwable ignored) {
            if (!candidate.exists()) {
                return candidate;
            }
        }
        String base = safe;
        String ext = "";
        int dot = safe.lastIndexOf('.');
        if (dot > 0) {
            base = safe.substring(0, dot);
            ext = safe.substring(dot);
        }
        for (int i = 1; ; i++) {
            candidate = new File(dir, base + " (" + i + ")" + ext);
            try {
                if (candidate.createNewFile()) {
                    return candidate;
                }
            } catch (Throwable ignored) {
                if (!candidate.exists()) {
                    return candidate;
                }
            }
        }
    }

    /**
     * Unduh di thread latar; callback selalu di main thread.
     * Hanya HTTPS tanpa userinfo; blob:/data:/skema lain ditolak jujur.
     */
    public static CancellationToken download(Context ctx, Profile profile,
                                             String url,
                                             String contentDisposition,
                                             String mimeType,
                                             String userAgent, Callback cb) {
        return download(ctx, profile, url, contentDisposition, mimeType,
                userAgent, null, null, cb);
    }

    public static CancellationToken download(Context ctx, Profile profile,
                                             String url,
                                             String contentDisposition,
                                             String mimeType,
                                             String userAgent,
                                             CookieProvider cookies,
                                             String suggestedName,
                                             Callback cb) {
        Handler main = new Handler(Looper.getMainLooper());
        CancellationToken token = new CancellationToken();
        if (ctx == null || profile == null || cb == null) {
            postError(main, cb, "Unduhan tidak bisa dimulai.");
            return token;
        }
        String trimmed = url == null ? "" : url.trim();
        boolean dataUrl = trimmed.toLowerCase(Locale.ROOT).startsWith("data:");
        if (!dataUrl) {
            String invalid = validateHttpsUrl(trimmed);
            if (invalid != null) {
                postError(main, cb, invalid);
                return token;
            }
        }
        Context appCtx = ctx.getApplicationContext();
        Thread t = new Thread(() -> {
            try {
                File done = dataUrl
                        ? saveDataUrl(appCtx, profile, trimmed,
                                contentDisposition, mimeType, suggestedName,
                                token, main, cb)
                        : downloadBlocking(appCtx, profile, trimmed,
                                contentDisposition, mimeType, userAgent,
                                cookies, suggestedName, token, main, cb);
                main.post(() -> cb.onDone(done));
            } catch (DownloadException e) {
                postError(main, cb, e.getMessage());
            } catch (Exception e) {
                postError(main, cb, "Unduhan gagal: " + safeMessage(e));
            }
        }, "pralume-download");
        t.setDaemon(true);
        t.start();
        return token;
    }

    /** Simpan URL data: (base64 / percent-encoded) ke folder profil.
     *  Dekode bertahap per potongan ke berkas .part agar berkas besar
     *  tidak utuh di memori (aman RAM 6 GB). */
    private static File saveDataUrl(Context ctx, Profile profile, String url,
                                    String contentDisposition, String mimeType,
                                    String suggestedName,
                                    CancellationToken token,
                                    Handler main, Callback cb) throws Exception {
        if (token != null && token.isCancelled()) {
            throw new DownloadException("Unduhan dibatalkan.");
        }
        int comma = url.indexOf(',');
        if (comma < 0) {
            throw new DownloadException("Alamat unduhan data tidak sah.");
        }
        String header = url.substring(5, comma).toLowerCase(Locale.ROOT);
        String payload = url.substring(comma + 1);
        boolean base64 = header.endsWith(";base64")
                || header.contains(";base64;");
        String mime = mimeType;
        if (mime == null || mime.trim().isEmpty()) {
            String fromHeader = header.replace(";base64", "").trim();
            mime = fromHeader.isEmpty() ? "text/plain" : fromHeader;
        }
        long approxTotal = base64 ? payload.length() * 3L / 4L
                : payload.length();
        if (approxTotal > MAX_BYTES + 1024) {
            throw new DownloadException("Berkas lebih besar dari batas 200 MB.");
        }
        File dir = ProfileRepository.downloadsDir(ctx, profile.id);
        if (!dir.exists() && !dir.mkdirs() && !dir.exists()) {
            throw new DownloadException("Folder unduhan profil tidak bisa dibuat.");
        }
        File part = null;
        File target = null;
        String name = null;
        long written = 0;
        try {
            java.io.OutputStream out = null;
            try {
                int chunkChars = 256 * 1024;
                for (int off = 0; off < payload.length() || off == 0;) {
                    if (token != null && token.isCancelled()) {
                        throw new DownloadException("Unduhan dibatalkan.");
                    }
                    int end = Math.min(payload.length(), off + chunkChars);
                    if (!base64 && end < payload.length()) {
                        // Jangan belah urutan %XX di batas potongan.
                        if (payload.charAt(end - 1) == '%') {
                            end -= 1;
                        } else if (end >= 2
                                && payload.charAt(end - 2) == '%') {
                            end -= 2;
                        }
                    }
                    String piece = payload.substring(off, end);
                    byte[] bytes;
                    if (base64) {
                        // Potongan sejajar kelipatan 4 agar dekode sah;
                        // potongan terakhir boleh apa adanya.
                        bytes = android.util.Base64.decode(piece,
                                android.util.Base64.DEFAULT);
                    } else {
                        bytes = percentDecode(piece, StandardCharsets.UTF_8)
                                .getBytes(StandardCharsets.UTF_8);
                    }
                    if (out == null) {
                        name = ensureExtension(sanitizeFileName(null,
                                contentDisposition, mime, suggestedName),
                                mime, bytes, bytes.length);
                        target = uniqueFile(dir, name);
                        verifyInside(dir.getCanonicalPath(), target);
                        part = new File(dir, target.getName() + ".part");
                        if (part.exists()) {
                            part = new File(dir, target.getName() + "."
                                    + System.nanoTime() + ".part");
                        }
                        out = new FileOutputStream(part);
                        postProgress(main, cb, name, 0, approxTotal);
                    }
                    written += bytes.length;
                    if (written > MAX_BYTES) {
                        throw new DownloadException(
                                "Berkas lebih besar dari batas 200 MB.");
                    }
                    out.write(bytes);
                    postProgress(main, cb, name, written, approxTotal);
                    off = end;
                    if (end >= payload.length()) {
                        break;
                    }
                }
                if (out != null) {
                    out.flush();
                }
            } finally {
                if (out != null) {
                    try { out.close(); } catch (Throwable ignored) { }
                }
            }
            if (part == null || target == null
                    || !renameOntoReserved(part, target)) {
                throw new DownloadException(
                        "Berkas unduhan tidak bisa disimpan.");
            }
            postProgress(main, cb, name, written, written);
            return target;
        } catch (Exception e) {
            if (part != null && part.exists()) {
                part.delete();
            }
            if (target != null && target.exists()
                    && target.length() == 0) {
                target.delete();
            }
            throw e;
        }
    }

    /**
     * Pindahkan berkas .part ke target yang sudah direservasi
     * uniqueFile (placeholder 0 byte). Placeholder dihapus dulu agar
     * rename tidak gagal dan tidak tertinggal berkas kosong dobel.
     */
    public static boolean renameOntoReserved(File from, File reserved) {
        if (from == null || reserved == null) {
            return false;
        }
        try {
            if (reserved.exists()) {
                if (reserved.length() > 0 || !reserved.delete()) {
                    return false;
                }
            }
            return from.renameTo(reserved);
        } catch (Throwable t) {
            return false;
        }
    }

    // ---------- inti unduhan (thread latar) ----------

    private static final class DownloadException extends Exception {
        final boolean transientError;

        DownloadException(String msg) {
            this(msg, false);
        }

        DownloadException(String msg, boolean transientError) {
            super(msg);
            this.transientError = transientError;
        }
    }

    /**
     * Unduhan HTTPS dengan coba-ulang terbatas untuk gangguan sesaat
     * (putus di tengah, timeout, HTTP 502/503/504): maks 3 percobaan,
     * jeda 2 lalu 5 detik. Berkas sebagian selalu dibersihkan oleh
     * percobaan yang gagal; pembatalan user tidak pernah dicoba ulang.
     */
    private static File downloadBlocking(Context ctx, Profile profile, String url,
                                         String contentDisposition, String mimeType,
                                         String userAgent, CookieProvider cookies,
                                         String suggestedName,
                                         CancellationToken token,
                                         Handler main,
                                         Callback cb) throws Exception {
        long[] delays = {2000L, 5000L};
        for (int attempt = 0; ; attempt++) {
            try {
                return downloadBlockingOnce(ctx, profile, url,
                        contentDisposition, mimeType, userAgent, cookies,
                        suggestedName, token, main, cb);
            } catch (Exception e) {
                // Hanya gangguan jaringan yang dicoba ulang; kegagalan
                // lokal (disk penuh/folder) tidak akan sembuh diulang.
                boolean transientError =
                        e instanceof java.net.UnknownHostException
                        || e instanceof java.net.ConnectException
                        || e instanceof java.net.SocketTimeoutException
                        || e instanceof java.net.SocketException
                        || (e instanceof DownloadException
                                && ((DownloadException) e).transientError);
                if (!transientError || attempt >= delays.length
                        || (token != null && token.isCancelled())) {
                    throw e;
                }
                try {
                    long slept = 0;
                    while (slept < delays[attempt]) {
                        if (token != null && token.isCancelled()) {
                            throw new DownloadException(
                                    "Unduhan dibatalkan.");
                        }
                        Thread.sleep(Math.min(100L,
                                delays[attempt] - slept));
                        slept += 100L;
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
                if (token != null && token.isCancelled()) {
                    throw new DownloadException("Unduhan dibatalkan.");
                }
            }
        }
    }

    private static File downloadBlockingOnce(Context ctx, Profile profile, String url,
                                         String contentDisposition, String mimeType,
                                         String userAgent, CookieProvider cookies,
                                         String suggestedName,
                                         CancellationToken token,
                                         Handler main,
                                         Callback cb) throws Exception {
        File dir = ProfileRepository.downloadsDir(ctx, profile.id);
        if (!dir.exists() && !dir.mkdirs() && !dir.exists()) {
            throw new DownloadException("Folder unduhan profil tidak bisa dibuat.");
        }
        String dirCanonical = dir.getCanonicalPath();

        String current = url;
        HttpURLConnection conn = null;
        try {
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                String invalid = validateHttpsUrl(current);
                if (invalid != null) {
                    throw new DownloadException(invalid);
                }
                if (token != null && token.isCancelled()) {
                    throw new DownloadException("Unduhan dibatalkan.");
                }
                conn = (HttpURLConnection) new URL(current).openConnection();
                if (token != null) {
                    token.setConnection(conn);
                }
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setRequestProperty("Accept", "*/*");
                if (userAgent != null && !userAgent.trim().isEmpty()) {
                    conn.setRequestProperty("User-Agent", userAgent);
                }
                // Cookie sesi profil untuk URL ini saja, sesaat di memori:
                // tidak disimpan/ditampilkan/dicatat. Pada redirect,
                // cookie dihitung ulang untuk host tujuan sehingga tidak
                // bocor ke host yang tidak berhak.
                if (cookies != null) {
                    try {
                        String cookie = cookies.cookieFor(current);
                        if (cookie != null && !cookie.trim().isEmpty()) {
                            conn.setRequestProperty("Cookie", cookie);
                        }
                    } catch (Throwable ignored) {
                    }
                }

                int code = conn.getResponseCode();
                if (code >= 300 && code < 400) {
                    String location = conn.getHeaderField("Location");
                    conn.disconnect();
                    conn = null;
                    if (location == null || location.trim().isEmpty()) {
                        throw new DownloadException(
                                "Server mengalihkan unduhan tanpa alamat tujuan.");
                    }
                    if (hop == MAX_REDIRECTS) {
                        throw new DownloadException("Terlalu banyak pengalihan unduhan.");
                    }
                    current = new URL(new URL(current), location.trim()).toString();
                    continue;
                }
                if (code < 200 || code >= 300) {
                    throw new DownloadException("Server menjawab HTTP " + code
                            + (code == 401 || code == 403
                                    ? ". Sesi profil ini mungkin kedaluwarsa; "
                                            + "muat ulang halaman lalu coba lagi."
                                    : "."),
                            code == 502 || code == 503 || code == 504);
                }

                long declared = conn.getContentLengthLong();
                if (declared > MAX_BYTES) {
                    throw new DownloadException("Berkas lebih besar dari batas 200 MB.");
                }

                String cd = contentDisposition != null && !contentDisposition.trim().isEmpty()
                        ? contentDisposition : conn.getHeaderField("Content-Disposition");
                String mime = mimeType != null && !mimeType.trim().isEmpty()
                        ? mimeType : conn.getContentType();
                String name = sanitizeFileName(current, cd, mime, suggestedName);
                File target = uniqueFile(dir, name);
                File temp = new File(dir, target.getName() + ".part");
                int suffix = 1;
                while (temp.exists()) {
                    temp = new File(dir, target.getName() + "." + (suffix++) + ".part");
                }
                verifyInside(dirCanonical, target);
                verifyInside(dirCanonical, temp);

                String progressName = name;
                final long progressTotal = declared;
                postProgress(main, cb, progressName, 0, progressTotal);
                try {
                    long total = 0;
                    long lastReported = 0;
                    long lastReportAt = System.currentTimeMillis();
                    byte[] buffer = new byte[64 * 1024];
                    boolean nameRefined = false;
                    try (InputStream in = conn.getInputStream();
                         FileOutputStream out = new FileOutputStream(temp)) {
                        int read;
                        while ((read = in.read(buffer)) != -1) {
                            if (token != null && token.isCancelled()) {
                                throw new DownloadException(
                                        "Unduhan dibatalkan.");
                            }
                            if (!nameRefined) {
                                // Ekstensi dari isi nyata mengalahkan
                                // MIME generik server (octet-stream).
                                nameRefined = true;
                                String refined = ensureExtension(
                                        name, mime, buffer, read);
                                if (!refined.equals(name)) {
                                    name = refined;
                                    progressName = refined;
                                }
                            }
                            total += read;
                            if (total > MAX_BYTES) {
                                throw new DownloadException(
                                        "Berkas lebih besar dari batas 200 MB.");
                            }
                            out.write(buffer, 0, read);
                            long now = System.currentTimeMillis();
                            if (total - lastReported >= 256 * 1024
                                    || now - lastReportAt >= 500) {
                                lastReported = total;
                                lastReportAt = now;
                                postProgress(main, cb, progressName, total,
                                        progressTotal);
                            }
                        }
                        out.flush();
                    }
                    if (token != null && token.isCancelled()) {
                        throw new DownloadException("Unduhan dibatalkan.");
                    }
                    postProgress(main, cb, progressName, total, progressTotal);
                    // Nama bisa berubah dari isi berkas; reservasi lama
                    // dilepas agar tidak tertinggal placeholder 0 byte.
                    if (!target.getName().equals(name)) {
                        if (target.exists() && target.length() == 0) {
                            target.delete();
                        }
                        target = uniqueFile(dir, name);
                    }
                    verifyInside(dirCanonical, target);
                    if (!renameOntoReserved(temp, target)) {
                        throw new DownloadException("Berkas unduhan tidak bisa disimpan.");
                    }
                    return target;
                } catch (Exception e) {
                    // Jangan tinggalkan berkas sebagian.
                    try {
                        if (temp.exists() && !temp.delete()) {
                            temp.deleteOnExit();
                        }
                    } catch (Exception ignored) {
                    }
                    throw e;
                }
            }
            throw new DownloadException("Terlalu banyak pengalihan unduhan.");
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static void verifyInside(String dirCanonical, File file) throws Exception {
        String path = file.getCanonicalPath();
        if (!path.startsWith(dirCanonical + File.separator)) {
            throw new DownloadException("Nama berkas unduhan tidak aman.");
        }
    }

    /** Null bila URL HTTPS sah tanpa userinfo; selain itu pesan penolakan. */
    private static String validateHttpsUrl(String url) {
        if (url == null || url.trim().isEmpty()) {
            return "Alamat unduhan kosong.";
        }
        URI uri;
        try {
            uri = new URI(url.trim());
        } catch (Exception e) {
            return "Alamat unduhan tidak sah.";
        }
        String scheme = uri.getScheme() == null
                ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (scheme.equals("blob")) {
            return "Unduhan blob dari halaman ini tidak bisa dibaca. "
                    + "Muat ulang halaman lalu coba lagi.";
        }
        if (!scheme.equals("https")) {
            return "Hanya unduhan HTTPS yang didukung.";
        }
        if (uri.getUserInfo() != null
                || (uri.getRawAuthority() != null && uri.getRawAuthority().contains("@"))) {
            return "Unduhan dengan kredensial tertanam di alamat diblokir.";
        }
        if (uri.getHost() == null) {
            return "Alamat unduhan tidak punya host yang sah.";
        }
        return null;
    }

    private static void postProgress(Handler main, Callback cb, String name,
                                     long downloaded, long total) {
        if (cb == null || main == null) {
            return;
        }
        main.post(() -> {
            try {
                cb.onProgress(name, downloaded, total);
            } catch (Throwable ignored) {
            }
        });
    }

    private static void postError(Handler main, Callback cb, String msg) {
        if (cb == null) {
            return;
        }
        main.post(() -> cb.onError(msg));
    }

    private static String safeMessage(Exception e) {
        String m = e.getMessage();
        return (m == null || m.trim().isEmpty()) ? e.getClass().getSimpleName() : m;
    }

    // ---------- sanitasi nama ----------

    private static String nameFromContentDisposition(String cd) {
        if (cd == null) {
            return null;
        }
        String lower = cd.toLowerCase(Locale.ROOT);
        int star = lower.indexOf("filename*=");
        if (star >= 0) {
            String value = cd.substring(star + "filename*=".length()).trim();
            int semi = value.indexOf(';');
            if (semi >= 0) {
                value = value.substring(0, semi).trim();
            }
            String decoded = decodeRfc5987(value);
            if (decoded != null && !decoded.trim().isEmpty()) {
                return decoded;
            }
        }
        int idx = lower.indexOf("filename=");
        if (idx >= 0) {
            String value = cd.substring(idx + "filename=".length()).trim();
            if (value.startsWith("\"")) {
                int end = value.indexOf('"', 1);
                return end > 0 ? value.substring(1, end) : value.substring(1);
            }
            int semi = value.indexOf(';');
            if (semi >= 0) {
                value = value.substring(0, semi);
            }
            return value.trim();
        }
        return null;
    }

    /** Dekode nilai RFC 5987: charset'lang'%XX%XX... (UTF-8 diutamakan). */
    private static String decodeRfc5987(String value) {
        try {
            int firstQuote = value.indexOf('\'');
            int secondQuote = firstQuote < 0 ? -1 : value.indexOf('\'', firstQuote + 1);
            if (firstQuote < 0 || secondQuote < 0) {
                return percentDecode(value, StandardCharsets.UTF_8);
            }
            String charsetName = value.substring(0, firstQuote).trim();
            String encoded = value.substring(secondQuote + 1);
            Charset charset = StandardCharsets.UTF_8;
            if (!charsetName.isEmpty()) {
                try {
                    charset = Charset.forName(charsetName);
                } catch (Exception ignored) {
                    charset = StandardCharsets.UTF_8;
                }
            }
            return percentDecode(encoded, charset);
        } catch (Exception e) {
            return null;
        }
    }

    private static String nameFromUrl(String url) {
        if (url == null) {
            return null;
        }
        try {
            String path = new URI(url.trim()).getRawPath();
            if (path == null) {
                return null;
            }
            int slash = path.lastIndexOf('/');
            String last = slash >= 0 ? path.substring(slash + 1) : path;
            return percentDecode(last, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private static String percentDecode(String s, Charset charset) {
        if (s == null) {
            return null;
        }
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length()) {
                int hi = Character.digit(s.charAt(i + 1), 16);
                int lo = Character.digit(s.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    bytes.write((hi << 4) + lo);
                    i += 2;
                    continue;
                }
            }
            byte[] raw = String.valueOf(c).getBytes(charset);
            bytes.write(raw, 0, raw.length);
        }
        return new String(bytes.toByteArray(), charset);
    }

    /** Buang komponen path, karakter ilegal/kontrol, dan titik/spasi tepi. */
    private static String cleanName(String name) {
        if (name == null) {
            return "";
        }
        String n = name.trim();
        int slash = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        if (slash >= 0) {
            n = n.substring(slash + 1);
        }
        StringBuilder sb = new StringBuilder(n.length());
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (c < 0x20 || c == 0x7F || "\\/:*?\"<>|".indexOf(c) >= 0) {
                sb.append('_');
            } else {
                sb.append(c);
            }
        }
        n = sb.toString().trim();
        while (n.startsWith(".")) {
            n = n.substring(1).trim();
        }
        while (n.endsWith(".") || n.endsWith(" ")) {
            n = n.substring(0, n.length() - 1).trim();
        }
        if (n.equals(".") || n.equals("..")) {
            return "";
        }
        return n;
    }

    private static String limitLength(String name) {
        // Batas filesystem adalah byte (umumnya 255), bukan karakter:
        // nama 180 karakter non-ASCII bisa melewati 255 byte dan gagal
        // disimpan. Potong berdasarkan byte UTF-8, jaga ekstensinya.
        int maxBytes = 200;
        if (name.getBytes(StandardCharsets.UTF_8).length <= maxBytes
                && name.length() <= MAX_NAME_LENGTH) {
            return name;
        }
        int dot = name.lastIndexOf('.');
        String ext = "";
        String base = name;
        if (dot > 0 && name.length() - dot <= 16) {
            ext = name.substring(dot);
            base = name.substring(0, dot);
        }
        int budget = maxBytes - ext.getBytes(StandardCharsets.UTF_8).length;
        while (base.length() > 0
                && base.getBytes(StandardCharsets.UTF_8).length > budget) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.isEmpty()) {
            base = "unduhan";
        }
        return base + ext;
    }

    private static String extensionForMime(String mimeType) {
        if (mimeType == null) {
            return "";
        }
        String mime = mimeType.trim().toLowerCase(Locale.ROOT);
        int semi = mime.indexOf(';');
        if (semi >= 0) {
            mime = mime.substring(0, semi).trim();
        }
        switch (mime) {
            case "application/pdf":
                return ".pdf";
            case "application/zip":
            case "application/x-zip-compressed":
                return ".zip";
            case "image/png":
                return ".png";
            case "image/jpeg":
                return ".jpg";
            case "image/gif":
                return ".gif";
            case "image/webp":
                return ".webp";
            case "image/svg+xml":
                return ".svg";
            case "text/plain":
                return ".txt";
            case "text/html":
                return ".html";
            case "application/json":
                return ".json";
            case "video/mp4":
                return ".mp4";
            case "audio/mpeg":
                return ".mp3";
            case "application/vnd.android.package-archive":
                return ".apk";
            case "application/msword":
                return ".doc";
            case "application/vnd.openxmlformats-officedocument.wordprocessingml.document":
                return ".docx";
            case "application/vnd.ms-excel":
                return ".xls";
            case "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet":
                return ".xlsx";
            case "application/vnd.ms-powerpoint":
                return ".ppt";
            case "application/vnd.openxmlformats-officedocument.presentationml.presentation":
                return ".pptx";
            case "text/csv":
                return ".csv";
            case "text/markdown":
                return ".md";
            case "application/xml":
            case "text/xml":
                return ".xml";
            case "image/avif":
                return ".avif";
            case "image/heic":
                return ".heic";
            case "image/heif":
                return ".heif";
            case "image/bmp":
                return ".bmp";
            case "image/x-icon":
            case "image/vnd.microsoft.icon":
                return ".ico";
            case "video/webm":
                return ".webm";
            case "video/quicktime":
                return ".mov";
            case "video/x-matroska":
                return ".mkv";
            case "video/x-msvideo":
                return ".avi";
            case "audio/wav":
            case "audio/x-wav":
                return ".wav";
            case "audio/ogg":
                return ".ogg";
            case "audio/flac":
                return ".flac";
            case "audio/mp4":
                return ".m4a";
            case "application/epub+zip":
                return ".epub";
            case "application/vnd.rar":
            case "application/x-rar-compressed":
                return ".rar";
            case "application/x-7z-compressed":
                return ".7z";
            case "application/gzip":
            case "application/x-gzip":
                return ".gz";
            case "application/x-tar":
                return ".tar";
            case "application/java-archive":
                return ".jar";
            default:
                return "";
        }
    }
}
