package app.pralume.vault;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.Locale;

/**
 * Provider privat untuk membuka unduhan profil di aplikasi lain.
 * URI: content://app.pralume.vault.files/profiles/<uuid>/downloads/<nama>
 * Hanya file di dalam files/profiles/.../downloads yang boleh dilayani.
 */
public class FileShareProvider extends ContentProvider {

    public static Uri uriFor(String profileId, File file) {
        return new Uri.Builder()
                .scheme("content")
                .authority("app.pralume.vault.files")
                .appendPath("profiles")
                .appendPath(profileId)
                .appendPath("downloads")
                .appendPath(file.getName())
                .build();
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        try {
            java.util.List<String> parts = uri.getPathSegments();
            if (parts.size() != 4 || !"profiles".equals(parts.get(0))
                    || !"downloads".equals(parts.get(2))) {
                throw new FileNotFoundException("path tidak valid");
            }
            File base = new File(getContext().getFilesDir(), "profiles")
                    .getCanonicalFile();
            File target = new File(base, parts.get(1) + "/downloads/" + parts.get(3))
                    .getCanonicalFile();
            String basePath = base.getPath() + File.separator;
            if (!target.getPath().startsWith(basePath) || !target.isFile()) {
                throw new FileNotFoundException("file tidak ditemukan");
            }
            return target;
        } catch (FileNotFoundException e) {
            throw e;
        } catch (Exception e) {
            throw new FileNotFoundException(String.valueOf(e.getMessage()));
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        return ParcelFileDescriptor.open(resolve(uri),
                ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        String ext = "";
        if (name != null) {
            int dot = name.lastIndexOf('.');
            if (dot >= 0 && dot < name.length() - 1) {
                ext = name.substring(dot + 1).toLowerCase(Locale.US);
            }
        }
        String mime = mimeForExtension(ext);
        if (mime == null) {
            mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        }
        return mime != null ? mime : "application/octet-stream";
    }

    /** MIME pasti untuk ekstensi umum; MimeTypeMap sebagian HP kosong. */
    private static String mimeForExtension(String ext) {
        switch (ext) {
            case "apk":
                return "application/vnd.android.package-archive";
            case "aab":
                return "application/octet-stream";
            case "pdf":
                return "application/pdf";
            case "zip":
                return "application/zip";
            case "rar":
                return "application/vnd.rar";
            case "7z":
                return "application/x-7z-compressed";
            case "gz":
                return "application/gzip";
            case "tar":
                return "application/x-tar";
            case "jar":
                return "application/java-archive";
            case "epub":
                return "application/epub+zip";
            case "png":
                return "image/png";
            case "jpg":
            case "jpeg":
                return "image/jpeg";
            case "gif":
                return "image/gif";
            case "webp":
                return "image/webp";
            case "svg":
                return "image/svg+xml";
            case "mp4":
                return "video/mp4";
            case "webm":
                return "video/webm";
            case "mov":
                return "video/quicktime";
            case "mkv":
                return "video/x-matroska";
            case "mp3":
                return "audio/mpeg";
            case "wav":
                return "audio/wav";
            case "ogg":
                return "audio/ogg";
            case "flac":
                return "audio/flac";
            case "m4a":
                return "audio/mp4";
            case "txt":
            case "md":
            case "log":
                return "text/plain";
            case "csv":
                return "text/csv";
            case "json":
                return "application/json";
            case "xml":
                return "application/xml";
            case "html":
            case "htm":
                return "text/html";
            case "doc":
                return "application/msword";
            case "docx":
                return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xls":
                return "application/vnd.ms-excel";
            case "xlsx":
                return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "ppt":
                return "application/vnd.ms-powerpoint";
            case "pptx":
                return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            default:
                return null;
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        MatrixCursor cursor = new MatrixCursor(
                new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try {
            File f = resolve(uri);
            cursor.addRow(new Object[]{f.getName(), f.length()});
        } catch (FileNotFoundException ignored) {
        }
        return cursor;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection,
                      String[] selectionArgs) {
        throw new UnsupportedOperationException("read-only");
    }
}
