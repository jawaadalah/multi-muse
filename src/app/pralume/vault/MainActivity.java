package app.pralume.vault;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentCallbacks2;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.database.Cursor;
import android.graphics.drawable.Icon;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Build;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.webkit.MimeTypeMap;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ValueCallback;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.pralume.vault.data.Profile;
import app.pralume.vault.data.ProfileRepository;
import app.pralume.vault.data.SettingsStore;
import app.pralume.vault.security.AppLock;
import app.pralume.vault.security.DeviceInfo;
import app.pralume.vault.ui.DownloadsView;
import app.pralume.vault.ui.HistoryView;
import app.pralume.vault.ui.Lang;
import app.pralume.vault.ui.ProfileListView;
import app.pralume.vault.ui.SecurityView;
import app.pralume.vault.ui.Theme;
import app.pralume.vault.web.BrowserEngine;
import app.pralume.vault.web.DownloadHelper;
import app.pralume.vault.web.NavigationPolicy;

/**
 * Layar utama + panel sesi samping (drawer).
 * Koordinator multi-agent: modul data/security, web, ui dirakit di sini.
 */
public class MainActivity extends Activity {

    private static final int REQ_FILE_CHOOSER = 4712;
    private static final int REQ_NOTIFICATIONS = 4713;
    private static final int REQ_AVATAR = 4714;
    private static final int REQ_STORAGE = 4715;
    private static final String EXTRA_PROFILE_ID = "profile_id";
    private static final String EXTRA_OPEN_DOWNLOADS = "open_downloads";
    private static final String DOWNLOAD_CHANNEL = "downloads";

    private ProfileRepository repo;
    private SettingsStore settings;

    private FrameLayout root;
    private FrameLayout content;
    private View scrim;
    private LinearLayout drawer;
    private boolean drawerOpen = false;

    /**
     * Cache sesi keep-alive: WebView profil yang pernah dibuka tidak
     * dihancurkan saat ganti profil, hanya dijeda. Ini sekaligus
     * menghilangkan jalur force-close destroy/create WebView berulang
     * dan membuat ganti profil instan tanpa memuat ulang muse.ai.
     * Strategi 10 profil irit baterai, tiga tingkat:
     *  - AKTIF: 1 sesi berjalan penuh.
     *  - HANGAT: beberapa sesi (adaptif RAM, 2-5) tetap hidup tapi
     *    dijeda + renderer di-waive; pindah instan, CPU ~nol.
     *  - DINGIN: profil selebihnya (state disimpan maks 10) WebView-nya
     *    dihancurkan; dibuka lagi dipulihkan dari state + cache HTTP,
     *    sesi login tetap dari profil WebView. Tidak memakai RAM/CPU.
     * Prewarm latar berurutan dan sadar baterai: hemat daya / baterai
     * rendah tanpa cas hanya memanaskan sedikit, normal/cas lebih banyak.
     */
    private static final int MAX_COLD_STATES = 12;
    /** Prewarm diam dulu sesudah user ganti profil manual. */
    private static final long PREWARM_QUIET_AFTER_MANUAL_MS = 15000;

    private static final class Session {
        Profile profile;
        BrowserEngine engine;
        View screen;
        View toolbar;
        View warn;
        ProgressBar progress;
        TextView title;
        View findBar;
        EditText findInput;
        TextView findCount;
        View errorOverlay;
        TextView errorText;
        String lastErrorUrl;
        boolean started;
        int lastProgress = -1;
        Runnable findRunnable;
        int loadRetryCount;
        Runnable loadRetryRunnable;
        String retryUrl;
        Runnable loadWatchdogRunnable;
        long lastProgressAt;
        boolean slowToastShown;
    }

    private static final class ActiveDownload {
        String key;
        String profileId;
        String profileLabel;
        String fileName;
        String suggestedName;
        long downloaded;
        long total = -1;
        long startedAt;
        long lastBytes;
        long lastAt;
        long speedBps;
        boolean cancelled;
        Runnable cancelAction;
        File partialFile;
    }

    private final LinkedHashMap<String, Session> sessions =
            new LinkedHashMap<>(16, 0.75f, true);
    private final LinkedHashMap<String, Bundle> coldStates =
            new LinkedHashMap<>(16, 0.75f, true);
    private final LinkedHashMap<String, String> coldUrls =
            new LinkedHashMap<>(16, 0.75f, true);
    private Session currentSession;
    private boolean browserVisible = false;
    private boolean switchingProfile = false;
    private final Handler prewarmHandler = new Handler(Looper.getMainLooper());
    private Runnable prewarmRunnable;
    private long lastManualSwitchAt = 0;
    private int cachedWarmLimit = -1;
    private long cachedWarmLimitAt = 0;
    private final java.util.Map<String, String> repairedDownloadSignatures =
            new java.util.HashMap<>();

    private int drawerWidth;
    private boolean lockPromptInFlight = false;
    private boolean crashReportPending = false;
    private Profile currentProfile;

    private View lockOverlay;
    private boolean unlocked = false;
    private boolean wentBackground = false;
    private boolean suppressNextLock = false;
    private long suppressLockSince = 0;
    private final java.util.Set<AlertDialog> activeDialogs =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private Profile downloadsVisibleProfile;
    private final java.util.Set<String> exportsInFlight =
            java.util.Collections.newSetFromMap(
                    new java.util.concurrent.ConcurrentHashMap<>());
    private boolean externalDialogShowing = false;
    private boolean onProfileList = true;

    private ValueCallback<Uri[]> fileCallback;

    private final LinkedHashMap<String, ActiveDownload> activeDownloads =
            new LinkedHashMap<>();
    private String downloadsVisibleProfileId;
    private long lastDownloadsRefreshAt;
    private String previousProfileId;
    private String pendingAvatarProfileId;
    private String pendingProfileId;
    private String pendingUrl;
    private boolean pendingOpenDownloads;
    private boolean autoOpenPending;
    private ConnectivityManager.NetworkCallback networkCallback;

    private float touchDownX;
    private boolean edgeSwipeCandidate = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        repo = new ProfileRepository(this);
        settings = new SettingsStore(this);
        Theme.applyPalette(settings.themeId());
        applySystemBars();
        // Panaskan Safe Browsing sejak awal agar pemeriksaan halaman
        // pertama tidak menunggu inisialisasi.
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            try {
                android.webkit.WebView.startSafeBrowsing(this,
                        success -> { });
            } catch (Throwable ignored) {
            }
        }
        try {
            android.webkit.WebView.setWebContentsDebuggingEnabled(false);
        } catch (Throwable ignored) {
        }

        root = new FrameLayout(this);
        root.setBackgroundColor(Theme.BG);

        content = new FrameLayout(this);
        root.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        scrim = new View(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(v -> closeDrawer());
        root.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setBackgroundColor(Theme.DRAWER);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int drawerW = Math.min(Theme.dp(this, 320), (int) (screenW * 0.86f));
        drawerWidth = drawerW;
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                drawerW, ViewGroup.LayoutParams.MATCH_PARENT);
        dlp.gravity = Gravity.START;
        drawer.setLayoutParams(dlp);
        drawer.setTranslationX(-drawerW);
        drawer.setVisibility(View.INVISIBLE);
        root.addView(drawer);

        setContentView(root);
        captureIntent(getIntent());
        autoOpenPending = settings.autoOpenLast();
        registerNetworkCallback();
        // Shortcut ikon tidak menghalangi frame pertama: bangun sesudah
        // layar awal tampil (dekode avatar + IPC ShortcutManager).
        root.postDelayed(this::updateDynamicShortcuts, 1500);

        // Anti force-close: kegagalan membangun layar awal / kunci aplikasi
        // ditampilkan sebagai layar kesalahan yang bisa di-screenshot,
        // bukan aplikasi mati tanpa penjelasan.
        try {
            showProfiles();
        } catch (Throwable t) {
            showFallbackError(t);
        }
        try {
            crashReportPending = new File(getFilesDir(), "crash-last.txt").isFile();
            maybeLock(true);
            if (unlocked) {
                showCrashReportIfAny();
                processPendingIntentOrAutoOpen();
                schedulePrewarm(1200);
            }
        } catch (Throwable t) {
            unlocked = true;
            hideLockOverlay();
            toast("Kunci aplikasi gagal dibuka: " + t.getClass().getSimpleName());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        captureIntent(intent);
        if (unlocked) {
            processPendingIntentOrAutoOpen();
        }
    }

    /** Tangkap shortcut profil / tautan muse.ai dari aplikasi lain. */
    private void captureIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        try {
            String profileId = intent.getStringExtra(EXTRA_PROFILE_ID);
            if (profileId != null && !profileId.trim().isEmpty()) {
                pendingProfileId = profileId;
            }
            if (intent.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false)) {
                pendingOpenDownloads = true;
            }
            Uri data = intent.getData();
            if (data != null && "https".equalsIgnoreCase(data.getScheme())
                    && data.getHost() != null
                    && (data.getHost().equals("muse.ai")
                            || data.getHost().endsWith(".muse.ai"))) {
                pendingUrl = data.toString();
            }
        } catch (Throwable ignored) {
        }
    }

    private void processPendingIntentOrAutoOpen() {
        if (!unlocked || lockOverlay != null) {
            return;
        }
        if (pendingProfileId != null || pendingUrl != null
                || pendingOpenDownloads) {
            String profileId = pendingProfileId;
            String url = pendingUrl;
            boolean openDownloads = pendingOpenDownloads;
            pendingProfileId = null;
            pendingUrl = null;
            pendingOpenDownloads = false;
            autoOpenPending = false;
            Profile target = null;
            if (profileId != null) {
                try {
                    target = repo.get(profileId);
                } catch (Throwable ignored) {
                }
            }
            if (target == null && profileId != null) {
                // Shortcut/notifikasi profil yang sudah dihapus:
                // jangan diam-diam membuka profil lain.
                toast("Profil itu sudah dihapus.");
                showProfiles();
                return;
            }
            if (target == null) {
                target = lastActiveProfile();
            }
            if (target == null) {
                List<Profile> profiles = safeProfiles();
                if (!profiles.isEmpty()) {
                    target = profiles.get(0);
                }
            }
            if (target == null) {
                toast(Lang.t(this, "Pilih profil dulu."));
                showProfiles();
                return;
            }
            if (openDownloads && url == null) {
                currentProfile = target;
                showDownloadsFor(target);
                return;
            }
            openProfile(target);
            if (url != null && currentSession != null) {
                currentSession.started = true;
                currentSession.engine.loadUrlOrHome(url);
            }
            return;
        }
        if (autoOpenPending) {
            autoOpenPending = false;
            if (settings.autoOpenLast() && currentSession == null) {
                Profile last = lastActiveProfile();
                if (last != null) {
                    openProfile(last);
                }
            }
        }
    }

    private Profile lastActiveProfile() {
        String activeId = settings.activeProfileId();
        if (activeId == null) {
            return null;
        }
        try {
            return repo.get(activeId);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Shortcut tekan-lama ikon aplikasi: maks 4 profil (disematkan dulu). */
    private void updateDynamicShortcuts() {
        if (Build.VERSION.SDK_INT < 25) {
            return;
        }
        try {
            ShortcutManager manager = getSystemService(ShortcutManager.class);
            if (manager == null) {
                return;
            }
            List<Profile> allProfiles = safeProfiles();
            java.util.Map<String, String> shortcutInitials =
                    avatarInitialsByProfile(allProfiles);
            List<Profile> profiles = sortedProfiles(allProfiles);
            List<ShortcutInfo> shortcuts = new ArrayList<>();
            for (Profile profile : profiles) {
                if (shortcuts.size() >= 4) {
                    break;
                }
                Intent intent = new Intent(this, MainActivity.class);
                intent.setAction(Intent.ACTION_VIEW);
                intent.putExtra(EXTRA_PROFILE_ID, profile.id);
                android.graphics.Bitmap photo = loadAvatarBitmap(profile);
                String initials = shortcutInitials.get(profile.id);
                int rank = profileRank(profile, allProfiles);
                android.graphics.Bitmap iconBitmap = photo != null ? photo
                        : Theme.avatarBitmap(
                                initials == null
                                        ? Theme.initialsFor(profile.label)
                                        : initials,
                                Theme.avatarColorForIndex(rank),
                                Theme.avatarPatternForIndex(rank), 192);
                shortcuts.add(new ShortcutInfo.Builder(this, "profile_" + profile.id)
                        .setShortLabel(profile.label)
                        .setLongLabel(profile.label + " · " + profile.code())
                        .setIcon(Icon.createWithBitmap(iconBitmap))
                        .setIntent(intent)
                        .build());
            }
            manager.setDynamicShortcuts(shortcuts);
        } catch (Throwable ignored) {
        }
    }

    /** Profil disematkan di atas, lalu terakhir dipakai, lalu urutan buat. */
    private List<Profile> sortedProfiles(List<Profile> profiles) {
        List<Profile> sorted = new ArrayList<>();
        if (profiles != null) {
            sorted.addAll(profiles);
        }
        // Baca prefs sekali per profil, bukan tiap perbandingan sortir.
        java.util.Map<String, Boolean> pinned = new java.util.HashMap<>();
        java.util.Map<String, Long> lastOpened = new java.util.HashMap<>();
        for (Profile profile : sorted) {
            pinned.put(profile.id, settings.profilePinned(profile.id));
            lastOpened.put(profile.id,
                    settings.profileLastOpenedAt(profile.id));
        }
        Collections.sort(sorted, Comparator
                .comparing((Profile profile) ->
                        !Boolean.TRUE.equals(pinned.get(profile.id)))
                .thenComparing(Comparator.comparingLong(
                        (Profile profile) -> {
                            Long v = lastOpened.get(profile.id);
                            return v == null ? 0L : v;
                        }).reversed())
                .thenComparingLong(profile -> profile.createdAt));
        return sorted;
    }

    /** Warna avatar unik menurut urutan buat profil (stabil, maks 10 unik). */
    private int profileAvatarColor(Profile profile, List<Profile> all) {
        // Peringkat urutan buat dalam satu lintasan (tanpa sortir ulang
        // untuk tiap baris drawer/daftar).
        int rank = 0;
        boolean found = false;
        for (Profile other : all) {
            if (other.id.equals(profile.id)) {
                found = true;
            } else if (other.createdAt < profile.createdAt
                    || (other.createdAt == profile.createdAt
                            && other.id.compareTo(profile.id) < 0)) {
                rank++;
            }
        }
        return found ? Theme.avatarColorForIndex(rank)
                : Theme.avatarColor(profile.id);
    }

    /** Inisial anti-duplikat per profil (urutan buat stabil). */
    private java.util.Map<String, String> avatarInitialsByProfile(
            List<Profile> profiles) {
        List<Profile> byCreated = new ArrayList<>(profiles);
        Collections.sort(byCreated, Comparator
                .comparingLong((Profile profile) -> profile.createdAt)
                .thenComparing(profile -> profile.id));
        List<String> labels = new ArrayList<>();
        for (Profile profile : byCreated) {
            labels.add(profile.label);
        }
        List<String> initials = Theme.uniqueInitials(labels);
        java.util.Map<String, String> map = new java.util.HashMap<>();
        for (int i = 0; i < byCreated.size(); i++) {
            map.put(byCreated.get(i).id, initials.get(i));
        }
        return map;
    }

    /** Peringkat urutan buat profil (untuk warna + pola avatar). */
    private int profileRank(Profile profile, List<Profile> all) {
        int rank = 0;
        for (Profile other : all) {
            if (!other.id.equals(profile.id)
                    && (other.createdAt < profile.createdAt
                            || (other.createdAt == profile.createdAt
                                    && other.id.compareTo(profile.id) < 0))) {
                rank++;
            }
        }
        return rank;
    }

    /** Menu cepat tekan lama profil: buka/semat/edit/unduhan/riwayat/hapus. */
    private void showProfileMenu(Profile profile) {
        if (profile == null) {
            return;
        }
        boolean pinned = settings.profilePinned(profile.id);
        String[] items = {
                Lang.t(this, "Buka"),
                Lang.t(this, pinned ? "Lepas sematan" : "Sematkan"),
                Lang.t(this, "Edit"),
                Lang.t(this, "Unduhan"),
                Lang.t(this, "Foto profil"),
                Lang.t(this, "Hapus")};
        showDialog(new AlertDialog.Builder(this)
                .setTitle(profile.label + " · " + sessionStatusLabel(profile))
                .setItems(items, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            closeDrawer();
                            openProfile(profile);
                            break;
                        case 1:
                            settings.setProfilePinned(profile.id, !pinned);
                            updateDynamicShortcuts();
                            if (drawerOpen) {
                                rebuildDrawer();
                            } else if (onProfileList) {
                                showProfiles();
                            }
                            break;
                        case 2:
                            closeDrawer();
                            promptEditProfile(profile);
                            break;
                        case 3:
                            closeDrawer();
                            showDownloadsFor(profile);
                            break;
                        case 4:
                            showAvatarMenu(profile);
                            break;
                        case 5:
                            closeDrawer();
                            confirmDeleteProfile(profile);
                            break;
                        default:
                            break;
                    }
                }));
    }

    /**
     * Foto profil dipilih manual dari galeri per profil. Otomatis dari
     * akun Muse tidak dipakai: tidak ada API resmi foto akun, dan
     * aplikasi sengaja tidak membaca cookie/isi halaman WebView;
     * mengorek DOM halaman login rapuh dan bisa salah ambil gambar.
     */
    private void showAvatarMenu(Profile profile) {
        boolean hasPhoto = false;
        try {
            hasPhoto = ProfileRepository.avatarFile(this, profile.id).isFile();
        } catch (Throwable ignored) {
        }
        String[] items = hasPhoto
                ? new String[]{Lang.t(this, "Pilih foto dari galeri"),
                        Lang.t(this, "Hapus foto")}
                : new String[]{Lang.t(this, "Pilih foto dari galeri")};
        showDialog(new AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "Foto profil") + " · " + profile.label)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        pickAvatar(profile);
                    } else {
                        deleteAvatar(profile);
                    }
                }));
    }

    private void pickAvatar(Profile profile) {
        pendingAvatarProfileId = profile.id;
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            suppressNextLock = true;
            suppressLockSince = System.currentTimeMillis();
            startActivityForResult(Intent.createChooser(intent,
                    Lang.t(this, "Pilih foto dari galeri")), REQ_AVATAR);
        } catch (Throwable t) {
            suppressNextLock = false;
            pendingAvatarProfileId = null;
            toast(Lang.t(this, "Gagal membaca foto itu."));
        }
    }

    private void deleteAvatar(Profile profile) {
        try {
            File file = ProfileRepository.avatarFile(this, profile.id);
            if (file.isFile() && file.delete()) {
                toast(Lang.t(this, "Foto profil dihapus."));
            }
        } catch (Throwable ignored) {
        }
        refreshAvatarUi();
    }

    private void refreshAvatarUi() {
        updateDynamicShortcuts();
        if (drawerOpen) {
            rebuildDrawer();
        } else if (onProfileList) {
            showProfiles();
        }
    }

    /** Muat foto profil tersimpan, atau null bila belum dipilih. */
    private android.graphics.Bitmap loadAvatarBitmap(Profile profile) {
        try {
            return Theme.cachedAvatar(
                    ProfileRepository.avatarFile(this, profile.id));
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * Simpan foto pilihan user: hormati rotasi EXIF, potong persegi
     * tengah, kecilkan 256x256 JPEG ke folder profil. Berkas asal dari
     * galeri tidak disalin utuh dan tidak diunggah ke mana pun.
     */
    private boolean saveAvatarFromUri(String profileId, Uri uri) {
        try {
            int rotation = 0;
            try (InputStream exifIn = getContentResolver().openInputStream(uri)) {
                if (exifIn != null) {
                    android.media.ExifInterface exif =
                            new android.media.ExifInterface(exifIn);
                    int orientation = exif.getAttributeInt(
                            android.media.ExifInterface.TAG_ORIENTATION,
                            android.media.ExifInterface.ORIENTATION_NORMAL);
                    if (orientation
                            == android.media.ExifInterface.ORIENTATION_ROTATE_90) {
                        rotation = 90;
                    } else if (orientation
                            == android.media.ExifInterface.ORIENTATION_ROTATE_180) {
                        rotation = 180;
                    } else if (orientation
                            == android.media.ExifInterface.ORIENTATION_ROTATE_270) {
                        rotation = 270;
                    }
                }
            } catch (Throwable ignored) {
            }

            android.graphics.BitmapFactory.Options bounds =
                    new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                android.graphics.BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return false;
            }
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= 512
                    && bounds.outHeight / (sample * 2) >= 512) {
                sample *= 2;
            }
            android.graphics.BitmapFactory.Options options =
                    new android.graphics.BitmapFactory.Options();
            options.inSampleSize = sample;
            android.graphics.Bitmap bitmap;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                bitmap = android.graphics.BitmapFactory.decodeStream(
                        in, null, options);
            }
            if (bitmap == null) {
                return false;
            }
            if (rotation != 0) {
                android.graphics.Matrix matrix = new android.graphics.Matrix();
                matrix.postRotate(rotation);
                bitmap = android.graphics.Bitmap.createBitmap(bitmap, 0, 0,
                        bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            }
            int side = Math.min(bitmap.getWidth(), bitmap.getHeight());
            int x = (bitmap.getWidth() - side) / 2;
            int y = (bitmap.getHeight() - side) / 2;
            android.graphics.Bitmap square = android.graphics.Bitmap
                    .createBitmap(bitmap, x, y, side, side);
            android.graphics.Bitmap scaled = android.graphics.Bitmap
                    .createScaledBitmap(square, 256, 256, true);

            File target = ProfileRepository.avatarFile(this, profileId);
            File parent = target.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            File temp = new File(parent, "avatar.jpg.tmp");
            try (FileOutputStream out = new FileOutputStream(temp)) {
                if (!scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG,
                        88, out)) {
                    return false;
                }
                out.flush();
            }
            if (target.exists() && !target.delete()) {
                return false;
            }
            return temp.renameTo(target);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Quick switch: lompat ke profil yang dipakai sebelum profil aktif. */
    private void switchToPreviousProfile() {
        if (previousProfileId == null
                || (currentProfile != null
                        && previousProfileId.equals(currentProfile.id))) {
            toast(Lang.t(this, "Belum ada profil sebelumnya."));
            return;
        }
        Profile target = null;
        try {
            target = repo.get(previousProfileId);
        } catch (Throwable ignored) {
        }
        if (target == null) {
            previousProfileId = null;
            toast(Lang.t(this, "Belum ada profil sebelumnya."));
            return;
        }
        toast(Lang.t(this, "Profil sebelumnya") + ": " + target.label);
        openProfile(target);
    }

    /**
     * Jaringan stabil: callback jaringan bawaan (satu jaringan aktif,
     * bukan tiap antarmuka), mode cache WebView mengikuti keadaan
     * online/offline, dan halaman error dimuat ulang sesudah koneksi
     * kembali dengan jeda singkat agar jaringan sempat stabil.
     */
    private void registerNetworkCallback() {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return;
            }
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    root.post(() -> {
                        for (Session session : sessions.values()) {
                            if (session != null && session.engine != null) {
                                session.engine.applyNetworkCacheMode(true);
                            }
                        }
                        root.postDelayed(() -> {
                            if (browserVisible && currentSession != null
                                    && currentSession.errorOverlay != null
                                    && currentSession.errorOverlay
                                            .getVisibility() == View.VISIBLE) {
                                currentSession.loadRetryCount = 0;
                                hideSessionError(currentSession);
                                if (currentSession.lastErrorUrl != null) {
                                    currentSession.engine.loadUrlOrHome(
                                            currentSession.lastErrorUrl);
                                } else {
                                    currentSession.engine.reload();
                                }
                            }
                        }, 800);
                    });
                }

                @Override
                public void onLost(Network network) {
                    root.post(() -> {
                        if (BrowserEngine.isOnline(MainActivity.this)) {
                            return;
                        }
                        for (Session session : sessions.values()) {
                            if (session != null && session.engine != null) {
                                session.engine.applyNetworkCacheMode(false);
                            }
                        }
                        if (browserVisible) {
                            toast(Lang.t(MainActivity.this,
                                    "Koneksi terputus. Halaman dari cache tetap bisa dibuka."));
                        }
                    });
                }
            };
            cm.registerDefaultNetworkCallback(networkCallback);
        } catch (Throwable ignored) {
            networkCallback = null;
        }
    }

    // ---------- kunci aplikasi ----------

    private void maybeLock(boolean firstLaunch) {
        if (!settings.appLockEnabled()) {
            unlocked = true;
            hideLockOverlay();
            return;
        }
        if (!AppLock.canUse(this)) {
            unlocked = true;
            hideLockOverlay();
            if (firstLaunch) {
                toast("Perangkat belum punya kunci layar, kunci aplikasi dilewati. "
                        + "Pasang PIN/pola/sidik jari di pengaturan perangkat.");
            }
            return;
        }
        if (lockPromptInFlight) {
            return;
        }
        unlocked = false;
        if (currentSession != null) {
            currentSession.engine.pause();
        }
        showLockOverlay();
        lockPromptInFlight = true;
        AppLock.prompt(this, new AppLock.Callback() {
            @Override
            public void onUnlocked() {
                lockPromptInFlight = false;
                unlocked = true;
                hideLockOverlay();
                if (browserVisible && currentSession != null) {
                    currentSession.engine.resume();
                }
                if (crashReportPending) {
                    showCrashReportIfAny();
                }
                processPendingIntentOrAutoOpen();
                schedulePrewarm(1200);
            }

            @Override
            public void onFailed(String msg) {
                lockPromptInFlight = false;
                toast(msg);
            }
        });
    }

    private void showLockOverlay() {
        if (lockOverlay != null) {
            return;
        }
        // Dialog adalah window terpisah di atas overlay: tutup semua
        // agar tidak bisa diketuk sebelum kunci dibuka.
        for (AlertDialog dialog : new ArrayList<>(activeDialogs)) {
            try {
                dialog.dismiss();
            } catch (Throwable ignored) {
            }
        }
        activeDialogs.clear();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(Theme.BG);
        int pad = Theme.dp(this, 32);
        box.setPadding(pad, pad, pad, pad);

        android.widget.ImageView logo = Theme.logo(this, 92);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(
                Theme.dp(this, 92), Theme.dp(this, 92));
        logoLp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(logo, logoLp);
        box.addView(Theme.spacer(this, 18));
        TextView title = Theme.text(this, "Privat Muse", 28, Theme.TEXT, true);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        box.addView(Theme.spacer(this, 8));
        TextView sub = Theme.text(this, Lang.t(this, "Terkunci"), 16, Theme.MUTED, false);
        sub.setGravity(Gravity.CENTER);
        box.addView(sub);
        box.addView(Theme.spacer(this, 24));
        Button unlock = Theme.button(this, Lang.t(this, "Buka kunci"), true);
        unlock.setOnClickListener(v -> maybeLock(false));
        box.addView(unlock, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 56)));

        lockOverlay = box;
        root.addView(lockOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void hideLockOverlay() {
        if (lockOverlay != null) {
            root.removeView(lockOverlay);
            lockOverlay = null;
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (unlocked && settings.appLockEnabled()) {
            if (!suppressNextLock) {
                wentBackground = true;
            } else if (suppressLockSince > 0
                    && System.currentTimeMillis() - suppressLockSince
                            > 120000) {
                // Keluar untuk pemilih berkas/tautan eksternal lebih
                // dari 2 menit dianggap benar-benar ke latar.
                wentBackground = true;
            }
        }
        suppressNextLock = false;
        suppressLockSince = 0;
    }

    @Override
    protected void onPause() {
        cancelPrewarm();
        // Semua sesi dijeda, termasuk yang sedang dipanaskan di latar,
        // agar tidak ada WebView yang tetap bekerja saat aplikasi pergi.
        for (Session session : sessions.values()) {
            if (session != null && session.engine != null) {
                session.engine.pause();
            }
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applySystemBars();
        if (wentBackground) {
            wentBackground = false;
            maybeLock(false);
        }
        if (unlocked && browserVisible && currentSession != null) {
            currentSession.engine.resume();
        }
        if (unlocked) {
            schedulePrewarm(1800);
        }
        // Bendera penekan kunci hanya berlaku untuk satu perjalanan keluar
        // (pemilih berkas/tautan eksternal). Bila onStop tidak sempat
        // mengonsumsinya, bersihkan di sini agar kunci latar berikutnya
        // tidak ikut tertekan.
        suppressNextLock = false;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applySystemBars();
        }
    }

    // ---------- layar profil ----------

    private void showProfiles() {
        downloadsVisibleProfileId = null;
        if (currentSession != null) {
            currentSession.engine.pause();
        }
        browserVisible = false;
        onProfileList = true;
        boolean multi = BrowserEngine.multiProfileSupported();
        List<Profile> profiles = sortedProfiles(safeProfiles());
        Map<String, ProfileListView.Status> statuses = new LinkedHashMap<>();
        for (Profile profile : profiles) {
            statuses.put(profile.id, new ProfileListView.Status(
                    sessionStatusLabel(profile),
                    settings.profileLastOpenedAt(profile.id),
                    settings.profilePinned(profile.id),
                    sessionStatusKind(profile)));
        }
        View view;
        try {
            view = ProfileListView.build(this, profiles,
                settings.activeProfileId(), multi, statuses,
                new ProfileListView.Callback() {
                    @Override
                    public void onOpen(Profile p) {
                        openProfile(p);
                    }

                    @Override
                    public void onEdit(Profile p) {
                        promptEditProfile(p);
                    }

                    @Override
                    public void onCreate() {
                        promptCreateProfile();
                    }

                    @Override
                    public void onDelete(Profile p) {
                        confirmDeleteProfile(p);
                    }

                    @Override
                    public void onTogglePin(Profile p) {
                        settings.setProfilePinned(p.id,
                                !settings.profilePinned(p.id));
                        updateDynamicShortcuts();
                        showProfiles();
                    }

                    @Override
                    public void onProfileMenu(Profile p) {
                        showProfileMenu(p);
                    }
                });
        } catch (Throwable t) {
            showFallbackError(t);
            return;
        }
        setContent(view);
        if (unlocked) {
            schedulePrewarm(1500);
        }
    }

    /** Label status sesi: ● Aktif / ◐ Hangat / ○ Dingin. */
    /** Jenis status sesi: aktif / hangat / dingin untuk warna indikator. */
    private int sessionStatusKind(Profile profile) {
        if (profile != null && currentSession != null
                && currentProfile != null
                && profile.id.equals(currentProfile.id)
                && sessions.containsKey(profile.id)) {
            return Theme.STATUS_ACTIVE;
        }
        if (profile != null && sessions.containsKey(profile.id)) {
            return Theme.STATUS_WARM;
        }
        return Theme.STATUS_COLD;
    }

    private String sessionStatusLabel(Profile profile) {
        if (profile == null) {
            return "○ " + Lang.t(this, "Dingin");
        }
        if (currentSession != null && currentProfile != null
                && profile.id.equals(currentProfile.id)
                && sessions.containsKey(profile.id)) {
            return "● " + Lang.t(this, "Aktif");
        }
        if (sessions.containsKey(profile.id)) {
            return "◐ " + Lang.t(this, "Hangat");
        }
        return "○ " + Lang.t(this, "Dingin");
    }

    /** Daftar profil yang tidak pernah melempar (DB rusak -> daftar kosong). */
    private List<Profile> safeProfiles() {
        try {
            List<Profile> list = repo.list();
            return list == null ? java.util.Collections.emptyList() : list;
        } catch (Throwable t) {
            toast("Data profil gagal dibaca: " + t.getClass().getSimpleName());
            return java.util.Collections.emptyList();
        }
    }

    private int safeCount() {
        try {
            return repo.count();
        } catch (Throwable t) {
            return safeProfiles().size();
        }
    }

    /** Tampilkan dialog tanpa force close bila jendela sudah tidak valid. */
    private boolean showDialog(AlertDialog.Builder builder) {
        return showDialogForResult(builder) != null;
    }

    private AlertDialog showDialogForResult(AlertDialog.Builder builder) {
        try {
            if (isFinishing() || isDestroyed()) {
                return null;
            }
            AlertDialog dialog = builder.create();
            activeDialogs.add(dialog);
            dialog.setOnDismissListener(d -> activeDialogs.remove(dialog));
            dialog.show();
            return dialog;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Layar kesalahan terakhir: aplikasi tetap hidup, penyebab terbaca. */
    private void showFallbackError(Throwable t) {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER);
            box.setBackgroundColor(Theme.BG);
            int pad = Theme.dp(this, 28);
            box.setPadding(pad, pad, pad, pad);
            box.addView(Theme.text(this, "Privat Muse", 24, Theme.TEXT, true));
            box.addView(Theme.spacer(this, 10));
            String msg = t == null ? "" : t.getClass().getSimpleName()
                    + (t.getMessage() == null ? "" : ": " + t.getMessage());
            TextView detail = Theme.text(this,
                    "Layar gagal dibangun, aplikasi tidak ditutup.\n" + msg
                            + "\n\nScreenshot layar ini dan kirim ke pengembang.",
                    15, Theme.MUTED, false);
            box.addView(detail);
            box.addView(Theme.spacer(this, 20));
            Button retry = Theme.button(this, "Coba lagi", true);
            retry.setOnClickListener(v -> {
                try {
                    showProfiles();
                } catch (Throwable t2) {
                    showFallbackError(t2);
                }
            });
            box.addView(retry, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 56)));
            onProfileList = true;
            browserVisible = false;
            setContent(box);
        } catch (Throwable ignored) {
            // Bahkan layar kesalahan gagal: jangan lempar dari sini.
        }
    }

    private void promptCreateProfile() {
        if (!BrowserEngine.multiProfileSupported() && safeCount() >= 1) {
            toast(Lang.t(this, "MODE SATU PROFIL"));
            return;
        }
        EditText input = Theme.input(this, Lang.t(this, "mis. Akun utama"));
        input.setSingleLine(true);
        int pad = Theme.dp(this, 20);
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(pad, Theme.dp(this, 8), pad, 0);
        wrap.addView(input);
        showDialog(new AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "Nama profil"))
                .setView(wrap)
                .setPositiveButton(Lang.t(this, "Buat"), (d, w) -> {
                    String label = input.getText().toString().trim();
                    if (label.isEmpty()) {
                        label = Lang.t(this, "Profil") + " " + (safeCount() + 1);
                    }
                    try {
                        Profile p = repo.create(label);
                        settings.setActiveProfileId(p.id);
                        updateDynamicShortcuts();
                        openProfile(p);
                    } catch (Throwable e) {
                        toast("Profil gagal dibuat: " + e.getMessage());
                    }
                })
                .setNegativeButton(Lang.t(this, "Batal"), null));
    }

    /** Edit nama profil: sesi/folder/id tidak berubah, hanya label. */
    private void promptEditProfile(Profile p) {
        if (p == null || p.id == null) {
            return;
        }
        EditText input = Theme.input(this, Lang.t(this, "Nama profil"));
        input.setSingleLine(true);
        input.setText(p.label == null ? "" : p.label);
        input.setSelection(input.getText().length());
        int pad = Theme.dp(this, 20);
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(pad, Theme.dp(this, 8), pad, 0);
        wrap.addView(input);
        AlertDialog dialog = showDialogForResult(new AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "Edit") + " · " + p.code())
                .setView(wrap)
                .setPositiveButton(Lang.t(this, "Simpan"), null)
                .setNegativeButton(Lang.t(this, "Batal"), null));
        if (dialog != null) {
            // Override klik Simpan agar nama kosong tidak menutup dialog;
            // user bisa langsung memperbaiki teksnya.
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String label = input.getText().toString().trim();
                if (label.isEmpty()) {
                    toast(Lang.t(this, "Nama profil tidak boleh kosong."));
                    input.requestFocus();
                    return;
                }
                try {
                    if (repo.rename(p.id, label)) {
                        p.label = label;
                        if (currentProfile != null
                                && p.id.equals(currentProfile.id)) {
                            currentProfile.label = label;
                        }
                        Session cached = sessions.get(p.id);
                        if (cached != null) {
                            cached.profile.label = label;
                            if (cached.title != null) {
                                cached.title.setText(label + "  ·  " + p.code());
                            }
                        }
                        toast(Lang.t(this, "Profil diperbarui."));
                        dialog.dismiss();
                        updateDynamicShortcuts();
                        showProfiles();
                    } else {
                        toast("Profil tidak ditemukan.");
                    }
                } catch (Throwable t) {
                    toast("Profil gagal diubah: "
                            + t.getClass().getSimpleName());
                }
            });
        }
    }

    private void confirmDeleteProfile(Profile p) {
        if (p == null || p.id == null) {
            return;
        }
        showDialog(new AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "Hapus profil ini?"))
                .setMessage(p.label + " (" + p.code() + ")\n"
                        + Lang.t(this,
                        "Sesi dan unduhan profil ini akan dihapus dari perangkat."))
                .setPositiveButton(Lang.t(this, "Hapus"), (d, w) -> {
                    // Batalkan unduhan profil ini dulu agar foldernya
                    // tidak hidup lagi oleh callback unduhan.
                    for (ActiveDownload item
                            : new ArrayList<>(activeDownloads.values())) {
                        if (p.id.equals(item.profileId)) {
                            cancelDownload(item.key);
                        }
                    }
                    try {
                        coldStates.remove(p.id);
                        coldUrls.remove(p.id);
                        settings.clearProfilePrefs(p.id);
                        Session removed = sessions.remove(p.id);
                        if (removed != null) {
                            if (removed == currentSession) {
                                currentSession = null;
                                currentProfile = null;
                                browserVisible = false;
                            }
                            // Hancurkan WebView tertunda di luar callback
                            // dialog, baru hapus profil WebView-nya.
                            root.post(() -> {
                                removed.engine.destroy();
                                BrowserEngine.deleteWebViewProfile(p.id);
                            });
                        } else {
                            BrowserEngine.deleteWebViewProfile(p.id);
                        }
                        boolean deleted = repo.delete(p.id);
                        if (!deleted) {
                            toast("Folder profil gagal dihapus bersih; "
                                    + "metadata profil tetap dihapus.");
                        }
                        if (p.id.equals(settings.activeProfileId())) {
                            settings.setActiveProfileId(null);
                        }
                        toast(Lang.t(this, "Profil") + " " + p.code() + " "
                                + Lang.t(this, "Hapus").toLowerCase());
                    } catch (Throwable t) {
                        toast("Profil gagal dihapus: "
                                + t.getClass().getSimpleName());
                    }
                    updateDynamicShortcuts();
                    showProfiles();
                })
                .setNegativeButton(Lang.t(this, "Batal"), null));
    }

    // ---------- layar browser ----------

    private void openProfile(Profile p) {
        if (p == null || p.id == null) {
            toast(Lang.t(this, "Pilih profil dulu."));
            showProfiles();
            return;
        }
        if (switchingProfile) {
            return;
        }
        lastManualSwitchAt = System.currentTimeMillis();
        cancelPrewarm();
        Session cached = sessions.get(p.id);
        if (cached != null && !cached.engine.isDestroyed()) {
            // Jalur cepat: sesi masih hidup, tampilkan apa adanya.
            activateSession(cached, p);
            return;
        }
        if (cached != null) {
            sessions.remove(p.id);
        }
        Session created = null;
        try {
            try {
                created = createSession(p);
            } catch (Throwable first) {
                // Kemungkinan tekanan memori dari sesi hangat lain:
                // bebaskan semua sesi tidak aktif ke state dingin,
                // lalu coba buat sekali lagi sebelum menyerah.
                if (created != null) {
                    sessions.remove(p.id);
                    Session failed = created;
                    created = null;
                    root.post(() -> failed.engine.destroy());
                }
                evictDownTo(currentSession, 1);
                created = createSession(p);
            }
            activateSession(created, p);
        } catch (Throwable t) {
            // Sesi sebelumnya tidak disentuh sebelum sesi baru terbukti
            // jadi, jadi kegagalan tidak menjatuhkan aplikasi dan user
            // tetap berada di sesi yang sedang terbuka.
            if (created != null) {
                sessions.remove(p.id);
                Session failed = created;
                root.post(() -> failed.engine.destroy());
            }
            toast("Profil gagal dibuka: " + t.getClass().getSimpleName()
                    + (t.getMessage() == null ? "" : " - " + t.getMessage()));
            if (currentSession != null && currentProfile != null) {
                activateSession(currentSession, currentProfile);
            } else {
                showProfiles();
            }
        }
    }

    /** Bangun layar + mesin satu profil (belum ditampilkan, belum dimuat). */
    private Session createSession(Profile p) {
        Session session = new Session();
        session.profile = p;

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(Theme.BG);
        session.screen = screen;

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setBackgroundColor(Theme.SURFACE);
        toolbar.setPadding(Theme.dp(this, 8), Theme.dp(this, 6),
                Theme.dp(this, 8), Theme.dp(this, 6));
        session.toolbar = toolbar;

        android.widget.ImageButton menuButton =
                toolbarButton(Theme.ICON_MENU, v -> openDrawer());
        menuButton.setContentDescription(Lang.t(this, "Menu") + ", "
                + Lang.t(this, "Profil sebelumnya"));
        menuButton.setOnLongClickListener(v -> {
            switchToPreviousProfile();
            return true;
        });
        toolbar.addView(menuButton);
        toolbar.addView(toolbarButton(Theme.ICON_BACK, v -> showProfiles()));

        TextView title = Theme.text(this, p.label + "  ·  " + p.code(),
                14, Theme.TEXT, true);
        title.setSingleLine(true);
        session.title = title;
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.leftMargin = Theme.dp(this, 6);
        toolbar.addView(title, titleLp);

        toolbar.addView(toolbarButton(Theme.ICON_SEARCH,
                v -> toggleFindBar(session)));
        toolbar.addView(toolbarButton(Theme.ICON_REFRESH, v -> {
            session.loadRetryCount = 0;
            if (session.engine != null) {
                session.engine.reload();
            }
        }));
        toolbar.addView(toolbarButton(Theme.ICON_DOWNLOAD, v -> showDownloads()));
        screen.addView(toolbar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 52)));

        session.findBar = buildFindBar(session);
        session.findBar.setVisibility(View.GONE);
        screen.addView(session.findBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 56)));

        ProgressBar progress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgress(0);
        if (progress.getProgressDrawable() != null) {
            progress.getProgressDrawable().setColorFilter(
                    Theme.ACCENT, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        session.progress = progress;
        screen.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 3)));

        session.engine = new BrowserEngine(this, p, settings,
                new BrowserEngine.Listener() {
                    @Override
                    public void onProgress(int percent) {
                        if (percent != session.lastProgress) {
                            session.lastProgressAt =
                                    System.currentTimeMillis();
                        }
                        // Callback progres datang sangat sering; sentuh
                        // UI hanya bila berubah berarti / selesai.
                        if (session.progress != null
                                && (percent >= 100 || session.lastProgress < 0
                                        || Math.abs(percent
                                                - session.lastProgress) >= 2)) {
                            session.lastProgress = percent;
                            session.progress.setProgress(percent);
                            session.progress.setVisibility(
                                    percent >= 100 ? View.GONE : View.VISIBLE);
                        }
                        if (percent >= 100) {
                            session.loadRetryCount = 0;
                        }
                        if (percent >= 100 && session != currentSession) {
                            // Sesi latar selesai dipanaskan: jeda agar
                            // tidak memakai CPU/baterai diam-diam.
                            session.engine.pause();
                        }
                    }

                    @Override
                    public void onTitle(String title) {
                        // Judul profil tetap ditampilkan; judul halaman
                        // tidak menimpa identitas sesi.
                    }

                    @Override
                    public void onExternalUrl(String url) {
                        if (session == currentSession) {
                            confirmExternal(url);
                        }
                    }

                    @Override
                    public void onMicPermission(
                            android.webkit.PermissionRequest request) {
                        handleMicPermission(request);
                    }

                    @Override
                    public void onError(String msg) {
                        if (session == currentSession) {
                            toast(msg);
                        }
                    }

                    @Override
                    public void onDownload(String url, String contentDisposition,
                                           String mimeType, String userAgent,
                                           String suggestedName) {
                        if (sessions.get(session.profile.id) == session) {
                            startDownload(session, url, contentDisposition,
                                    mimeType, userAgent, suggestedName);
                        }
                    }

                    @Override
                    public void onRendererGone() {
                        // Renderer dibunuh sistem demi RAM: tandai belum
                        // mulai agar aktivasi berikutnya membangun ulang
                        // + memulihkan halaman. Bila ini sesi aktif,
                        // bangun ulang sekarang agar layar tidak kosong.
                        session.started = false;
                        if (session == currentSession && browserVisible) {
                            root.post(() -> {
                                if (session == currentSession
                                        && sessions.get(session.profile.id)
                                                == session) {
                                    activateSession(session, session.profile);
                                }
                            });
                        }
                    }

                    @Override
                    public void onPageStarted(String url) {
                        // Navigasi baru membatalkan retry tertunda agar
                        // halaman pilihan user tidak ditimpa halaman gagal.
                        if (session.loadRetryRunnable != null
                                && url != null
                                && !url.equals(session.retryUrl)) {
                            root.removeCallbacks(session.loadRetryRunnable);
                            session.loadRetryRunnable = null;
                            session.loadRetryCount = 0;
                        }
                        hideSessionError(session);
                        session.slowToastShown = false;
                        session.lastProgressAt = System.currentTimeMillis();
                        if (session.loadWatchdogRunnable != null) {
                            root.removeCallbacks(
                                    session.loadWatchdogRunnable);
                        }
                        // Pengawas muat macet: bila 25 detik tanpa
                        // kemajuan berarti, beri tahu user koneksi
                        // lambat tetapi halaman tetap dimuat (tidak
                        // dimuat ulang paksa yang membuang progres).
                        session.loadWatchdogRunnable = () -> {
                            session.loadWatchdogRunnable = null;
                            if (session == currentSession
                                    && !session.slowToastShown
                                    && session.lastProgress >= 0
                                    && session.lastProgress < 100
                                    && System.currentTimeMillis()
                                            - session.lastProgressAt
                                            >= 24000) {
                                session.slowToastShown = true;
                                toast(Lang.t(MainActivity.this,
                                        "Koneksi lambat, halaman tetap dimuat…"));
                            }
                        };
                        root.postDelayed(session.loadWatchdogRunnable, 25000);
                    }

                    @Override
                    public void onPageFinished(String url, String title) {
                        hideSessionError(session);
                        if (session.progress != null) {
                            session.progress.setVisibility(View.GONE);
                        }
                        session.lastProgress = -1;
                        // JANGAN reset loadRetryCount di sini: halaman
                        // error juga memicu onPageFinished, reset akan
                        // membuat retry berputar tanpa batas. Reset
                        // hanya saat progres mencapai 100% (sukses).
                        if (session.loadWatchdogRunnable != null) {
                            root.removeCallbacks(
                                    session.loadWatchdogRunnable);
                            session.loadWatchdogRunnable = null;
                        }
                        saveLastPath(session, url);
                    }

                    @Override
                    public void onPageError(String url, String message,
                                            int errorCode) {
                        session.lastProgress = -1;
                        // Gangguan sesaat (DNS/putus/timeout/IO) dicoba
                        // ulang terbatas dengan jeda naik 2/5/10 detik
                        // sebelum layar error ditampilkan. Kesalahan
                        // TLS/Safe Browsing tidak pernah dicoba ulang.
                        boolean transientError = errorCode == -2
                                || errorCode == -6 || errorCode == -7
                                || errorCode == -8;
                        if (transientError && session.loadRetryCount < 3
                                && BrowserEngine.isOnline(MainActivity.this)) {
                            session.loadRetryCount++;
                            long delay = session.loadRetryCount == 1 ? 2000L
                                    : session.loadRetryCount == 2 ? 5000L
                                    : 10000L;
                            if (session == currentSession
                                    && session.loadRetryCount == 1) {
                                toast(Lang.t(MainActivity.this,
                                        "Koneksi tidak stabil, mencoba lagi…"));
                            }
                            if (session.loadRetryRunnable != null) {
                                root.removeCallbacks(
                                        session.loadRetryRunnable);
                            }
                            final String retryUrl = url;
                            session.retryUrl = url;
                            session.loadRetryRunnable = () -> {
                                session.loadRetryRunnable = null;
                                if (sessions.get(session.profile.id)
                                        == session) {
                                    if (retryUrl != null) {
                                        session.engine.loadUrlOrHome(
                                                retryUrl);
                                    } else {
                                        session.engine.reload();
                                    }
                                }
                            };
                            root.postDelayed(session.loadRetryRunnable, delay);
                            return;
                        }
                        if (session.progress != null) {
                            session.progress.setVisibility(View.GONE);
                        }
                        if (session == currentSession) {
                            showSessionError(session, url, message);
                        }
                    }

                    @Override
                    public void onFindResult(int activeMatch, int totalMatches) {
                        if (session.findCount != null) {
                            session.findCount.setText(totalMatches == 0
                                    ? Lang.t(MainActivity.this, "Tidak ditemukan")
                                    : activeMatch + "/" + totalMatches);
                        }
                    }

                    @Override
                    public void onShowFileChooser(ValueCallback<Uri[]> callback,
                                                  String[] acceptTypes,
                                                  boolean multiple) {
                        if (session == currentSession) {
                            launchFileChooser(callback, acceptTypes, multiple);
                        } else if (callback != null) {
                            try {
                                callback.onReceiveValue(null);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                });
        session.engine.setTextZoom(settings.profileTextZoom(p.id));
        FrameLayout browserFrame = new FrameLayout(this);
        browserFrame.addView(session.engine.view(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        session.errorOverlay = buildErrorOverlay(session);
        session.errorOverlay.setVisibility(View.GONE);
        browserFrame.addView(session.errorOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        screen.addView(browserFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        if (!session.engine.isIsolated()) {
            TextView warn = Theme.text(this,
                    Lang.t(this, "MODE SATU PROFIL") + " — "
                            + Lang.t(this, "WebView perangkat ini tidak mendukung profil terpisah. Perbarui Android System WebView / Chrome agar multi-akun terisolasi bisa dipakai."),
                    12, Theme.DANGER, false);
            warn.setPadding(Theme.dp(this, 12), Theme.dp(this, 6),
                    Theme.dp(this, 12), Theme.dp(this, 6));
            warn.setBackgroundColor(Theme.SURFACE);
            session.warn = warn;
            screen.addView(warn);
        }

        sessions.put(p.id, session);
        evictExcessSessions(session);
        return session;
    }

    /** Bilah cari di halaman: input, hitungan, sebelum/sesudah, tutup. */
    private View buildFindBar(Session session) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Theme.SURFACE);
        bar.setPadding(Theme.dp(this, 8), Theme.dp(this, 4),
                Theme.dp(this, 8), Theme.dp(this, 4));

        EditText input = Theme.input(this, Lang.t(this, "Cari di halaman"));
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        session.findInput = input;
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start,
                                          int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start,
                                      int before, int count) {
                // Debounce: cari sesudah ketikan berhenti sebentar,
                // bukan memindai halaman di tiap huruf.
                if (session.findRunnable != null) {
                    root.removeCallbacks(session.findRunnable);
                }
                String query = s == null ? "" : s.toString();
                session.findRunnable = () -> {
                    session.findRunnable = null;
                    if (session.engine != null) {
                        session.engine.findAll(query);
                    }
                };
                root.postDelayed(session.findRunnable, 180);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (session.engine != null) {
                session.engine.findNext(true);
            }
            return true;
        });
        bar.addView(input, new LinearLayout.LayoutParams(
                0, Theme.dp(this, 48), 1f));

        TextView count = Theme.text(this, "", 12, Theme.MUTED, false);
        count.setGravity(Gravity.CENTER);
        session.findCount = count;
        bar.addView(count, new LinearLayout.LayoutParams(
                Theme.dp(this, 72), Theme.dp(this, 48)));

        Button prev = Theme.button(this, "‹", false);
        prev.setContentDescription(Lang.t(this, "Kembali"));
        prev.setOnClickListener(v -> {
            if (session.engine != null) session.engine.findNext(false);
        });
        bar.addView(prev, new LinearLayout.LayoutParams(
                Theme.dp(this, 48), Theme.dp(this, 48)));
        Button next = Theme.button(this, "›", false);
        next.setOnClickListener(v -> {
            if (session.engine != null) session.engine.findNext(true);
        });
        bar.addView(next, new LinearLayout.LayoutParams(
                Theme.dp(this, 48), Theme.dp(this, 48)));
        Button close = Theme.button(this, "×", false);
        close.setContentDescription(Lang.t(this, "Tutup"));
        close.setOnClickListener(v -> toggleFindBar(session));
        bar.addView(close, new LinearLayout.LayoutParams(
                Theme.dp(this, 48), Theme.dp(this, 48)));
        return bar;
    }

    private void toggleFindBar(Session session) {
        if (session == null || session.findBar == null) {
            return;
        }
        boolean show = session.findBar.getVisibility() != View.VISIBLE;
        session.findBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show && session.findInput != null) {
            session.findInput.requestFocus();
            InputMethodManager imm = (InputMethodManager)
                    getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(session.findInput,
                        InputMethodManager.SHOW_IMPLICIT);
            }
        } else if (session.engine != null) {
            session.engine.clearFind();
            if (session.findCount != null) {
                session.findCount.setText("");
            }
        }
    }

    /** Layar gagal muat yang rapi di atas WebView, dengan tombol coba lagi. */
    private View buildErrorOverlay(Session session) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(Theme.BG);
        int pad = Theme.dp(this, 32);
        box.setPadding(pad, pad, pad, pad);
        box.addView(Theme.logo(this, 72));
        box.addView(Theme.spacer(this, 16));
        TextView title = Theme.text(this,
                Lang.t(this, "Halaman gagal dimuat"), 22, Theme.TEXT, true);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        box.addView(Theme.spacer(this, 8));
        TextView detail = Theme.text(this,
                Lang.t(this, "Periksa koneksi internet, lalu coba lagi. Halaman akan dimuat ulang otomatis saat koneksi kembali."),
                14, Theme.MUTED, false);
        detail.setGravity(Gravity.CENTER);
        session.errorText = detail;
        box.addView(detail);
        box.addView(Theme.spacer(this, 20));
        Button retry = Theme.button(this, Lang.t(this, "Coba lagi"), true);
        retry.setOnClickListener(v -> {
            hideSessionError(session);
            if (session.engine != null) {
                if (session.lastErrorUrl != null) {
                    session.engine.loadUrlOrHome(session.lastErrorUrl);
                } else {
                    session.engine.reload();
                }
            }
        });
        box.addView(retry, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 56)));
        return box;
    }

    private void showSessionError(Session session, String url, String message) {
        if (session == null || session.errorOverlay == null) {
            return;
        }
        session.lastErrorUrl = url;
        if (session.errorText != null && message != null
                && !message.trim().isEmpty()) {
            session.errorText.setText(message + "\n\n" + Lang.t(this,
                    "Periksa koneksi internet, lalu coba lagi. Halaman akan dimuat ulang otomatis saat koneksi kembali."));
        }
        session.errorOverlay.setVisibility(View.VISIBLE);
        session.errorOverlay.bringToFront();
    }

    private void hideSessionError(Session session) {
        if (session != null && session.errorOverlay != null) {
            session.errorOverlay.setVisibility(View.GONE);
        }
    }

    /** Simpan hanya path muse.ai (tanpa query/fragment) untuk pemulihan. */
    private void saveLastPath(Session session, String url) {
        if (session == null || session.profile == null || url == null) {
            return;
        }
        try {
            Uri uri = Uri.parse(url);
            if ("https".equalsIgnoreCase(uri.getScheme())
                    && "muse.ai".equalsIgnoreCase(uri.getHost())) {
                String path = uri.getPath();
                settings.setProfileLastPath(session.profile.id,
                        path == null || path.isEmpty() ? "/" : path);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Mulai sesi sekali: pulihkan state dingin bila ada, selain itu home. */
    private void startSession(Session session) {
        if (session == null || session.started || session.profile == null) {
            return;
        }
        session.started = true;
        Bundle cold = coldStates.remove(session.profile.id);
        String url = coldUrls.remove(session.profile.id);
        if (cold != null && session.engine.restoreState(cold)) {
            return;
        }
        if (url != null) {
            session.engine.loadUrlOrHome(url);
            return;
        }
        String lastPath = settings.profileLastPath(session.profile.id);
        if (lastPath != null && !"/".equals(lastPath)) {
            session.engine.loadUrlOrHome("https://muse.ai" + lastPath);
        } else {
            session.engine.loadHome();
        }
    }

    /**
     * Tampilkan sesi: sesi lama dijeda (bukan dihancurkan), sesi tujuan
     * dilanjutkan apa adanya. Halaman hanya dimuat pada pembukaan pertama.
     */
    private void activateSession(Session session, Profile p) {
        if (session == null || p == null) {
            return;
        }
        switchingProfile = true;
        try {
            closeDrawer();
            if (currentSession != null && currentSession != session) {
                currentSession.engine.pause();
            }
            if (currentProfile != null && !currentProfile.id.equals(p.id)) {
                previousProfileId = currentProfile.id;
            }
            session.profile = p;
            if (session.title != null) {
                session.title.setText(p.label + "  ·  " + p.code());
            }
            currentSession = session;
            currentProfile = p;
            settings.setActiveProfileId(p.id);
            settings.setProfileLastOpenedAt(p.id, System.currentTimeMillis());
            onProfileList = false;
            browserVisible = true;
            if (content == null || content.getChildCount() == 0
                    || content.getChildAt(0) != session.screen) {
                setContent(session.screen);
            }
            session.engine.resume();
            startSession(session);
            // Gambar ulang sesudah layar benar-benar terpasang dan
            // ter-layout, bukan sebelumnya (penyebab hitam saat
            // membuka tautan/profil dari sesi hangat).
            final Session shown = session;
            session.screen.post(() -> {
                if (shown == currentSession) {
                    shown.engine.resume();
                }
            });
        } finally {
            switchingProfile = false;
        }
        schedulePrewarm(2000);
    }

    /**
     * Jumlah sesi hangat: mode baterai pilihan user di atas adaptasi RAM.
     * Irit 2, Seimbang adaptif RAM (2-5), Performa adaptif+1 maks 6.
     */
    private int warmLimit() {
        // Dipanggil berulang dalam satu penjadwalan prewarm; hasil
        // (RAM + jumlah profil + mode) di-cache 5 detik.
        long now = System.currentTimeMillis();
        if (cachedWarmLimit > 0 && now - cachedWarmLimitAt < 5000) {
            return cachedWarmLimit;
        }
        int limit = computeWarmLimit();
        cachedWarmLimit = limit;
        cachedWarmLimitAt = now;
        return limit;
    }

    private int computeWarmLimit() {
        int adaptive = 3;
        try {
            ActivityManager am = (ActivityManager)
                    getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                if (am.isLowRamDevice()) {
                    adaptive = 2;
                } else {
                    ActivityManager.MemoryInfo info =
                            new ActivityManager.MemoryInfo();
                    am.getMemoryInfo(info);
                    long gb = info.totalMem / (1024L * 1024L * 1024L);
                    adaptive = gb >= 8 ? 5 : gb >= 6 ? 4 : 3;
                }
            }
        } catch (Throwable ignored) {
        }
        String mode = settings == null ? "seimbang" : settings.batteryMode();
        int limit;
        if ("irit".equals(mode)) {
            limit = 2;
        } else if ("performa".equals(mode)) {
            limit = Math.min(6, adaptive + 1);
        } else {
            limit = adaptive;
        }
        // Stabil ±10 profil: makin banyak profil, makin ketat batas
        // hangatnya. Profil selebihnya tetap dingin (state tersimpan),
        // bukan dipaksa hidup semua.
        try {
            int profileCount = safeCount();
            if (profileCount >= 8) {
                limit = Math.min(limit, "performa".equals(mode) ? 5 : 4);
                ActivityManager amRam = (ActivityManager)
                        getSystemService(Context.ACTIVITY_SERVICE);
                if (amRam != null) {
                    ActivityManager.MemoryInfo ramInfo =
                            new ActivityManager.MemoryInfo();
                    amRam.getMemoryInfo(ramInfo);
                    long totalGb = ramInfo.totalMem
                            / (1024L * 1024L * 1024L);
                    if (totalGb >= 5 && totalGb < 8) {
                        // Tuning RAM 6 GB: 10 profil tetap ringan.
                        limit = Math.min(limit,
                                "performa".equals(mode) ? 4 : 3);
                    }
                }
            }
            ActivityManager am = (ActivityManager)
                    getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo info =
                        new ActivityManager.MemoryInfo();
                am.getMemoryInfo(info);
                long availMb = info.availMem / (1024L * 1024L);
                if (info.lowMemory || availMb < 700) {
                    limit = Math.min(limit, 2);
                } else if (availMb < 1100) {
                    limit = Math.min(limit, 3);
                }
            }
        } catch (Throwable ignored) {
        }
        return Math.max(1, limit);
    }

    /**
     * Batas prewarm sadar baterai + mode pilihan user: hemat daya sistem
     * atau baterai <25% tanpa cas menurunkannya, Performa lebih longgar.
     */
    private int prewarmLimit() {
        int limit = warmLimit();
        String mode = settings == null ? "seimbang" : settings.batteryMode();
        try {
            PowerManager pm = (PowerManager)
                    getSystemService(Context.POWER_SERVICE);
            boolean powerSave = pm != null && pm.isPowerSaveMode();
            Intent battery = registerReceiver(null,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            boolean lowBattery = false;
            if (battery != null) {
                int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                int status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL;
                lowBattery = !charging && level >= 0 && scale > 0
                        && level * 100 / scale < 25;
            }
            if (powerSave || lowBattery) {
                if ("irit".equals(mode)) {
                    return 1;
                }
                if ("performa".equals(mode)) {
                    return Math.min(3, limit);
                }
                return Math.min(2, limit);
            }
        } catch (Throwable ignored) {
        }
        return limit;
    }

    private long prewarmIntervalMs() {
        String mode = settings == null ? "seimbang" : settings.batteryMode();
        boolean manyProfiles = false;
        try {
            manyProfiles = safeCount() >= 8;
        } catch (Throwable ignored) {
        }
        if ("irit".equals(mode)) {
            return manyProfiles ? 12000 : 8000;
        }
        if ("performa".equals(mode)) {
            return manyProfiles ? 4000 : 2000;
        }
        return manyProfiles ? 7000 : 4000;
    }

    /** Batasi cache hangat; yang dikeluarkan disimpan sebagai state dingin. */
    private void evictExcessSessions(Session keep) {
        evictDownTo(keep, warmLimit());
    }

    private void evictDownTo(Session keep, int limit) {
        while (sessions.size() > limit) {
            boolean evicted = false;
            Iterator<Map.Entry<String, Session>> it =
                    sessions.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, Session> entry = it.next();
                Session candidate = entry.getValue();
                if (candidate != currentSession && candidate != keep) {
                    String id = entry.getKey();
                    it.remove();
                    saveColdState(id, candidate);
                    // Hancurkan sinkron: kandidat bukan sesi aktif dan
                    // layarnya tidak tampil. Tertunda membuka celah dua
                    // WebView profil sama hidup bersamaan bila profil
                    // dibuka lagi pada frame yang sama.
                    try {
                        candidate.engine.destroy();
                    } catch (Throwable ignored) {
                    }
                    evicted = true;
                    break;
                }
            }
            if (!evicted) {
                return;
            }
        }
    }

    /** Simpan state + URL terakhir sesi dingin (maks 10 profil). */
    private void saveColdState(String profileId, Session session) {
        if (profileId == null || session == null) {
            return;
        }
        try {
            Bundle state = new Bundle();
            if (session.engine.saveState(state)) {
                coldStates.put(profileId, state);
            }
            String url = session.engine.currentUrl();
            if (url != null) {
                coldUrls.put(profileId, url);
            }
            while (coldStates.size() > MAX_COLD_STATES) {
                Iterator<String> it = coldStates.keySet().iterator();
                if (!it.hasNext()) {
                    break;
                }
                String eldest = it.next();
                it.remove();
                coldUrls.remove(eldest);
            }
            while (coldUrls.size() > MAX_COLD_STATES) {
                Iterator<String> it = coldUrls.keySet().iterator();
                if (!it.hasNext()) {
                    break;
                }
                it.next();
                it.remove();
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Panaskan sesi profil lain satu per satu di latar (maksimum cache),
     * diprioritaskan profil aktif terakhir, agar ganti profil berikutnya
     * instan. Tidak berjalan saat terkunci / aplikasi di latar.
     */
    private void schedulePrewarm(long delayMs) {
        cancelPrewarm();
        if (sessions.size() > warmLimit()) {
            evictDownTo(currentSession, warmLimit());
        }
        if (sessions.size() >= prewarmLimit()) {
            return;
        }
        // Stabil ±10 profil: jangan memanaskan sesi latar selagi user
        // aktif ganti-ganti profil; beri jeda tenang 15 detik dari
        // pergantian manual terakhir agar CPU/RAM fokus ke sesi aktif.
        long quietRemaining = PREWARM_QUIET_AFTER_MANUAL_MS
                - (System.currentTimeMillis() - lastManualSwitchAt);
        long effectiveDelay = Math.max(delayMs,
                quietRemaining > 0 ? quietRemaining + 1000 : 0);
        prewarmRunnable = () -> {
            prewarmRunnable = null;
            if (!unlocked || lockOverlay != null || isFinishing()
                    || sessions.size() >= prewarmLimit()) {
                return;
            }
            if (System.currentTimeMillis() - lastManualSwitchAt
                    < PREWARM_QUIET_AFTER_MANUAL_MS) {
                schedulePrewarm(2000);
                return;
            }
            List<Profile> profiles = sortedProfiles(safeProfiles());
            // Kandidat prewarm dibatasi: profil aktif terakhir, profil
            // sebelumnya, yang disematkan, dan 3 yang paling baru
            // dipakai. Profil lain yang jarang disentuh tetap dingin
            // sampai dibuka manual, tidak dipanaskan bergiliran.
            java.util.Set<String> recentIds = new java.util.HashSet<>();
            List<Profile> byRecent = new ArrayList<>(profiles);
            Collections.sort(byRecent, Comparator.comparingLong(
                    (Profile profile) -> settings.profileLastOpenedAt(profile.id))
                    .reversed());
            for (Profile candidate : byRecent) {
                if (recentIds.size() >= 3) {
                    break;
                }
                if (candidate != null && candidate.id != null
                        && settings.profileLastOpenedAt(candidate.id) > 0) {
                    recentIds.add(candidate.id);
                }
            }
            String activeId = settings.activeProfileId();
            Profile next = null;
            for (int pass = 0; pass < 3 && next == null; pass++) {
                for (Profile candidate : profiles) {
                    if (candidate == null || candidate.id == null
                            || sessions.containsKey(candidate.id)) {
                        continue;
                    }
                    boolean eligible = candidate.id.equals(activeId)
                            || candidate.id.equals(previousProfileId)
                            || settings.profilePinned(candidate.id)
                            || recentIds.contains(candidate.id);
                    if (!eligible) {
                        continue;
                    }
                    if (pass == 0 && !candidate.id.equals(activeId)) {
                        continue;
                    }
                    if (pass == 1 && !candidate.id.equals(previousProfileId)
                            && !settings.profilePinned(candidate.id)) {
                        continue;
                    }
                    next = candidate;
                    break;
                }
            }
            if (next == null) {
                return;
            }
            try {
                Session warmed = createSession(next);
                startSession(warmed);
                if (warmed != currentSession) {
                    // Renderer di-waive dari awal, tetapi halaman
                    // dibiarkan selesai dimuat; jeda penuh sesudah
                    // progres 100% (onProgress) atau batas 30 detik
                    // agar sesi macet tidak bekerja di latar selamanya.
                    warmed.engine.prepareBackgroundWarm();
                    final String warmedId = next.id;
                    root.postDelayed(() -> {
                        if (warmed != currentSession
                                && sessions.get(warmedId) == warmed) {
                            warmed.engine.pause();
                        }
                    }, 30000);
                }
            } catch (Throwable ignored) {
                // Pemanasan latar gagal tidak boleh mengganggu sesi aktif;
                // profil itu tetap bisa dibuka manual seperti biasa.
                // Sesi yang sempat dibuat wajib dihancurkan, bukan
                // hanya dikeluarkan dari map (WebView bocor).
                Session failed = sessions.remove(next.id);
                if (failed != null) {
                    try {
                        failed.engine.destroy();
                    } catch (Throwable ignored2) {
                    }
                }
                return;
            }
            schedulePrewarm(prewarmIntervalMs());
        };
        prewarmHandler.postDelayed(prewarmRunnable, effectiveDelay);
    }

    private void cancelPrewarm() {
        if (prewarmRunnable != null) {
            prewarmHandler.removeCallbacks(prewarmRunnable);
            prewarmRunnable = null;
        }
    }

    private android.widget.ImageButton toolbarButton(
            int kind, View.OnClickListener listener) {
        // Ikon modern simpel: visual lingkaran 40dp, target sentuh 48dp,
        // garis tepi beraksen saat disentuh.
        android.widget.ImageButton b = Theme.iconButton(this, kind);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Theme.dp(this, 48), Theme.dp(this, 48));
        lp.leftMargin = 0;
        lp.rightMargin = 0;
        b.setLayoutParams(lp);
        b.setOnClickListener(listener);
        return b;
    }

    // ---------- drawer sesi ----------

    private void openDrawer() {
        drawer.setBackgroundColor(Theme.DRAWER);
        rebuildDrawer();
        drawer.setVisibility(View.VISIBLE);
        scrim.setVisibility(View.VISIBLE);
        drawer.animate().translationX(0).setDuration(220).start();
        drawerOpen = true;
    }

    private void closeDrawer() {
        if (!drawerOpen) {
            return;
        }
        drawerOpen = false;
        scrim.setVisibility(View.GONE);
        drawer.animate().translationX(-drawerWidth).setDuration(200)
                .withEndAction(() -> drawer.setVisibility(View.INVISIBLE)).start();
    }

    private void rebuildDrawer() {
        drawer.removeAllViews();
        int pad = Theme.dp(this, 18);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(pad, Theme.dp(this, 22), pad, Theme.dp(this, 10));
        head.addView(Theme.logo(this, 48));
        LinearLayout headTitles = new LinearLayout(this);
        headTitles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams headTitlesLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        headTitlesLp.leftMargin = Theme.dp(this, 12);
        headTitles.addView(Theme.text(this, "Privat Muse", 22, Theme.TEXT, true));
        TextView headSub = Theme.text(this,
                Lang.t(this, "Browser Privat Muse"),
                11, Theme.MUTED, false);
        headSub.setSingleLine(true);
        headTitles.addView(headSub);
        head.addView(headTitles, headTitlesLp);
        drawer.addView(head);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, Theme.dp(this, 6), pad, Theme.dp(this, 12));
        scroll.addView(body);
        drawer.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        body.addView(sectionLabel(Lang.t(this, "SESI PROFIL")));
        List<Profile> profiles = safeProfiles();
        if (profiles.isEmpty()) {
            body.addView(Theme.text(this, Lang.t(this, "Belum ada profil"),
                    14, Theme.MUTED, false));
        }
        final List<View> profileRows = new ArrayList<>();
        if (profiles.size() > 5) {
            EditText search = Theme.input(this, Lang.t(this, "Cari profil"));
            search.setSingleLine(true);
            search.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start,
                                              int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start,
                                          int before, int count) {
                    String query = s == null ? ""
                            : s.toString().trim().toLowerCase(java.util.Locale.ROOT);
                    for (View row : profileRows) {
                        Object tag = row.getTag();
                        row.setVisibility(query.isEmpty()
                                || (tag != null && tag.toString().contains(query))
                                ? View.VISIBLE : View.GONE);
                    }
                }

                @Override
                public void afterTextChanged(Editable s) {
                }
            });
            LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 52));
            searchLp.bottomMargin = Theme.dp(this, 10);
            body.addView(search, searchLp);
        }
        java.util.Map<String, String> drawerInitials =
                avatarInitialsByProfile(profiles);
        for (Profile p : sortedProfiles(profiles)) {
            boolean active = currentProfile != null && p.id.equals(currentProfile.id);
            String initials = drawerInitials.get(p.id);
            View row = profileDrawerRow(p, active,
                    profileAvatarColor(p, profiles),
                    initials == null ? Theme.initialsFor(p.label) : initials,
                    Theme.avatarPatternForIndex(profileRank(p, profiles)),
                    v -> openProfile(p));
            row.setTag((p.label + " " + p.code())
                    .toLowerCase(java.util.Locale.ROOT));
            profileRows.add(row);
            body.addView(row);
        }

        body.addView(Theme.spacer(this, 14));
        body.addView(sectionLabel(Lang.t(this, "LAINNYA")));
        body.addView(drawerRow(Lang.t(this, "Semua profil"), null, false,
                Theme.ICON_PROFILES,
                v -> { closeDrawer(); showProfiles(); }));
        body.addView(drawerRow(Lang.t(this, "Settings"), null, false,
                Theme.ICON_SHIELD,
                v -> { closeDrawer(); showSecurity(); }));
        body.addView(drawerRow(Lang.t(this, "Unduhan"), null, false,
                Theme.ICON_DOWNLOAD,
                v -> { closeDrawer(); showDownloads(); }));

        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setPadding(pad, Theme.dp(this, 10), pad, Theme.dp(this, 18));
        Button add = Theme.button(this, Lang.t(this, "+ Profil baru"), true);
        add.setOnClickListener(v -> { closeDrawer(); promptCreateProfile(); });
        foot.addView(add, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 56)));
        drawer.addView(foot);
    }

    private TextView sectionLabel(String s) {
        TextView t = Theme.text(this, s, 12, Theme.MUTED, true);
        t.setPadding(0, Theme.dp(this, 8), 0, Theme.dp(this, 8));
        return t;
    }

    /** Baris drawer profil: avatar inisial + nama + status sesi. */
    private View profileDrawerRow(Profile profile, boolean active,
                                  int avatarColor, String avatarInitials,
                                  int avatarPattern,
                                  View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Theme.dp(this, 12), Theme.dp(this, 10),
                Theme.dp(this, 12), Theme.dp(this, 10));
        int statusKind = sessionStatusKind(profile);
        row.setBackground(Theme.clickableEdge(this,
                active ? Theme.SURFACE_UP : Theme.SURFACE, 16,
                active ? Theme.statusColor(Theme.STATUS_ACTIVE)
                        : Theme.LINE));
        Theme.applyTouchPress(row);
        row.setMinimumHeight(Theme.dp(this, 60));
        row.addView(Theme.avatar(this, profile.label, avatarInitials,
                avatarPattern, 40, avatarColor, loadAvatarBitmap(profile),
                statusKind));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = Theme.dp(this, 12);
        texts.addView(Theme.text(this, profile.label, 16,
                active ? Theme.statusColor(Theme.STATUS_ACTIVE)
                        : Theme.TEXT, active));
        int statusColor = Theme.statusColor(statusKind);
        texts.addView(Theme.text(this,
                sessionStatusLabel(profile) + "  ·  " + profile.code()
                        + (settings.profilePinned(profile.id)
                                ? "  ·  " + Lang.t(this, "Disematkan") : ""),
                12, statusColor, statusKind != Theme.STATUS_COLD));
        row.addView(texts, textsLp);
        row.setContentDescription(profile.label + ", "
                + sessionStatusLabel(profile));
        row.setSelected(active);
        row.setOnClickListener(listener);
        row.setOnLongClickListener(v -> {
            showProfileMenu(profile);
            return true;
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Theme.dp(this, 4);
        row.setLayoutParams(lp);
        return row;
    }

    private View drawerRow(String title, String subtitle, boolean active,
                           int iconKind, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Theme.dp(this, 12), Theme.dp(this, 10),
                Theme.dp(this, 14), Theme.dp(this, 10));
        row.setBackground(Theme.clickableEdge(this,
                active ? Theme.SURFACE_UP : Theme.SURFACE, 16,
                active ? Theme.ACCENT : Theme.LINE));
        Theme.applyTouchPress(row);
        row.setMinimumHeight(Theme.dp(this, 60));
        row.addView(Theme.smallIcon(this, iconKind));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = Theme.dp(this, 12);
        texts.addView(Theme.text(this, title, 16,
                active ? Theme.ACCENT : Theme.TEXT, active));
        if (subtitle != null) {
            texts.addView(Theme.text(this, subtitle, 12, Theme.MUTED, false));
        }
        row.addView(texts, textsLp);
        row.setContentDescription(subtitle == null ? title
                : title + ", " + subtitle);
        row.setSelected(active);
        row.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Theme.dp(this, 4);
        row.setLayoutParams(lp);
        return row;
    }

    // ---------- layar lain ----------

    private void showSecurity() {
        onProfileList = false;
        browserVisible = false;
        if (currentSession != null) {
            currentSession.engine.pause();
        }
        downloadsVisibleProfileId = null;
        Profile active = currentProfile != null
                ? currentProfile : lastActiveProfile();
        View view;
        try {
            view = SecurityView.build(this, DeviceInfo.collect(this), settings,
                buildDiagnostics(),
                active == null ? null : active.label + " · " + active.code(),
                active == null ? 100 : settings.profileTextZoom(active.id),
                new SecurityView.Callback() {
                    @Override
                    public void onToggleAppLock(boolean v) {
                        settings.setAppLockEnabled(v);
                    }

                    @Override
                    public void onToggleMeta(boolean v) {
                        settings.setMetaLoginAllowed(v);
                    }

                    @Override
                    public void onToggleMicCamera(boolean v) {
                        if (v) {
                            requestMicCameraPermissions();
                        } else {
                            toast("Matikan izin di Pengaturan HP > Aplikasi "
                                    + "> Privat Muse > Izin.");
                            try {
                                Intent i = new Intent(
                                        android.provider.Settings
                                                .ACTION_APPLICATION_DETAILS_SETTINGS,
                                        android.net.Uri.parse("package:"
                                                + getPackageName()));
                                suppressNextLock = true;
                                suppressLockSince = System.currentTimeMillis();
                                startActivity(i);
                            } catch (Throwable ignored) {
                            }
                        }
                    }

                    @Override
                    public void onToggleWebTool(String tool, boolean v) {
                        settings.setWebTool(tool, v);
                        for (Session session : sessions.values()) {
                            if (session != null && session.engine != null) {
                                session.engine.applyWebTools(
                                        session == currentSession);
                            }
                        }
                    }

                    @Override
                    public void onToggleBlockWebRtc(boolean v) {
                        settings.setBlockWebRtc(v);
                        for (Session session : sessions.values()) {
                            if (session != null && session.engine != null) {
                                session.engine.applyWebRtcSetting(
                                        session == currentSession);
                            }
                        }
                        toast(Lang.t(MainActivity.this, v
                                ? "WebRTC diblokir. IP lokal tidak bocor ke halaman."
                                : "WebRTC diizinkan untuk panggilan di halaman web."));
                    }

                    @Override
                    public void onToggleDomainLog(boolean v) {
                        settings.setDomainLogEnabled(v);
                    }

                    @Override
                    public void onClearDomainLog() {
                        settings.clearDomainLog();
                        showSecurity();
                    }

                    @Override
                    public void onBack() {
                        backToProfilesOrBrowser();
                    }

                    @Override
                    public void onLanguageChanged() {
                        showSecurity();
                    }

                    @Override
                    public void onThemeChanged(String themeId) {
                        settings.setThemeId(themeId);
                        Theme.applyPalette(themeId);
                        applySystemBars();
                        refreshChromeColors();
                        showSecurity();
                    }

                    @Override
                    public void onBatteryModeChanged(String mode) {
                        settings.setBatteryMode(mode);
                        cachedWarmLimitAt = 0;
                        evictDownTo(currentSession, warmLimit());
                        schedulePrewarm(800);
                        showSecurity();
                    }

                    @Override
                    public void onToggleAutoOpenLast(boolean v) {
                        settings.setAutoOpenLast(v);
                    }

                    @Override
                    public void onToggleRestoreLastPage(boolean v) {
                        settings.setRestoreLastPage(v);
                    }

                    @Override
                    public void onTextZoomChanged(int percent) {
                        Profile target = currentProfile != null
                                ? currentProfile : lastActiveProfile();
                        if (target == null) {
                            toast(Lang.t(MainActivity.this, "Pilih profil dulu."));
                            return;
                        }
                        settings.setProfileTextZoom(target.id, percent);
                        Session session = sessions.get(target.id);
                        if (session != null) {
                            session.engine.setTextZoom(percent);
                        }
                        showSecurity();
                    }

                    @Override
                    public void onCopyDiagnostics() {
                        copyDiagnostics();
                    }

                    @Override
                    public void onShowChangelog() {
                        showChangelog();
                    }

                    @Override
                    public void onCopyCrashReport() {
                        copyCrashReport();
                    }

                    @Override
                    public void onOpenHistory() {
                        showHistory();
                    }
                });
        } catch (Throwable t) {
            showFallbackError(t);
            return;
        }
        setContent(view);
    }

    private void showDownloads() {
        showDownloadsFor(currentProfile != null
                ? currentProfile : lastActiveProfile());
    }

    private void showDownloadsFor(Profile p) {
        showDownloadsFor(p, true);
    }

    private void showDownloadsFor(Profile p, boolean runRepair) {
        if (p == null) {
            toast(Lang.t(this, "Pilih profil dulu."));
            return;
        }
        final Profile profile = p;
        final int keepScrollY = profile.id != null
                && profile.id.equals(downloadsVisibleProfileId)
                && content != null && content.getChildCount() > 0
                && content.getChildAt(0) instanceof ScrollView
                ? ((ScrollView) content.getChildAt(0)).getScrollY() : 0;
        onProfileList = false;
        browserVisible = false;
        downloadsVisibleProfileId = profile.id;
        downloadsVisibleProfile = profile;
        if (currentSession != null) {
            currentSession.engine.pause();
        }
        // Berkas lama yang tersimpan generik "unduhan" tanpa ekstensi
        // diperbaiki namanya dari isi berkasnya sebelum daftar tampil.
        // Tidak disalin ke HP otomatis: penyalinan ke Download/Multi
        // Muse hanya terjadi saat user menekan Simpan ke HP.
        // Repair nama lama + bersih .part yatim di thread latar agar
        // membuka daftar tidak tersendat pemindaian ZIP/APK.
        Thread repairThread = !runRepair ? null : new Thread(() -> {
            List<File> repaired = repairDownloadFileNames(profile);
            if (!repaired.isEmpty()) {
                runOnUiThread(() ->
                        refreshDownloadsIfVisible(profile.id, true));
            }
        }, "pralume-repair-downloads");
        if (repairThread != null) {
            repairThread.setDaemon(true);
            repairThread.start();
        }
        List<DownloadsView.ActiveDownload> active = new ArrayList<>();
        for (ActiveDownload item : activeDownloads.values()) {
            if (profile.id.equals(item.profileId)) {
                active.add(new DownloadsView.ActiveDownload(
                        item.key, item.fileName, item.downloaded,
                        item.total, item.speedBps));
            }
        }
        View view;
        try {
            view = DownloadsView.build(this, profile, active,
                    new DownloadsView.Callback() {
            @Override
            public void onBack() {
                backToProfilesOrBrowser();
            }

            @Override
            public void onOpenFile(File f) {
                openDownloadedFile(profile, f);
            }

            @Override
            public void onShareFile(File f) {
                shareDownloadedFile(profile, f);
            }

            @Override
            public void onSaveToPhone(File f) {
                saveDownloadToPhone(profile, f);
            }

            @Override
            public void onCancelDownload(String key) {
                cancelDownload(key);
            }

            @Override
            public void onDeleteFile(File f) {
                showDialog(new AlertDialog.Builder(MainActivity.this)
                        .setTitle(Lang.t(MainActivity.this, "Hapus") + " " + f.getName() + "?")
                        .setPositiveButton(Lang.t(MainActivity.this, "Hapus"), (d, w) -> {
                            if (f.delete()) {
                                toast(f.getName() + " — "
                                        + Lang.t(MainActivity.this, "Hapus"));
                                showDownloadsFor(profile);
                            } else {
                                toast("Berkas gagal dihapus: " + f.getName());
                            }
                        })
                        .setNegativeButton(Lang.t(MainActivity.this, "Batal"), null));
            }
            });
        } catch (Throwable t) {
            showFallbackError(t);
            return;
        }
        setContent(view);
    }

    private void showHistory() {
        Profile profile = currentProfile != null
                ? currentProfile : lastActiveProfile();
        if (profile == null || currentSession == null
                || !profile.id.equals(currentSession.profile.id)) {
            toast(Lang.t(this, "Pilih profil dulu."));
            return;
        }
        onProfileList = false;
        browserVisible = false;
        downloadsVisibleProfileId = null;
        currentSession.engine.pause();
        final Session session = currentSession;
        View view;
        try {
            view = HistoryView.build(this,
                    profile.label + " · " + profile.code(),
                    session.engine.history(), new HistoryView.Callback() {
                        @Override
                        public void onBack() {
                            backToProfilesOrBrowser();
                        }

                        @Override
                        public void onOpenUrl(String url) {
                            activateSession(session, profile);
                            session.started = true;
                            session.engine.loadUrlOrHome(url);
                        }

                        @Override
                        public void onClear() {
                            session.engine.clearHistory();
                            showHistory();
                        }
                    });
        } catch (Throwable t) {
            showFallbackError(t);
            return;
        }
        setContent(view);
    }

    /** Laporan diagnostik tanpa label profil/URL/token/cookie. */
    private String buildDiagnostics() {
        StringBuilder sb = new StringBuilder();
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            sb.append("Privat Muse ").append(info.versionName)
                    .append(" (").append(info.versionCode).append(")\n");
        } catch (Throwable ignored) {
            sb.append("Privat Muse\n");
        }
        DeviceInfo.Info device = DeviceInfo.collect(this);
        sb.append("Android ").append(device.androidVersion)
                .append(" (API ").append(device.api).append(") tier ")
                .append(device.tier).append("\n");
        sb.append("WebView ").append(device.webViewPackage)
                .append(" ").append(device.webViewVersion).append("\n");
        sb.append("Multi-profile: ").append(device.multiProfile).append("\n");
        sb.append("Blokir WebRTC: ")
                .append(settings.blockWebRtc() ? "menyala" : "mati")
                .append(", perlindungan ")
                .append(BrowserEngine.documentStartSupported()
                        ? "penuh (sebelum skrip halaman)"
                        : "cadangan (WebView lama)")
                .append("\n");
        try {
            ActivityManager am = (ActivityManager)
                    getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo memory =
                        new ActivityManager.MemoryInfo();
                am.getMemoryInfo(memory);
                sb.append("RAM total ").append(DownloadsView.formatSize(memory.totalMem))
                        .append(", tersedia ")
                        .append(DownloadsView.formatSize(memory.availMem))
                        .append(", lowRam ").append(am.isLowRamDevice()).append("\n");
            }
        } catch (Throwable ignored) {
        }
        sb.append("Mode baterai: ").append(settings.batteryMode())
                .append(", sesi hangat ").append(sessions.size())
                .append("/").append(warmLimit())
                .append(", state dingin ").append(coldStates.size())
                .append(", unduhan berjalan ").append(activeDownloads.size())
                .append("\n");
        sb.append("Stabil 10 profil: prewarm hanya sematan/terbaru, ")
                .append("jeda 15 dtk sesudah ganti manual, state dingin maks ")
                .append(MAX_COLD_STATES).append("\n");
        sb.append("Bahasa ").append(Lang.code(this))
                .append(", tema ").append(settings.themeId()).append("\n");
        List<Profile> profiles = safeProfiles();
        sb.append("Profil: ").append(profiles.size()).append("\n");
        for (Profile profile : profiles) {
            long bytes = 0;
            try {
                bytes = dirSize(ProfileRepository.profileDir(this, profile.id));
            } catch (Throwable ignored) {
            }
            sb.append("- ").append(profile.code()).append(" ")
                    .append(sessionStatusLabel(profile)).append(", folder ")
                    .append(DownloadsView.formatSize(bytes)).append("\n");
        }
        sb.append("Bukan aplikasi resmi Meta dan tidak berafiliasi dengan Meta.");
        return sb.toString();
    }

    private long dirSize(File file) {
        if (file == null || !file.exists()) {
            return 0;
        }
        if (file.isFile()) {
            return Math.max(0, file.length());
        }
        long total = 0;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                total += dirSize(child);
            }
        }
        return total;
    }

    private void copyDiagnostics() {
        try {
            ClipboardManager clipboard = (ClipboardManager)
                    getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText(
                        "Privat Muse diagnostics", buildDiagnostics()));
                toast(Lang.t(this, "Laporan diagnostik disalin."));
            }
        } catch (Throwable t) {
            toast("Laporan gagal disalin: " + t.getClass().getSimpleName());
        }
    }

    private void showChangelog() {
        String text = "Privat Muse v3.2.9 — Update perbaikan bug";
        showDialog(new AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "Catatan rilis"))
                .setMessage(text)
                .setPositiveButton("OK", null));
    }

    private void copyCrashReport() {
        try {
            File crash = new File(getFilesDir(), "crash-last.txt");
            if (!crash.isFile()) {
                toast(Lang.t(this, "Tidak ada laporan crash tersimpan."));
                return;
            }
            StringBuilder sb = new StringBuilder();
            try (FileInputStream in = new FileInputStream(crash)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1
                        && sb.length() < 60000) {
                    sb.append(new String(buffer, 0, read,
                            StandardCharsets.UTF_8));
                }
            }
            ClipboardManager clipboard = (ClipboardManager)
                    getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText(
                        "Privat Muse crash report", sb.toString()));
                toast(Lang.t(this, "Laporan crash disalin."));
            }
        } catch (Throwable t) {
            toast("Laporan crash gagal disalin: "
                    + t.getClass().getSimpleName());
        }
    }

    private void backToProfilesOrBrowser() {
        downloadsVisibleProfileId = null;
        if (currentSession != null && currentProfile != null
                && !currentSession.engine.isDestroyed()) {
            // Sesi cache yang sama dipasang lagi: halaman tidak dimuat ulang.
            activateSession(currentSession, currentProfile);
        } else if (currentProfile != null) {
            openProfile(currentProfile);
        } else {
            showProfiles();
        }
    }

    private void openDownloadedFile(Profile profile, File f) {
        try {
            boolean apk = f.getName().toLowerCase(java.util.Locale.ROOT)
                    .endsWith(".apk");
            if (apk && Build.VERSION.SDK_INT >= 26
                    && !getPackageManager().canRequestPackageInstalls()) {
                // Android mewajibkan izin "instal aplikasi tak dikenal"
                // per aplikasi; arahkan user menyalakannya untuk Multi
                // Muse, sesudah itu ketuk Buka lagi -> installer sistem
                // tetap meminta konfirmasi instal seperti biasa.
                toast(Lang.t(this,
                        "Izinkan Privat Muse memasang aplikasi, lalu ketuk Buka lagi."));
                Intent settingsIntent = new Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName()));
                suppressNextLock = true;
            suppressLockSince = System.currentTimeMillis();
                startActivity(settingsIntent);
                return;
            }
            Uri uri = FileShareProvider.uriFor(profile.id, f);
            String mime = getContentResolver().getType(uri);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri,
                    mime != null ? mime : "application/octet-stream");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            suppressNextLock = true;
            suppressLockSince = System.currentTimeMillis();
            startActivity(intent);
        } catch (Throwable e) {
            suppressNextLock = false;
            toast("Tidak ada aplikasi untuk membuka berkas ini.");
        }
    }

    private void shareDownloadedFile(Profile profile, File f) {
        try {
            Uri uri = FileShareProvider.uriFor(profile.id, f);
            Intent intent = new Intent(Intent.ACTION_SEND);
            String mime = getContentResolver().getType(uri);
            intent.setType(mime != null ? mime : "application/octet-stream");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            suppressNextLock = true;
            suppressLockSince = System.currentTimeMillis();
            startActivity(Intent.createChooser(intent,
                    Lang.t(this, "Bagikan") + " " + f.getName()));
        } catch (Throwable e) {
            suppressNextLock = false;
            toast("Tidak ada aplikasi untuk membagikan berkas ini.");
        }
    }

    // ---------- unduhan, berkas, tautan eksternal ----------

    private void startDownload(Session session, String url,
                               String contentDisposition, String mimeType,
                               String userAgent, String suggestedName) {
        if (session == null || session.profile == null) {
            return;
        }
        final Profile profile = session.profile;
        final ActiveDownload item = new ActiveDownload();
        item.key = profile.id + ":" + System.nanoTime();
        item.profileId = profile.id;
        item.profileLabel = profile.label;
        item.suggestedName = suggestedName;
        item.startedAt = System.currentTimeMillis();
        item.lastAt = item.startedAt;
        item.fileName = DownloadHelper.sanitizeFileName(
                url, contentDisposition, mimeType, suggestedName);
        activeDownloads.put(item.key, item);
        requestNotificationPermissionIfNeeded();
        requestStoragePermissionIfNeeded();
        toast(Lang.t(this, "Mengunduh") + " " + item.fileName + "…");
        String lower = url == null ? "" : url.trim().toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("blob:")) {
            startBlobDownload(session, profile, item, url.trim(),
                    contentDisposition, mimeType);
            return;
        }
        try {
            DownloadHelper.CancellationToken token = DownloadHelper.download(
                this, profile, url, contentDisposition,
                mimeType, userAgent,
                downloadUrl -> session.engine.cookieForUrl(downloadUrl),
                suggestedName,
                new DownloadHelper.Callback() {
                    @Override
                    public void onProgress(String fileName, long downloaded,
                                           long total) {
                        item.fileName = fileName;
                        updateDownloadSpeed(item, downloaded, total);
                        refreshDownloadsIfVisible(profile.id);
                    }

                    @Override
                    public void onDone(File file) {
                        finishDownload(profile, item, file);
                    }

                    @Override
                    public void onError(String msg) {
                        failDownload(profile, item, msg);
                    }
                });
            item.cancelAction = token::cancel;
        } catch (Throwable t) {
            failDownload(profile, item,
                    "Unduhan gagal dimulai: " + t.getClass().getSimpleName());
        }
    }

    /** Kecepatan unduhan diratakan (EMA) untuk kartu progres + ETA. */
    private void updateDownloadSpeed(ActiveDownload item, long downloaded,
                                     long total) {
        long now = System.currentTimeMillis();
        long elapsed = now - item.lastAt;
        if (elapsed >= 250 && downloaded >= item.lastBytes) {
            long instant = (downloaded - item.lastBytes) * 1000L / elapsed;
            item.speedBps = item.speedBps <= 0 ? instant
                    : (item.speedBps * 2 + instant) / 3;
            item.lastBytes = downloaded;
            item.lastAt = now;
        }
        item.downloaded = downloaded;
        item.total = total;
    }

    /** Batalkan unduhan berjalan; berkas sebagian dibersihkan. */
    private void cancelDownload(String key) {
        ActiveDownload item = key == null ? null : activeDownloads.remove(key);
        if (item == null) {
            return;
        }
        item.cancelled = true;
        try {
            if (item.cancelAction != null) {
                item.cancelAction.run();
            }
        } catch (Throwable ignored) {
        }
        if (item.partialFile != null && item.partialFile.exists()) {
            item.partialFile.delete();
        }
        toast(Lang.t(this, "Unduhan dibatalkan") + ": " + item.fileName);
        refreshDownloadsIfVisible(item.profileId, true);
    }

    /** Unduhan blob: berkas hanya ada di memori halaman, dibaca per potongan. */
    private void startBlobDownload(Session session, Profile profile,
                                   ActiveDownload item, String blobUrl,
                                   String contentDisposition, String mimeType) {
        final File[] targetHolder = new File[1];
        final File[] reservedHolder = new File[1];
        final FileOutputStream[] outHolder = new FileOutputStream[1];
        // Potongan blob ditulis berurutan di thread penulis khusus agar
        // UI tidak tersendat penulisan berkas besar.
        final java.util.concurrent.ExecutorService blobWriter =
                java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                    Thread t = new Thread(r, "pralume-blob-writer");
                    t.setDaemon(true);
                    return t;
                });
        item.cancelAction = () -> {
            session.engine.cancelBlobRead();
            blobWriter.shutdownNow();
            closeQuietly(outHolder[0]);
            outHolder[0] = null;
            if (targetHolder[0] != null && targetHolder[0].exists()) {
                targetHolder[0].delete();
            }
            if (reservedHolder[0] != null && reservedHolder[0].exists()
                    && reservedHolder[0].length() == 0) {
                reservedHolder[0].delete();
            }
        };
        session.engine.readBlob(blobUrl, new BrowserEngine.BlobCallback() {
            @Override
            public void onMeta(String suggestedName, String blobMime,
                               long total) {
                if (suggestedName != null && !suggestedName.trim().isEmpty()
                        && (item.suggestedName == null
                        || item.suggestedName.trim().isEmpty())) {
                    item.suggestedName = suggestedName;
                    String mime = mimeType != null && !mimeType.trim().isEmpty()
                            ? mimeType : blobMime;
                    item.fileName = DownloadHelper.sanitizeFileName(
                            null, contentDisposition, mime, suggestedName);
                }
                item.total = total;
            }

            @Override
            public void onChunk(byte[] chunk, long done, long total,
                                String blobMime) {
                try {
                    blobWriter.execute(() -> writeBlobChunk(chunk, done,
                            total, blobMime));
                } catch (java.util.concurrent.RejectedExecutionException ignored) {
                    // sudah dibatalkan
                }
            }

            private void writeBlobChunk(byte[] chunk, long done, long total,
                                        String blobMime) {
                if (item.cancelled
                        || !activeDownloads.containsKey(item.key)) {
                    closeQuietly(outHolder[0]);
                    outHolder[0] = null;
                    if (targetHolder[0] != null
                            && targetHolder[0].exists()) {
                        targetHolder[0].delete();
                    }
                    return;
                }
                try {
                    if (outHolder[0] == null) {
                        File dir = ProfileRepository.downloadsDir(
                                MainActivity.this, profile.id);
                        if (!dir.exists() && !dir.mkdirs() && !dir.exists()) {
                            throw new IllegalStateException("folder");
                        }
                        String mime = mimeType != null && !mimeType.trim().isEmpty()
                                ? mimeType : blobMime;
                        // Nama asli dari halaman + ekstensi dibuktikan
                        // isi potongan pertama (APK/PDF/PNG/dll), bukan
                        // MIME generik octet-stream dari blob.
                        String name = DownloadHelper.ensureExtension(
                                DownloadHelper.sanitizeFileName(null,
                                        contentDisposition, mime,
                                        item.suggestedName),
                                mime, chunk, chunk.length);
                        item.fileName = name;
                        // Tulis ke .part: berkas parsial tidak boleh
                        // terlihat/di-rename repair seolah selesai.
                        File target = DownloadHelper.uniqueFile(dir, name);
                        File part = new File(dir, target.getName()
                                + ".part");
                        if (part.exists()) {
                            part = new File(dir, target.getName() + "."
                                    + System.nanoTime() + ".part");
                        }
                        targetHolder[0] = part;
                        reservedHolder[0] = target;
                        item.partialFile = part;
                        item.fileName = target.getName();
                        outHolder[0] = new FileOutputStream(part);
                    }
                    outHolder[0].write(chunk);
                    updateDownloadSpeed(item, done, total);
                    runOnUiThread(() ->
                            refreshDownloadsIfVisible(profile.id));
                } catch (Throwable t) {
                    closeQuietly(outHolder[0]);
                    outHolder[0] = null;
                    failDownload(profile, item,
                            "Berkas blob tidak bisa disimpan di HP.");
                }
            }

            @Override
            public void onDone(long total, String blobMime) {
                try {
                    blobWriter.execute(() -> finishBlob(total, blobMime));
                } catch (java.util.concurrent.RejectedExecutionException ignored) {
                }
                blobWriter.shutdown();
            }

            private void finishBlob(long total, String blobMime) {
                if (item.cancelled
                        || !activeDownloads.containsKey(item.key)) {
                    closeQuietly(outHolder[0]);
                    outHolder[0] = null;
                    if (targetHolder[0] != null
                            && targetHolder[0].exists()) {
                        targetHolder[0].delete();
                    }
                    return;
                }
                try {
                    if (outHolder[0] == null) {
                        // Blob kosong: tetap buat berkas kosong bernama benar.
                        File dir = ProfileRepository.downloadsDir(
                                MainActivity.this, profile.id);
                        if (!dir.exists()) {
                            dir.mkdirs();
                        }
                        String mime = mimeType != null && !mimeType.trim().isEmpty()
                                ? mimeType : blobMime;
                        String name = DownloadHelper.sanitizeFileName(
                                null, contentDisposition, mime,
                                item.suggestedName);
                        File target = DownloadHelper.uniqueFile(dir, name);
                        File part = new File(dir, target.getName()
                                + ".part");
                        targetHolder[0] = part;
                        reservedHolder[0] = target;
                        item.partialFile = part;
                        item.fileName = target.getName();
                        outHolder[0] = new FileOutputStream(part);
                    }
                    outHolder[0].flush();
                    outHolder[0].close();
                    outHolder[0] = null;
                    File part = targetHolder[0];
                    File finalFile = reservedHolder[0];
                    if (finalFile == null
                            || !DownloadHelper.renameOntoReserved(
                                    part, finalFile)) {
                        finalFile = part;
                    }
                    finishDownload(profile, item, finalFile);
                } catch (Throwable t) {
                    closeQuietly(outHolder[0]);
                    failDownload(profile, item,
                            "Berkas blob tidak bisa disimpan di HP.");
                }
            }

            @Override
            public void onError(String msg) {
                try {
                    blobWriter.execute(() -> failBlob(msg));
                } catch (java.util.concurrent.RejectedExecutionException ignored) {
                }
                blobWriter.shutdown();
            }

            private void failBlob(String msg) {
                if (item.cancelled
                        || !activeDownloads.containsKey(item.key)) {
                    closeQuietly(outHolder[0]);
                    outHolder[0] = null;
                    if (targetHolder[0] != null
                            && targetHolder[0].exists()) {
                        targetHolder[0].delete();
                    }
                    return;
                }
                closeQuietly(outHolder[0]);
                outHolder[0] = null;
                if (targetHolder[0] != null && targetHolder[0].exists()) {
                    targetHolder[0].delete();
                }
                failDownload(profile, item, msg);
            }
        });
    }

    private void closeQuietly(FileOutputStream out) {
        if (out != null) {
            try {
                out.close();
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Selesai: berkas tetap di folder unduhan profil aplikasi.
     * TIDAK disalin otomatis ke HP; user menekan Simpan ke HP di
     * daftar Unduhan bila ingin salinannya di Download/Privat Muse.
     */
    private void finishDownload(Profile profile, ActiveDownload item, File file) {
        if (android.os.Looper.myLooper()
                != android.os.Looper.getMainLooper()) {
            runOnUiThread(() -> finishDownload(profile, item, file));
            return;
        }
        activeDownloads.remove(item.key);
        if (isDestroyed()) {
            return;
        }
        item.partialFile = null;
        if (file != null) {
            item.fileName = file.getName();
        }
        refreshDownloadsIfVisible(profile.id, true);
        toast(Lang.t(this, "Unduhan selesai") + ": " + item.fileName
                + ". " + Lang.t(this,
                        "Ketuk Simpan ke HP untuk menyalinnya ke Download."));
        notifyDownload(profile, item.fileName, true);
    }

    private void failDownload(Profile profile, ActiveDownload item, String msg) {
        if (android.os.Looper.myLooper()
                != android.os.Looper.getMainLooper()) {
            runOnUiThread(() -> failDownload(profile, item, msg));
            return;
        }
        if (item.cancelled || !activeDownloads.containsKey(item.key)
                || isDestroyed()) {
            return;
        }
        activeDownloads.remove(item.key);
        toast(msg);
        notifyDownload(profile, item.fileName, false);
        refreshDownloadsIfVisible(profile.id, true);
    }


    /**
     * Perbaiki nama berkas lama yang tersimpan generik ("unduhan"
     * tanpa ekstensi, bug sebelum v2.8.3) dari isi berkasnya sendiri:
     * ekstensi dari magic bytes / direktori ZIP, dan untuk APK nama
     * diambil dari label + versi paket di dalam APK itu. Berkas yang
     * sudah bernama asli tidak pernah diubah. Mengembalikan berkas
     * yang berhasil diganti namanya.
     */
    /** True bila ada "nama (1).ext" berisi di folder yang sama. */
    private boolean hasNumberedSibling(File f) {
        try {
            String name = f.getName();
            int dot = name.lastIndexOf('.');
            String base = dot > 0 ? name.substring(0, dot) : name;
            String ext = dot > 0 ? name.substring(dot) : "";
            File sibling = new File(f.getParentFile(),
                    base + " (1)" + ext);
            return sibling.isFile() && sibling.length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    private List<File> repairDownloadFileNames(Profile profile) {
        List<File> repaired = new ArrayList<>();
        try {
            File dir = ProfileRepository.downloadsDir(this, profile.id);
            File[] entries = dir == null ? null : dir.listFiles();
            if (entries == null) {
                return repaired;
            }
            // Tanda tangan isi folder: bila sama dengan pemeriksaan
            // terakhir, tidak ada berkas baru yang perlu diperbaiki,
            // jadi lewati pemindaian isi/ZIP di utas utama.
            StringBuilder signature = new StringBuilder();
            for (File f : entries) {
                if (f != null && f.isFile()) {
                    signature.append(f.getName()).append('|')
                            .append(f.length()).append('|')
                            .append(f.lastModified()).append('\n');
                }
            }
            String signatureText = signature.toString();
            if (signatureText.equals(
                    repairedDownloadSignatures.get(profile.id))) {
                return repaired;
            }
            java.util.Set<String> activePaths = new java.util.HashSet<>();
            for (ActiveDownload item : activeDownloads.values()) {
                if (item.partialFile != null) {
                    activePaths.add(item.partialFile.getAbsolutePath());
                }
            }
            boolean allRenamed = true;
            for (File f : entries) {
                if (f == null || !f.isFile()) {
                    continue;
                }
                if (f.getName().endsWith(".part")) {
                    // .part yatim (aplikasi dibunuh saat unduh) dibersihkan;
                    // .part unduhan aktif tidak disentuh.
                    if (!activePaths.contains(f.getAbsolutePath())) {
                        f.delete();
                    }
                    continue;
                }
                if (activePaths.contains(f.getAbsolutePath())) {
                    continue;
                }
                if (f.length() == 0 && hasNumberedSibling(f)) {
                    // Sisa placeholder reservasi lama: berkas aslinya
                    // tersimpan sebagai "nama (1).ext".
                    if (f.delete()) {
                        repaired.add(f);
                    }
                    continue;
                }
                String desired = desiredRepairedName(f);
                if (desired == null || desired.equals(f.getName())) {
                    continue;
                }
                File target = DownloadHelper.uniqueFile(dir, desired);
                if (DownloadHelper.renameOntoReserved(f, target)) {
                    repaired.add(target);
                } else {
                    if (target.exists() && target.length() == 0) {
                        target.delete();
                    }
                    allRenamed = false;
                }
            }
            // Catat keadaan sesudah perbaikan agar pembukaan daftar
            // berikutnya tanpa perubahan langsung dilewati.
            File[] after = dir.listFiles();
            StringBuilder afterSignature = new StringBuilder();
            if (after != null) {
                for (File f : after) {
                    if (f != null && f.isFile()) {
                        afterSignature.append(f.getName()).append('|')
                                .append(f.length()).append('|')
                                .append(f.lastModified()).append('\n');
                    }
                }
            }
            // Signature hanya disimpan bila semua rename berhasil,
            // agar kegagalan dicoba lagi pada pembukaan berikutnya.
            if (allRenamed) {
                repairedDownloadSignatures.put(profile.id,
                        afterSignature.toString());
            }
        } catch (Throwable ignored) {
        }
        return repaired;
    }

    private String desiredRepairedName(File f) {
        String name = f.getName();
        boolean generic = DownloadHelper.isGenericDownloadName(name);
        boolean hasExt = DownloadHelper.hasPlausibleExtension(name);
        if (!generic && hasExt) {
            return null;
        }
        byte[] header = readFileHeader(f, 256 * 1024);
        if (header.length == 0) {
            return null;
        }
        String sniffed = DownloadHelper.extensionForBytes(
                header, header.length);
        if (".zip".equals(sniffed) || ".apk".equals(sniffed)) {
            String zipExt = zipContainerExtension(f);
            if (!zipExt.isEmpty()) {
                sniffed = zipExt;
            }
        }
        if (sniffed.isEmpty()) {
            return null;
        }
        if (generic && ".apk".equals(sniffed)) {
            String archiveName = apkArchiveName(f);
            if (archiveName != null) {
                return archiveName;
            }
        }
        String desired;
        if (hasExt) {
            if (!generic || name.toLowerCase(java.util.Locale.ROOT)
                    .endsWith(sniffed)) {
                return null;
            }
            desired = name.substring(0, name.lastIndexOf('.')) + sniffed;
        } else {
            desired = name + sniffed;
        }
        return DownloadHelper.sanitizeFileName(null, null, null, desired);
    }

    private byte[] readFileHeader(File f, int maxBytes) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] buffer = new byte[maxBytes];
            int total = 0;
            int read;
            while (total < maxBytes
                    && (read = in.read(buffer, total, maxBytes - total)) != -1) {
                total += read;
            }
            byte[] header = new byte[total];
            System.arraycopy(buffer, 0, header, 0, total);
            return header;
        } catch (Throwable t) {
            return new byte[0];
        }
    }

    /** Bedakan APK/DOCX/XLSX/PPTX/JAR dari ZIP biasa lewat entri ZIP. */
    private String zipContainerExtension(File f) {
        boolean manifest = false;
        boolean dex = false;
        boolean word = false;
        boolean excel = false;
        boolean powerpoint = false;
        boolean jarManifest = false;
        boolean classFile = false;
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(f)) {
            java.util.Enumeration<? extends java.util.zip.ZipEntry> entries =
                    zip.entries();
            int seen = 0;
            while (entries.hasMoreElements() && seen++ < 4096) {
                String entry = entries.nextElement().getName();
                if ("AndroidManifest.xml".equals(entry)) {
                    manifest = true;
                } else if (entry.matches("classes[0-9]*\\.dex")) {
                    dex = true;
                } else if ("word/document.xml".equals(entry)) {
                    word = true;
                } else if ("xl/workbook.xml".equals(entry)) {
                    excel = true;
                } else if ("ppt/presentation.xml".equals(entry)) {
                    powerpoint = true;
                } else if ("META-INF/MANIFEST.MF".equals(entry)) {
                    jarManifest = true;
                } else if (entry.endsWith(".class")) {
                    classFile = true;
                }
            }
        } catch (Throwable t) {
            return "";
        }
        if (manifest && dex) {
            return ".apk";
        }
        if (word) {
            return ".docx";
        }
        if (excel) {
            return ".xlsx";
        }
        if (powerpoint) {
            return ".pptx";
        }
        if (jarManifest && classFile) {
            return ".jar";
        }
        return ".zip";
    }

    /** Nama dari label + versi di dalam APK, mis. "Privat Muse 2.8.2.apk". */
    private String apkArchiveName(File f) {
        try {
            PackageInfo info = getPackageManager()
                    .getPackageArchiveInfo(f.getAbsolutePath(), 0);
            if (info == null || info.applicationInfo == null) {
                return null;
            }
            info.applicationInfo.sourceDir = f.getAbsolutePath();
            info.applicationInfo.publicSourceDir = f.getAbsolutePath();
            CharSequence label = getPackageManager()
                    .getApplicationLabel(info.applicationInfo);
            if (label == null || label.toString().trim().isEmpty()) {
                return null;
            }
            String desired = label.toString().trim()
                    + (info.versionName == null
                    || info.versionName.trim().isEmpty()
                    ? "" : " " + info.versionName.trim()) + ".apk";
            String clean = DownloadHelper.sanitizeFileName(
                    null, null, "application/vnd.android.package-archive",
                    desired);
            return DownloadHelper.isGenericDownloadName(clean) ? null : clean;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Salin ke HP HANYA atas klik Simpan ke HP oleh user di daftar
     * Unduhan. Tidak ada jalur otomatis yang memanggil ini.
     */
    private void saveDownloadToPhone(Profile profile, File file) {
        if (file == null || !exportsInFlight.add(file.getAbsolutePath())) {
            toast("Sedang menyalin ke Download: "
                    + (file == null ? "" : file.getName()));
            return;
        }
        requestStoragePermissionIfNeeded();
        Thread t = new Thread(() -> {
            try {
            boolean[] alreadySaved = new boolean[1];
            String savedName = exportToPublicDownloads(file, alreadySaved);
            runOnUiThread(() -> {
                exportsInFlight.remove(file.getAbsolutePath());
                if (savedName != null) {
                    toast(Lang.t(MainActivity.this, alreadySaved[0]
                            ? "Sudah ada di Download/Privat Muse"
                            : "Tersimpan di Download/Privat Muse")
                            + ": " + savedName);
                } else {
                    toast("Gagal menyalin ke Download: " + file.getName()
                            + ". Berkas tetap aman di daftar Unduhan.");
                }
            });
            } catch (Throwable t2) {
                exportsInFlight.remove(file.getAbsolutePath());
            }
        }, "pralume-export-download");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Salin berkas ke folder publik Download/Privat Muse.
     * Android 10+: MediaStore tanpa izin. Android 9 ke bawah: folder
     * publik langsung (butuh izin penyimpanan yang diminta terpisah).
     * Mengembalikan nama tampil hasil salinan, atau null bila gagal.
     */
    private String exportToPublicDownloads(File file,
                                           boolean[] alreadySaved) {
        if (file == null || !file.isFile()) {
            return null;
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                if (publicDownloadExists(file)) {
                    if (alreadySaved != null) {
                        alreadySaved[0] = true;
                    }
                    return file.getName();
                }
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, file.getName());
                String mime = mimeForFile(file.getName());
                if (mime != null) {
                    values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                }
                values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/Privat Muse");
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri uri = getContentResolver().insert(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) {
                    return null;
                }
                try (InputStream in = new FileInputStream(file);
                     OutputStream out = getContentResolver()
                             .openOutputStream(uri)) {
                    if (out == null) {
                        getContentResolver().delete(uri, null, null);
                        return null;
                    }
                    byte[] buffer = new byte[64 * 1024];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                    out.flush();
                } catch (Throwable e) {
                    try {
                        getContentResolver().delete(uri, null, null);
                    } catch (Throwable ignored) {
                    }
                    return null;
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                int updated = getContentResolver()
                        .update(uri, done, null, null);
                if (updated <= 0) {
                    try {
                        getContentResolver().delete(uri, null, null);
                    } catch (Throwable ignored) {
                    }
                    return null;
                }
                return file.getName();
            }
            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "Privat Muse");
            if (!dir.exists() && !dir.mkdirs() && !dir.exists()) {
                return null;
            }
            File existing = new File(dir, file.getName());
            if (existing.isFile() && existing.length() == file.length()) {
                if (alreadySaved != null) {
                    alreadySaved[0] = true;
                }
                return existing.getName();
            }
            File target = DownloadHelper.uniqueFile(dir, file.getName());
            try (InputStream in = new FileInputStream(file);
                 OutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                out.flush();
            } catch (Throwable e) {
                target.delete();
                return null;
            }
            return target.getName();
        } catch (Throwable t) {
            return null;
        }
    }

    /** True bila salinan nama+ukuran sama sudah ada di Download/Privat Muse. */
    private boolean publicDownloadExists(File file) {
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.MediaColumns.DISPLAY_NAME,
                            MediaStore.MediaColumns.SIZE,
                            MediaStore.MediaColumns.RELATIVE_PATH},
                    MediaStore.MediaColumns.DISPLAY_NAME + "=? AND "
                            + MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?",
                    new String[]{file.getName(),
                            Environment.DIRECTORY_DOWNLOADS + "/Privat Muse%"},
                    null);
            if (cursor == null) {
                return false;
            }
            int sizeIndex = cursor.getColumnIndex(
                    MediaStore.MediaColumns.SIZE);
            while (cursor.moveToNext()) {
                if (sizeIndex >= 0 && cursor.getLong(sizeIndex)
                        == file.length()) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return false;
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private String mimeForFile(String name) {
        if (name == null) {
            return null;
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return null;
        }
        String ext = name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
        switch (ext) {
            case "apk":
                return "application/vnd.android.package-archive";
            case "pdf":
                return "application/pdf";
            case "zip":
                return "application/zip";
            case "png":
                return "image/png";
            case "jpg":
            case "jpeg":
                return "image/jpeg";
            case "mp4":
                return "video/mp4";
            case "mp3":
                return "audio/mpeg";
            case "docx":
                return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xlsx":
                return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "pptx":
                return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            default:
                return MimeTypeMap.getSingleton()
                        .getMimeTypeFromExtension(ext);
        }
    }

    private void requestStoragePermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 29) {
            return;
        }
        try {
            if (checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE")
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(
                        new String[]{"android.permission.WRITE_EXTERNAL_STORAGE"},
                        REQ_STORAGE);
            }
        } catch (Throwable ignored) {
        }
    }

    private void refreshDownloadsIfVisible(String profileId) {
        refreshDownloadsIfVisible(profileId, false);
    }

    private void refreshDownloadsIfVisible(String profileId, boolean force) {
        if (profileId == null || !profileId.equals(downloadsVisibleProfileId)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && now - lastDownloadsRefreshAt < 1000) {
            return;
        }
        lastDownloadsRefreshAt = now;
        if (downloadsVisibleProfile != null
                && profileId.equals(downloadsVisibleProfile.id)) {
            // Refresh progres ringan: tanpa pemindaian repair ulang.
            showDownloadsFor(downloadsVisibleProfile, false);
        } else {
            showDownloads();
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        try {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(
                        new String[]{"android.permission.POST_NOTIFICATIONS"},
                        REQ_NOTIFICATIONS);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Notifikasi unduhan selesai/gagal; ketuk membuka profilnya. */
    private void notifyDownload(Profile profile, String fileName, boolean success) {
        try {
            NotificationManager manager = (NotificationManager)
                    getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) {
                return;
            }
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel channel = new NotificationChannel(
                        DOWNLOAD_CHANNEL, Lang.t(this, "Unduhan"),
                        NotificationManager.IMPORTANCE_DEFAULT);
                manager.createNotificationChannel(channel);
            }
            Intent intent = new Intent(this, MainActivity.class);
            intent.setAction(Intent.ACTION_VIEW);
            intent.putExtra(EXTRA_PROFILE_ID, profile.id);
            intent.putExtra(EXTRA_OPEN_DOWNLOADS, true);
            intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) {
                flags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent pending = PendingIntent.getActivity(
                    this, profile.id.hashCode(), intent, flags);
            Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, DOWNLOAD_CHANNEL)
                    : new Notification.Builder(this);
            Notification notification = builder
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(success
                            ? Lang.t(this, "Unduhan") + " ✓"
                            : Lang.t(this, "Unduhan") + " ✕")
                    .setContentText((fileName == null ? "" : fileName)
                            + " · " + profile.label)
                    .setContentIntent(pending)
                    .setAutoCancel(true)
                    .build();
            manager.notify((profile.id + fileName).hashCode(), notification);
        } catch (Throwable ignored) {
        }
    }

    private void launchFileChooser(ValueCallback<Uri[]> callback,
                                   String[] acceptTypes, boolean multiple) {
        if (fileCallback != null) {
            try {
                fileCallback.onReceiveValue(null);
            } catch (Throwable ignored) {
            }
        }
        fileCallback = callback;
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        if (acceptTypes != null && acceptTypes.length == 1
                && acceptTypes[0] != null && acceptTypes[0].contains("/")) {
            intent.setType(acceptTypes[0]);
        } else {
            intent.setType("*/*");
            // acceptTypes bisa berisi ekstensi (".pdf") yang bukan MIME;
            // meneruskannya sebagai EXTRA_MIME_TYPES membuat pemilih berkas
            // kosong di sebagian perangkat. Saring yang berbentuk tipe/subtipe.
            if (acceptTypes != null && acceptTypes.length > 0) {
                java.util.List<String> mimes = new java.util.ArrayList<>();
                for (String type : acceptTypes) {
                    if (type != null && type.contains("/")) {
                        mimes.add(type.trim());
                    }
                }
                if (!mimes.isEmpty()) {
                    intent.putExtra(Intent.EXTRA_MIME_TYPES,
                            mimes.toArray(new String[0]));
                }
            }
        }
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
        try {
            suppressNextLock = true;
            suppressLockSince = System.currentTimeMillis();
            startActivityForResult(
                    Intent.createChooser(intent, Lang.t(this, "Buka")),
                    REQ_FILE_CHOOSER);
        } catch (Throwable e) {
            suppressNextLock = false;
            fileCallback = null;
            try {
                callback.onReceiveValue(null);
            } catch (Throwable ignored) {
            }
            toast("Pemilih berkas tidak tersedia.");
        }
    }

    private void confirmExternal(String url) {
        if (externalDialogShowing || isFinishing() || isDestroyed()) {
            return;
        }
        externalDialogShowing = true;
        String host = NavigationPolicy.hostOf(url);
        if (host == null) {
            int colon = url.indexOf(':');
            host = colon > 0 ? url.substring(0, colon) + ":"
                    : null;
        }
        boolean shown = showDialog(new AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "Buka di luar Privat Muse?"))
                .setMessage((host != null ? host + "\n" : "")
                        + Lang.t(this, "Tautan ini dibuka di browser sistem."))
                .setPositiveButton(Lang.t(this, "Buka"), (d, w) -> {
                    try {
                        suppressNextLock = true;
            suppressLockSince = System.currentTimeMillis();
                        openExternalCompat(url);
                    } catch (Throwable e) {
                        suppressNextLock = false;
                    }
                })
                .setNegativeButton(Lang.t(this, "Batal"), null)
                .setOnDismissListener(d -> externalDialogShowing = false));
        if (!shown) {
            externalDialogShowing = false;
        }
    }


    /** Buka tautan luar sekompatibel mungkin di aplikasi sistem. */
    private void openExternalCompat(String url) {
        try {
            if (url != null && url.toLowerCase(java.util.Locale.ROOT)
                    .startsWith("intent:")) {
                Intent intent = Intent.parseUri(url,
                        Intent.URI_INTENT_SCHEME);
                intent.addCategory(Intent.CATEGORY_BROWSABLE);
                intent.setComponent(null);
                intent.setSelector(null);
                try {
                    startActivity(intent);
                    return;
                } catch (Throwable noApp) {
                    String fallback = intent.getStringExtra(
                            "browser_fallback_url");
                    if (fallback != null && (fallback.startsWith("https://")
                            || fallback.startsWith("http://"))) {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse(fallback)));
                        return;
                    }
                    throw noApp;
                }
            }
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable e) {
            suppressNextLock = false;
            toast("Tidak bisa membuka tautan ini.");
        }
    }


    private android.webkit.PermissionRequest pendingMicRequest;
    private static final int REQ_MIC = 7101;


    private void requestMicCameraPermissions() {
        java.util.List<String> need = new java.util.ArrayList<>();
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            need.add(android.Manifest.permission.RECORD_AUDIO);
        }
        if (checkSelfPermission(android.Manifest.permission.CAMERA)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            need.add(android.Manifest.permission.CAMERA);
        }
        if (need.isEmpty()) {
            toast("Mikrofon & kamera sudah diizinkan. "
                    + "Muat ulang halaman lalu coba lagi.");
            return;
        }
        requestPermissions(need.toArray(new String[0]), REQ_MIC);
    }

    private void handleMicPermission(
            android.webkit.PermissionRequest request) {
        try {
            java.util.List<String> need = new java.util.ArrayList<>();
            for (String r : request.getResources()) {
                if (android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE
                        .equals(r) && checkSelfPermission(
                        android.Manifest.permission.RECORD_AUDIO)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    need.add(android.Manifest.permission.RECORD_AUDIO);
                }
                if (android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE
                        .equals(r) && checkSelfPermission(
                        android.Manifest.permission.CAMERA)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    need.add(android.Manifest.permission.CAMERA);
                }
            }
            if (need.isEmpty()) {
                grantMic(request);
                return;
            }
            if (pendingMicRequest != null) {
                try { pendingMicRequest.deny(); } catch (Throwable ignored) { }
            }
            pendingMicRequest = request;
            requestPermissions(need.toArray(new String[0]), REQ_MIC);
        } catch (Throwable t) {
            try { request.deny(); } catch (Throwable ignored) { }
        }
    }

    private void grantMic(android.webkit.PermissionRequest request) {
        java.util.List<String> grant = new java.util.ArrayList<>();
        for (String r : request.getResources()) {
            if (android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)
                    && checkSelfPermission(
                            android.Manifest.permission.RECORD_AUDIO)
                            == android.content.pm.PackageManager
                                    .PERMISSION_GRANTED) {
                grant.add(r);
            }
            if (android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)
                    && checkSelfPermission(android.Manifest.permission.CAMERA)
                            == android.content.pm.PackageManager
                                    .PERMISSION_GRANTED) {
                grant.add(r);
            }
            if (android.webkit.PermissionRequest
                    .RESOURCE_PROTECTED_MEDIA_ID.equals(r)) {
                grant.add(r);
            }
        }
        if (grant.isEmpty()) {
            request.deny();
        } else {
            request.grant(grant.toArray(new String[0]));
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
            String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MIC && pendingMicRequest == null) {
            boolean mic = checkSelfPermission(
                    android.Manifest.permission.RECORD_AUDIO)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
            toast(mic ? "Mikrofon diizinkan. Muat ulang halaman lalu coba lagi."
                    : "Mikrofon belum diizinkan. Buka Pengaturan HP > "
                            + "Aplikasi > Privat Muse > Izin.");
        }
        if (requestCode == REQ_MIC && pendingMicRequest != null) {
            android.webkit.PermissionRequest req = pendingMicRequest;
            pendingMicRequest = null;
            try {
                grantMic(req);
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (AppLock.handleActivityResult(requestCode, resultCode)) {
            return;
        }
        if (requestCode == REQ_AVATAR) {
            String profileId = pendingAvatarProfileId;
            pendingAvatarProfileId = null;
            if (resultCode == RESULT_OK && data != null
                    && data.getData() != null && profileId != null) {
                if (saveAvatarFromUri(profileId, data.getData())) {
                    toast(Lang.t(this, "Foto profil diperbarui."));
                    refreshAvatarUi();
                } else {
                    toast(Lang.t(this, "Gagal membaca foto itu."));
                }
            }
            return;
        }
        if (requestCode == REQ_FILE_CHOOSER && fileCallback != null) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    result = new Uri[n];
                    for (int i = 0; i < n; i++) {
                        result[i] = data.getClipData().getItemAt(i).getUri();
                    }
                } else if (data.getData() != null) {
                    result = new Uri[]{data.getData()};
                }
            }
            ValueCallback<Uri[]> cb = fileCallback;
            fileCallback = null;
            try {
                cb.onReceiveValue(result);
            } catch (Throwable ignored) {
            }
        }
    }

    // ---------- umum ----------

    private void setContent(View view) {
        if (view == null || content == null) {
            return;
        }
        if (view.getParent() instanceof ViewGroup) {
            ((ViewGroup) view.getParent()).removeView(view);
        }
        root.setBackgroundColor(Theme.BG);
        content.removeAllViews();
        content.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void toast(String msg) {
        if (msg == null || msg.isEmpty() || isFinishing()) {
            return;
        }
        try {
            runOnUiThread(() -> {
                try {
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                    }
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private void showCrashReportIfAny() {
        try {
            File f = new File(getFilesDir(), "crash-last.txt");
            if (!f.isFile()) {
                return;
            }
            crashReportPending = false;
            // Baca via stream biasa (java.nio.file.Files baru ada API 26;
            // di API 24-25 cara lama melempar dan laporan tidak pernah tampil).
            StringBuilder sb = new StringBuilder();
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] buffer = new byte[4096];
                int read;
                while ((read = in.read(buffer)) != -1 && sb.length() < 8192) {
                    sb.append(new String(buffer, 0, read, StandardCharsets.UTF_8));
                }
            }
            String text = sb.toString();
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            if (text.length() > 1600) {
                text = text.substring(0, 1600) + "\n…";
            }
            showDialog(new AlertDialog.Builder(this)
                    .setTitle("Aplikasi sempat berhenti")
                    .setMessage(text)
                    .setPositiveButton("OK", null));
        } catch (Throwable ignored) {
        }
    }


    /**
     * Mode layar penuh imersif: status bar dan navigation bar disembunyikan,
     * konten aplikasi memakai seluruh tinggi layar termasuk area cutout.
     * Swipe dari tepi atas/bawah memunculkan bar sistem sementara; sesudah
     * itu Android menyembunyikannya lagi. Toolbar profil tetap tampil agar
     * menu, kembali, muat ulang, dan unduhan selalu mudah dijangkau.
     */
    private void applySystemBars() {
        try {
            android.view.Window window = getWindow();
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);

            if (android.os.Build.VERSION.SDK_INT >= 28) {
                android.view.WindowManager.LayoutParams attrs = window.getAttributes();
                attrs.layoutInDisplayCutoutMode =
                        android.view.WindowManager.LayoutParams
                                .LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                window.setAttributes(attrs);
            }

            View decor = window.getDecorView();
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false);
                android.view.WindowInsetsController controller =
                        decor.getWindowInsetsController();
                if (controller != null) {
                    controller.setSystemBarsBehavior(
                            android.view.WindowInsetsController
                                    .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    int appearance = Theme.currentPalette().light
                            ? android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                            : 0;
                    controller.setSystemBarsAppearance(appearance,
                            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                    controller.hide(android.view.WindowInsets.Type.statusBars()
                            | android.view.WindowInsets.Type.navigationBars());
                }
            } else {
                int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
                if (Theme.currentPalette().light) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (android.os.Build.VERSION.SDK_INT >= 26) {
                        flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                }
                decor.setSystemUiVisibility(flags);
            }
        } catch (Throwable ignored) {
            // Perangkat lama / OEM tertentu bisa menolak sebagian flag;
            // aplikasi tetap jalan normal tanpa force close.
        }
    }

    /** Warnai ulang chrome semua sesi cache sesudah ganti tema. */
    private void refreshChromeColors() {
        root.setBackgroundColor(Theme.BG);
        drawer.setBackgroundColor(Theme.DRAWER);
        for (Session session : sessions.values()) {
            if (session.toolbar != null) {
                session.toolbar.setBackgroundColor(Theme.SURFACE);
                if (session.toolbar instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) session.toolbar;
                    for (int i = 0; i < group.getChildCount(); i++) {
                        View child = group.getChildAt(i);
                        if (child instanceof android.widget.ImageButton) {
                            Theme.refreshIconButton(
                                    (android.widget.ImageButton) child);
                        }
                    }
                }
            }
            if (session.title != null) {
                session.title.setTextColor(Theme.TEXT);
            }
            if (session.warn instanceof TextView) {
                session.warn.setBackgroundColor(Theme.SURFACE);
                ((TextView) session.warn).setTextColor(Theme.DANGER);
            }
            if (session.progress != null
                    && session.progress.getProgressDrawable() != null) {
                session.progress.getProgressDrawable().setColorFilter(
                        Theme.ACCENT, android.graphics.PorterDuff.Mode.SRC_IN);
            }
            if (session.screen != null) {
                session.screen.setBackgroundColor(Theme.BG);
            }
            if (session.findBar != null) {
                session.findBar.setBackgroundColor(Theme.SURFACE);
            }
            if (session.errorOverlay != null) {
                session.errorOverlay.setBackgroundColor(Theme.BG);
            }
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        // Geser dari tepi kiri membuka panel sesi.
        if (!drawerOpen && lockOverlay == null) {
            if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                touchDownX = ev.getX();
                edgeSwipeCandidate = touchDownX <= Theme.dp(this, 28);
            } else if (ev.getAction() == MotionEvent.ACTION_MOVE
                    && edgeSwipeCandidate
                    && ev.getX() - touchDownX > Theme.dp(this, 64)) {
                edgeSwipeCandidate = false;
                openDrawer();
                return true;
            } else if (ev.getAction() == MotionEvent.ACTION_UP
                    || ev.getAction() == MotionEvent.ACTION_CANCEL) {
                edgeSwipeCandidate = false;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public void onBackPressed() {
        if (browserVisible && currentSession != null
                && currentSession.engine.isFullscreenVideo()) {
            currentSession.engine.hideFullscreenVideo();
            return;
        }
        if (lockOverlay != null) {
            moveTaskToBack(true);
            return;
        }
        if (drawerOpen) {
            closeDrawer();
            return;
        }
        if (browserVisible && currentSession != null
                && currentSession.engine.canGoBack()) {
            currentSession.engine.goBack();
            return;
        }
        if (!onProfileList) {
            showProfiles();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
            // Aplikasi di latar + memori ketat: sisakan sesi aktif saja.
            cancelPrewarm();
            evictDownTo(currentSession, 1);
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            cancelPrewarm();
            evictDownTo(currentSession, Math.min(2, warmLimit()));
        } else if (level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            // UI tersembunyi saja bukan krisis memori: cukup jeda semua
            // sesi, jangan kosongkan cache hangat.
            cancelPrewarm();
            for (Session session : sessions.values()) {
                if (session != null && session.engine != null) {
                    session.engine.pause();
                }
            }
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            // RAM ketat saat berjalan: simpan semua sesi tidak aktif
            // sebagai state dingin, sisakan sesi aktif saja agar
            // aplikasi tidak dibunuh sistem.
            cancelPrewarm();
            evictDownTo(currentSession, 1);
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            cancelPrewarm();
            evictDownTo(currentSession, Math.max(2, warmLimit() - 1));
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE) {
            cancelPrewarm();
        }
    }

    @Override
    protected void onDestroy() {
        cancelPrewarm();
        if (fileCallback != null) {
            try {
                fileCallback.onReceiveValue(null);
            } catch (Throwable ignored) {
            }
            fileCallback = null;
        }
        for (ActiveDownload item
                : new ArrayList<>(activeDownloads.values())) {
            item.cancelled = true;
            try {
                if (item.cancelAction != null) {
                    item.cancelAction.run();
                }
            } catch (Throwable ignored) {
            }
        }
        activeDownloads.clear();
        for (Session session : sessions.values()) {
            if (session.loadRetryRunnable != null) {
                root.removeCallbacks(session.loadRetryRunnable);
            }
            if (session.loadWatchdogRunnable != null) {
                root.removeCallbacks(session.loadWatchdogRunnable);
            }
            if (session.findRunnable != null) {
                root.removeCallbacks(session.findRunnable);
            }
        }
        if (networkCallback != null) {
            try {
                ConnectivityManager cm = (ConnectivityManager)
                        getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm != null) {
                    cm.unregisterNetworkCallback(networkCallback);
                }
            } catch (Throwable ignored) {
            }
            networkCallback = null;
        }
        for (Session session : sessions.values()) {
            try {
                session.engine.destroy();
            } catch (Throwable ignored) {
            }
        }
        sessions.clear();
        currentSession = null;
        super.onDestroy();
    }
}
