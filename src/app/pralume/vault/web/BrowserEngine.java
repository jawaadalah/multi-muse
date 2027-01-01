package app.pralume.vault.web;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Message;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SafeBrowsingResponse;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.webkit.ProfileStore;
import androidx.webkit.ScriptHandler;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import app.pralume.vault.data.Profile;
import app.pralume.vault.data.SettingsStore;

/**
 * Mesin WebView satu profil Privat Muse.
 *
 * Isolasi sesi memakai AndroidX WebKit Multi-Profile: profil WebView
 * dipasang SEBELUM navigasi apa pun dan cookie pihak ketiga dimatikan lewat
 * CookieManager profil itu. Bila perangkat tidak mendukung multi-profil
 * atau pemasangan gagal, isIsolated() false (fail-closed, mode satu profil
 * berlabel jelas oleh koordinator) -- tidak pernah berpura-pura terisolasi
 * dengan trik cookie manual.
 *
 * Batas keras: tanpa jembatan JavaScript, User-Agent bawaan apa adanya,
 * tanpa proxy/spoofing/fingerprint, error TLS selalu cancel, izin
 * kamera/mikrofon/geolokasi selalu ditolak.
 */
public final class BrowserEngine {

    public interface Listener {
        void onProgress(int percent);

        void onTitle(String title);

        void onExternalUrl(String url);

        void onError(String msg);

        void onDownload(String url, String contentDisposition, String mimeType,
                        String userAgent, String suggestedName);

        void onShowFileChooser(ValueCallback<Uri[]> callback, String[] acceptTypes,
                               boolean multiple);

        /** Renderer utama mati/dibunuh sistem (mis. sesi latar di-waive). */
        void onRendererGone();

        void onPageStarted(String url);

        void onPageFinished(String url, String title);

        /** Kegagalan muat frame utama (offline, DNS, TLS, Safe Browsing). */
        void onPageError(String url, String message, int errorCode);

        void onFindResult(int activeMatch, int totalMatches);

        /** Halaman internal meminta mikrofon; koordinator meminta
         *  izin Android lalu menjawab request ini. */
        void onMicPermission(android.webkit.PermissionRequest request);
    }

    private static final String HOME_URL = "https://muse.ai";

    /**
     * Blokir WebRTC: ganti konstruktor RTCPeerConnection dengan fungsi
     * yang selalu menolak, sebelum skrip halaman berjalan (document
     * start). Tanpa peer connection, halaman tidak bisa mengumpulkan
     * kandidat ICE berisi IP lokal WiFi/HP. Chat/login/unduhan tidak
     * memakai WebRTC; yang terpengaruh hanya panggilan suara/video di
     * halaman web. IP publik tetap terlihat situs apa adanya.
     */
    static final String WEBRTC_BLOCK_SCRIPT =
            "(function(){try{"
            + "var blocked=function(){throw new DOMException("
            + "'WebRTC diblokir Privat Muse','NotAllowedError');};"
            + "['RTCPeerConnection','webkitRTCPeerConnection',"
            + "'mozRTCPeerConnection'].forEach(function(k){"
            + "try{Object.defineProperty(window,k,"
            + "{value:blocked,configurable:false,writable:false});}"
            + "catch(e){try{window[k]=blocked;}catch(_){}}});"
            + "}catch(e){}})();";

    /** Penangkap Blob + nama asli berkas (lihat injectBlobHook). */
    static final String BLOB_HOOK_SCRIPT =
            "(function(){"
            + "if(window.__mmHookVersion>=2){return 'already';}"
            + "window.__mmHookVersion=2;window.__mmHookInstalled=true;"
            + "window.__mmBlobs=window.__mmBlobs||{};"
            + "window.__mmBlobKeys=window.__mmBlobKeys||[];"
            + "window.__mmDownloadNames=window.__mmDownloadNames||{};"
            + "window.__mmLastDownloadName=window.__mmLastDownloadName||'';"
            + "window.__mmLastDownloadAt=window.__mmLastDownloadAt||0;"
            + "function remember(href,name){try{if(!href||!name)return;"
            + "name=String(name).trim();if(!name)return;"
            + "window.__mmDownloadNames[href]=name;"
            + "if(/^(blob|data):/i.test(href)){"
            + "window.__mmLastDownloadName=name;"
            + "window.__mmLastDownloadAt=Date.now();}"
            + "var keys=Object.keys(window.__mmDownloadNames);"
            + "while(keys.length>24){"
            + "delete window.__mmDownloadNames[keys.shift()];}"
            + "}catch(e){}}"
            + "function anchorName(a){try{if(!a)return '';"
            + "var n=a.getAttribute?a.getAttribute('download'):null;"
            + "if(n&&String(n).trim())return String(n).trim();"
            + "n=a.title||(a.getAttribute?a.getAttribute('aria-label'):'')"
            + "||'';n=String(n).trim();"
            + "return /\\.[A-Za-z0-9]{1,12}(\\s|$|\\u00B7|\\()/.test(n)"
            + "?n:'';}catch(e){return '';}}"
            + "var origCreate=URL.createObjectURL.bind(URL);"
            + "URL.createObjectURL=function(obj){"
            + "var u=origCreate(obj);"
            + "try{if(obj instanceof Blob&&obj.size>0"
            + "&&obj.size<=104857600){"
            + "window.__mmBlobs[u]=obj;"
            + "window.__mmBlobKeys.push(u);"
            + "if(obj.name){remember(u,obj.name);}"
            + "while(window.__mmBlobKeys.length>4){"
            + "var old=window.__mmBlobKeys.shift();"
            + "delete window.__mmBlobs[old];"
            + "delete window.__mmDownloadNames[old];}"
            + "}}catch(e){}"
            + "return u;};"
            + "try{var origAnchorClick=HTMLAnchorElement.prototype.click;"
            + "HTMLAnchorElement.prototype.click=function(){"
            + "remember(this.href,anchorName(this));"
            + "return origAnchorClick.apply(this,arguments);};}catch(e){}"
            + "try{document.addEventListener('click',function(e){try{"
            + "var t=e.target;"
            + "var a=t&&t.closest?t.closest('a[href]'):null;"
            + "if(a){remember(a.href,anchorName(a));return;}"
            + "var el=t&&t.closest"
            + "?t.closest('button,[role=\"button\"]'):null;"
            + "if(el){var label=el.getAttribute('aria-label')"
            + "||el.title||el.textContent||'';"
            + "label=String(label).trim();"
            + "if(/\\.[A-Za-z0-9]{1,12}(\\s|$|\\u00B7|\\()/.test(label)){"
            + "window.__mmLastDownloadName=label.slice(0,300);"
            + "window.__mmLastDownloadAt=Date.now();}}"
            + "}catch(err){}},true);}catch(e){}"
            + "return 'installed';})()";

    private static Boolean documentStartSupported;

    public static boolean documentStartSupported() {
        if (documentStartSupported == null) {
            try {
                documentStartSupported = WebViewFeature.isFeatureSupported(
                        WebViewFeature.DOCUMENT_START_SCRIPT);
            } catch (Throwable t) {
                documentStartSupported = false;
            }
        }
        return documentStartSupported;
    }


    private final Context context;
    private final Profile profile;
    private final SettingsStore settings;
    private final Listener listener;
    private final FrameLayout root;

    private WebView webView;
    private WebView popup;
    /** WebView sumber unduhan terakhir (blob hanya hidup di konteksnya). */
    private WebView lastDownloadView;
    private CookieManager profileCookieManager;
    private boolean isolated;
    private boolean lastBuildIsolated;
    private boolean destroyed;
    private final java.util.Map<WebView, ScriptHandler> webRtcHandlers =
            new java.util.WeakHashMap<>();
    private int textZoom = 100;

    public BrowserEngine(Context ctx, Profile profile, SettingsStore settings,
                         Listener listener) {
        this.context = ctx;
        this.profile = profile;
        this.settings = settings;
        this.listener = listener;
        this.root = new FrameLayout(ctx);
        try {
            WebView.setWebContentsDebuggingEnabled(false);
        } catch (Throwable ignored) {
        }
        try {
            this.webView = buildWebView(false);
        } catch (Throwable t) {
            // WebView provider nonaktif/bermasalah: tampilkan pesan di layar,
            // jangan force close seluruh aplikasi.
            this.webView = null;
            lastBuildIsolated = false;
            android.widget.TextView placeholder = new android.widget.TextView(ctx);
            placeholder.setText("WebView tidak bisa dibuat di perangkat ini. "
                    + "Perbarui / aktifkan Android System WebView atau Chrome, "
                    + "lalu buka ulang profil ini.\n("
                    + t.getClass().getSimpleName() + ")");
            placeholder.setTextSize(16);
            placeholder.setPadding(48, 48, 48, 48);
            root.addView(placeholder, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        this.isolated = lastBuildIsolated;
        if (webView != null) {
            root.addView(webView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    /** FrameLayout berisi WebView utama (+ overlay popup di atasnya bila ada). */
    public View view() {
        return root;
    }

    /** True hanya bila profil WebView terpisah benar-benar terpasang. */
    public boolean isIsolated() {
        return isolated;
    }

    /** URL halaman utama saat ini (untuk pemulihan sesi dingin). */
    public String currentUrl() {
        try {
            return webView == null ? null : webView.getUrl();
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Cookie sesi profil ini untuk satu URL, sesaat untuk unduhan yang
     * diminta user. Nilai ini tidak disimpan, ditampilkan, atau dicatat
     * aplikasi; CookieManager sendiri yang menentukan cookie mana yang
     * berhak dikirim ke host URL tersebut.
     */
    public String cookieForUrl(String url) {
        if (url == null) {
            return null;
        }
        try {
            CookieManager cookies = profileCookieManager != null
                    ? profileCookieManager : CookieManager.getInstance();
            return cookies.getCookie(url);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Callback membaca berkas blob: dari halaman, per potongan. */
    public interface BlobCallback {
        /** Nama asli berkas dari halaman (atribut download/File.name). */
        default void onMeta(String suggestedName, String mimeType, long total) {
        }

        void onChunk(byte[] chunk, long done, long total, String mimeType);

        void onDone(long total, String mimeType);

        void onError(String msg);
    }

    private static final long MAX_BLOB_BYTES = 100L * 1024L * 1024L;
    private static final int BLOB_CHUNK = 256 * 1024;

    /**
     * Baca blob: yang baru saja diklik user untuk diunduh. Berkas blob
     * hanya ada di memori halaman, jadi dibaca dari konteks halaman itu
     * sendiri per potongan 256 KB lewat evaluateJavascript satu arah
     * (tanpa jembatan JavaScript permanen). Hanya blob dari host
     * internal muse.ai / auth Meta yang diterima.
     */
    /** Batalkan pembacaan blob yang sedang berjalan. */
    public void cancelBlobRead() {
        blobReadCancelled = true;
    }

    public void readBlob(String blobUrl, BlobCallback cb) {
        blobReadCancelled = false;
        if (cb == null) {
            return;
        }
        WebView view = lastDownloadView != null ? lastDownloadView : webView;
        if (destroyed || view == null || blobUrl == null
                || !isInternalBlobUrl(blobUrl)) {
            cb.onError("Unduhan blob dari halaman ini tidak bisa dibaca. "
                    + "Muat ulang halaman lalu coba lagi.");
            return;
        }
        String key = "__mmb" + System.nanoTime();
        android.os.Handler handler =
                new android.os.Handler(android.os.Looper.getMainLooper());
        // Akar bug v2.8.0/2.8.1: halaman membuat blob URL, memicu
        // unduhan, lalu segera revokeObjectURL, sehingga fetch(blobUrl)
        // sesudahnya selalu gagal. Hook di bawah menangkap objek Blob
        // saat createObjectURL, jadi baca dari tangkapan itu dulu;
        // fetch hanya cadangan untuk blob yang lolos dari hook.
        String quoted = org.json.JSONObject.quote(blobUrl);
        String start = "(function(){window." + key + "='WAIT';"
                + "var captured=(window.__mmBlobs&&window.__mmBlobs["
                + quoted + "])||null;"
                + "var suggested=(window.__mmDownloadNames"
                + "&&window.__mmDownloadNames[" + quoted + "])||'';"
                + "if(!suggested&&Date.now()"
                + "-(window.__mmLastDownloadAt||0)<15000){"
                + "suggested=window.__mmLastDownloadName||'';}"
                + "var p=captured?Promise.resolve(captured)"
                + ":fetch(" + quoted + ").then(function(r){return r.blob();});"
                + "p.then(function(b){window." + key + "b=b;"
                + "if(!suggested&&b.name){suggested=b.name;}"
                + "window." + key + "='OK|'+b.size+'|'+(b.type||'')+'|'"
                + "+encodeURIComponent(suggested||'');})"
                + ".catch(function(e){window." + key + "='ERR|'+e;});"
                + "return 'started';})()";
        try {
            view.evaluateJavascript(start, null);
        } catch (Throwable t) {
            cb.onError("Unduhan blob gagal dimulai.");
            return;
        }
        pollBlobReady(view, key, blobUrl, cb, handler, System.currentTimeMillis());
    }

    private boolean isInternalBlobUrl(String blobUrl) {
        String lower = blobUrl.toLowerCase(java.util.Locale.ROOT);
        if (!lower.startsWith("blob:https://")) {
            return false;
        }
        String inner = blobUrl.substring("blob:".length());
        return NavigationPolicy.decide(inner, false, true)
                == NavigationPolicy.Decision.INTERNAL;
    }

    private String decodeJsString(String value) {
        if (value == null || "null".equals(value)) {
            return null;
        }
        try {
            return new org.json.JSONArray("[" + value + "]").getString(0);
        } catch (Throwable t) {
            return null;
        }
    }

    private void pollBlobReady(WebView view, String key, String blobUrl,
                               BlobCallback cb,
                               android.os.Handler handler, long startedAt) {
        if (blobReadCancelled) {
            cleanupBlob(view, key, blobUrl);
            return;
        }
        if (destroyed) {
            cb.onError("Unduhan blob terputus.");
            return;
        }
        if (System.currentTimeMillis() - startedAt > 60000) {
            cleanupBlob(view, key, blobUrl);
            cb.onError("Unduhan blob terlalu lama dibaca dari halaman.");
            return;
        }
        try {
            view.evaluateJavascript("window." + key + "||''", value -> {
                String state = decodeJsString(value);
                if (state == null || state.isEmpty() || "WAIT".equals(state)) {
                    handler.postDelayed(() -> pollBlobReady(
                            view, key, blobUrl, cb, handler, startedAt), 250);
                    return;
                }
                if (state.startsWith("ERR")) {
                    cleanupBlob(view, key, blobUrl);
                    cb.onError("Berkas blob tidak bisa dibaca dari halaman. "
                            + "Muat ulang halaman lalu coba lagi.");
                    return;
                }
                String[] parts = state.split("\\|", 4);
                long total = 0;
                String mime = "";
                String suggestedName = "";
                try {
                    total = Long.parseLong(parts[1]);
                    mime = parts.length > 2 ? parts[2] : "";
                    if (parts.length > 3 && !parts[3].isEmpty()) {
                        suggestedName = java.net.URLDecoder.decode(
                                parts[3], "UTF-8");
                    }
                } catch (Throwable ignored) {
                }
                if (total > MAX_BLOB_BYTES) {
                    cleanupBlob(view, key, blobUrl);
                    cb.onError("Berkas blob lebih besar dari batas 100 MB.");
                    return;
                }
                try {
                    cb.onMeta(suggestedName, mime, total);
                } catch (Throwable ignored) {
                }
                readBlobChunk(view, key, blobUrl, cb, handler, 0, total, mime,
                        System.currentTimeMillis());
            });
        } catch (Throwable t) {
            cb.onError("Unduhan blob terputus.");
        }
    }

    private void readBlobChunk(WebView view, String key, String blobUrl,
                               BlobCallback cb,
                               android.os.Handler handler, long offset,
                               long total, String mime, long startedAt) {
        if (blobReadCancelled) {
            cleanupBlob(view, key, blobUrl);
            return;
        }
        if (System.currentTimeMillis() - startedAt > 300000) {
            cleanupBlob(view, key, blobUrl);
            cb.onError("Unduhan blob terlalu lama dibaca dari halaman.");
            return;
        }
        if (offset >= total) {
            cleanupBlob(view, key, blobUrl);
            cb.onDone(total, mime);
            return;
        }
        long end = Math.min(total, offset + BLOB_CHUNK);
        String script = "(function(){window." + key + "c='WAIT';"
                + "var s=window." + key + "b.slice(" + offset + "," + end + ");"
                + "var r=new FileReader();"
                + "r.onload=function(){window." + key + "c=r.result;};"
                + "r.onerror=function(){window." + key + "c='ERR';};"
                + "r.readAsDataURL(s);return 'started';})()";
        try {
            view.evaluateJavascript(script, null);
        } catch (Throwable t) {
            cleanupBlob(view, key, blobUrl);
            cb.onError("Unduhan blob terputus.");
            return;
        }
        pollBlobChunk(view, key, blobUrl, cb, handler, offset, end, total,
                mime, startedAt);
    }

    private void pollBlobChunk(WebView view, String key, String blobUrl,
                               BlobCallback cb,
                               android.os.Handler handler, long offset,
                               long end, long total, String mime,
                               long startedAt) {
        if (blobReadCancelled) {
            cleanupBlob(view, key, blobUrl);
            return;
        }
        if (destroyed || System.currentTimeMillis() - startedAt > 300000) {
            cleanupBlob(view, key, blobUrl);
            cb.onError("Unduhan blob terputus.");
            return;
        }
        try {
            view.evaluateJavascript("window." + key + "c||''", value -> {
                String data = decodeJsString(value);
                if (data == null || data.isEmpty() || "WAIT".equals(data)) {
                    handler.postDelayed(() -> pollBlobChunk(view, key, blobUrl,
                            cb, handler, offset, end, total, mime, startedAt), 120);
                    return;
                }
                if ("ERR".equals(data) || !data.startsWith("data:")) {
                    cleanupBlob(view, key, blobUrl);
                    cb.onError("Berkas blob tidak bisa dibaca dari halaman.");
                    return;
                }
                int comma = data.indexOf(',');
                byte[] chunk;
                try {
                    chunk = android.util.Base64.decode(
                            data.substring(comma + 1),
                            android.util.Base64.DEFAULT);
                } catch (Throwable t) {
                    cleanupBlob(view, key, blobUrl);
                    cb.onError("Berkas blob rusak saat dibaca.");
                    return;
                }
                long done = offset + chunk.length;
                cb.onChunk(chunk, done, total, mime);
                // Deadline total dari awal chunk pertama tidak direset
                // per potongan; poll per chunk tetap maks 60 detik.
                readBlobChunk(view, key, blobUrl, cb, handler, end, total,
                        mime, startedAt);
            });
        } catch (Throwable t) {
            cleanupBlob(view, key, blobUrl);
            cb.onError("Unduhan blob terputus.");
        }
    }

    private void cleanupBlob(WebView view, String key, String blobUrl) {
        try {
            view.evaluateJavascript("delete window." + key + ";delete window."
                    + key + "b;delete window." + key + "c;"
                    + "if(window.__mmBlobs){delete window.__mmBlobs["
                    + org.json.JSONObject.quote(blobUrl) + "];}"
                    + "if(window.__mmDownloadNames){"
                    + "delete window.__mmDownloadNames["
                    + org.json.JSONObject.quote(blobUrl) + "];}'ok'", null);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Pasang penangkap Blob + nama asli berkas di halaman internal.
     * Halaman unduhan (termasuk muse.ai) lazimnya: createObjectURL
     * -> klik tautan download -> revokeObjectURL seketika. Tanpa
     * tangkapan ini blob sudah mati sebelum aplikasi sempat
     * membacanya, dan nama aslinya (atribut download anchor /
     * File.name) tidak pernah sampai ke DownloadListener sehingga
     * berkas tersimpan generik "unduhan" tanpa ekstensi. Hook hanya
     * menyimpan referensi 4 Blob terakhir (maks 100 MB per berkas)
     * dan nama unduhan terakhir di memori halaman itu sendiri; tidak
     * ada jembatan JavaScript, tidak ada data yang dikirim ke mana
     * pun sampai user benar-benar menekan unduh.
     */
    /**
     * Pasang penangkap Blob sejak document start di origin internal,
     * sebelum skrip halaman berjalan: blob yang dibuat sangat awal
     * tetap tertangkap dan tidak perlu suntikan ulang tiap halaman
     * selesai dimuat. WebView tanpa document-start memakai
     * injectBlobHook() sebagai cadangan.
     */
    private void installBlobHookDocumentStart(WebView wv) {
        if (wv == null || !documentStartSupported()) {
            return;
        }
        try {
            java.util.Set<String> origins = new java.util.HashSet<>();
            origins.add("https://muse.ai");
            origins.add("https://*.muse.ai");
            origins.add("https://auth.meta.com");
            origins.add("https://accounts.meta.com");
            WebViewCompat.addDocumentStartJavaScript(
                    wv, BLOB_HOOK_SCRIPT, origins);
        } catch (Throwable ignored) {
            // Gagal pasang walau fitur dilaporkan didukung: aktifkan
            // cadangan suntikan halaman untuk WebView ini.
            documentStartFailed.add(wv);
        }
    }

    private void injectBlobHook(WebView view) {
        if (view == null || destroyed || (documentStartSupported()
                && !documentStartFailed.contains(view))) {
            // Jalur utama sudah terpasang sejak document start.
            return;
        }
        String url = null;
        try {
            url = view.getUrl();
        } catch (Throwable ignored) {
        }
        if (url == null || NavigationPolicy.decide(url, false, true)
                != NavigationPolicy.Decision.INTERNAL) {
            return;
        }
        String script = BLOB_HOOK_SCRIPT;
        try {
            view.evaluateJavascript(script, null);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Simpan riwayat/form WebView ke Bundle agar sesi yang dikeluarkan
     * dari cache hangat bisa dipulihkan cepat tanpa WebView tetap hidup.
     * Cookie/sesi login tetap tersimpan di profil WebView perangkat.
     */
    public boolean saveState(android.os.Bundle out) {
        if (destroyed || webView == null || out == null) {
            return false;
        }
        try {
            return webView.saveState(out) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean restoreState(android.os.Bundle state) {
        if (destroyed || state == null) {
            return false;
        }
        try {
            ensureMainWebView();
            return webView != null && webView.restoreState(state) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Muat URL terakhir bila masih internal, selain itu halaman utama. */
    public void loadUrlOrHome(String url) {
        if (destroyed) {
            return;
        }
        try {
            ensureMainWebView();
            if (webView == null) {
                return;
            }
            NavigationPolicy.Decision decision = NavigationPolicy.decide(
                    url, settings != null && settings.metaLoginAllowed(), true);
            webView.loadUrl(decision == NavigationPolicy.Decision.INTERNAL
                    && url != null ? url : HOME_URL);
        } catch (Throwable t) {
            reportError("Halaman gagal dimuat: " + t.getClass().getSimpleName());
        }
    }

    public void loadHome() {
        if (destroyed) {
            return;
        }
        try {
            ensureMainWebView();
            if (webView != null) {
                webView.loadUrl(HOME_URL);
            }
        } catch (Throwable t) {
            reportError("Halaman gagal dimuat: " + t.getClass().getSimpleName());
        }
    }

    public void reload() {
        if (destroyed) {
            return;
        }
        try {
            if (popup != null) {
                popup.reload();
            } else if (webView != null) {
                webView.reload();
            } else {
                // WebView utama hancur karena renderer crash; muat ulang atas
                // tindakan eksplisit user dengan profil yang sama.
                loadHome();
            }
        } catch (Throwable t) {
            reportError("Muat ulang gagal: " + t.getClass().getSimpleName());
        }
    }

    /** Popup dulu, lalu WebView utama. */
    public boolean canGoBack() {
        try {
            if (popup != null) {
                return true;
            }
            return webView != null && webView.canGoBack();
        } catch (Throwable t) {
            // WebView yang sudah dihancurkan melempar IllegalStateException.
            return popup != null;
        }
    }

    public void goBack() {
        try {
            if (popup != null) {
                if (popup.canGoBack()) {
                    popup.goBack();
                } else {
                    closePopup();
                }
            } else if (webView != null && webView.canGoBack()) {
                webView.goBack();
            }
        } catch (Throwable t) {
            if (popup != null) {
                closePopup();
            }
        }
    }

    /** Zoom teks 80-150 persen, diterapkan ke WebView utama + popup. */
    public void setTextZoom(int percent) {
        textZoom = Math.max(80, Math.min(150, percent));
        applyTextZoom(webView);
        applyTextZoom(popup);
    }

    private void applyTextZoom(WebView wv) {
        if (wv == null) {
            return;
        }
        try {
            wv.getSettings().setTextZoom(textZoom);
        } catch (Throwable ignored) {
        }
    }

    /** Cari teks di halaman; hasil lewat Listener.onFindResult. */
    public void findAll(String query) {
        if (destroyed || webView == null) {
            return;
        }
        try {
            if (query == null || query.trim().isEmpty()) {
                webView.clearMatches();
                if (listener != null) {
                    listener.onFindResult(0, 0);
                }
                return;
            }
            webView.findAllAsync(query);
        } catch (Throwable ignored) {
        }
    }

    public void findNext(boolean forward) {
        if (destroyed || webView == null) {
            return;
        }
        try {
            webView.findNext(forward);
        } catch (Throwable ignored) {
        }
    }

    public void clearFind() {
        if (webView == null) {
            return;
        }
        try {
            webView.clearMatches();
        } catch (Throwable ignored) {
        }
    }

    /**
     * Riwayat sesi ini dari back-forward list WebView: pasangan
     * {judul, url}, terbaru di akhir. Hanya di memori sesi.
     */
    public java.util.List<String[]> history() {
        java.util.List<String[]> result = new java.util.ArrayList<>();
        if (destroyed || webView == null) {
            return result;
        }
        try {
            android.webkit.WebBackForwardList list = webView.copyBackForwardList();
            if (list == null) {
                return result;
            }
            for (int i = 0; i < list.getSize(); i++) {
                android.webkit.WebHistoryItem item = list.getItemAtIndex(i);
                if (item == null || item.getUrl() == null) {
                    continue;
                }
                String title = item.getTitle();
                result.add(new String[]{
                        title == null || title.trim().isEmpty()
                                ? item.getUrl() : title,
                        item.getUrl()});
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    public void clearHistory() {
        if (webView == null) {
            return;
        }
        try {
            webView.clearHistory();
        } catch (Throwable ignored) {
        }
    }

    /**
     * Jeda sesi tidak aktif tanpa menghancurkan halaman/riwayatnya.
     * Timer/animasi WebView berhenti, raster di luar layar dimatikan,
     * dan prioritas renderer di-waive agar Android boleh membunuhnya
     * saat RAM ketat (sesi dipulihkan saat dibuka lagi). Inilah yang
     * membuat banyak profil tetap irit baterai: yang berjalan hanya
     * sesi aktif.
     */
    /**
     * Siapkan sesi prewarm di latar TANPA onPause: prioritas renderer
     * di-waive dan raster luar layar dimatikan, tetapi pemuatan
     * halaman dibiarkan selesai. (Bug lama: onPause seketika sesudah
     * loadUrl membekukan timer/JS halaman, sehingga sesi "hangat"
     * sebenarnya belum selesai dimuat dan baru bekerja saat dibuka --
     * terasa sebagai loading lambat.) Jeda penuh dilakukan pemanggil
     * sesudah progres 100% atau batas waktu prewarm.
     */
    /** Ada jaringan internet aktif (belum tentu tervalidasi penuh). */
    public static boolean isOnline(Context ctx) {
        try {
            android.net.ConnectivityManager cm =
                    (android.net.ConnectivityManager) ctx.getSystemService(
                            Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return true;
            }
            android.net.Network network = cm.getActiveNetwork();
            if (network == null) {
                return false;
            }
            android.net.NetworkCapabilities caps =
                    cm.getNetworkCapabilities(network);
            return caps != null && caps.hasCapability(
                    android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * Mode cache mengikuti keadaan jaringan: online normal; offline
     * sajikan cache dulu agar cangkang halaman tetap terbuka alih-alih
     * layar error, tanpa memalsukan data segar.
     */
    public void applyNetworkCacheMode(boolean online) {
        int mode = online ? WebSettings.LOAD_DEFAULT
                : WebSettings.LOAD_CACHE_ELSE_NETWORK;
        applyCacheMode(webView, mode);
        applyCacheMode(popup, mode);
    }

    private void applyCacheMode(WebView wv, int mode) {
        if (wv == null) {
            return;
        }
        try {
            wv.getSettings().setCacheMode(mode);
        } catch (Throwable ignored) {
        }
    }

    public void prepareBackgroundWarm() {
        if (destroyed) {
            return;
        }
        prepareWarmOne(webView);
        prepareWarmOne(popup);
    }

    private void prepareWarmOne(WebView wv) {
        if (wv == null) {
            return;
        }
        try {
            wv.getSettings().setOffscreenPreRaster(false);
        } catch (Throwable ignored) {
        }
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                wv.setRendererPriorityPolicy(
                        WebView.RENDERER_PRIORITY_WAIVED, false);
            } catch (Throwable ignored) {
            }
        }
    }

    public void pause() {
        if (destroyed) {
            return;
        }
        pauseOne(popup);
        pauseOne(webView);
    }

    private void pauseOne(WebView wv) {
        if (wv == null) {
            return;
        }
        try {
            wv.getSettings().setOffscreenPreRaster(false);
        } catch (Throwable ignored) {
        }
        try {
            wv.onPause();
        } catch (Throwable ignored) {
        }
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                wv.setRendererPriorityPolicy(
                        WebView.RENDERER_PRIORITY_WAIVED, false);
            } catch (Throwable ignored) {
            }
        }
    }

    /** Lanjutkan sesi yang kembali ditampilkan; tidak memuat ulang halaman. */
    public void resume() {
        if (destroyed) {
            return;
        }
        resumeOne(webView);
        resumeOne(popup);
    }

    private void resumeOne(WebView wv) {
        if (wv == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                wv.setRendererPriorityPolicy(
                        WebView.RENDERER_PRIORITY_IMPORTANT, true);
            } catch (Throwable ignored) {
            }
        }
        try {
            wv.getSettings().setOffscreenPreRaster(true);
        } catch (Throwable ignored) {
        }
        try {
            wv.onResume();
        } catch (Throwable ignored) {
        }
        repaint(wv);
    }

    /**
     * Sesi hangat yang dijeda kadang kembali hitam/kosong: ubin
     * render hardware tidak digambar ulang. Paksa layout, ganti
     * lapisan sesaat, gambar ulang dua tahap, dan beri tahu
     * halaman ukuran berubah agar SPA menggambar ulang isinya.
     */
    private void repaint(WebView wv) {
        if (wv == null) {
            return;
        }
        try {
            wv.setVisibility(View.VISIBLE);
            wv.setAlpha(1f);
            wv.requestLayout();
            wv.invalidate();
            wv.post(() -> repaintNow(wv));
            wv.postDelayed(() -> repaintNow(wv), 350);
        } catch (Throwable ignored) {
        }
    }

    private void repaintNow(WebView wv) {
        try {
            if (wv.getWidth() <= 0 || wv.getHeight() <= 0) {
                wv.requestLayout();
                return;
            }
            wv.setLayerType(View.LAYER_TYPE_NONE, null);
            wv.invalidate();
            wv.post(() -> {
                try {
                    wv.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                    wv.invalidate();
                    wv.evaluateJavascript(
                            "window.dispatchEvent(new Event('resize'));"
                            + "window.dispatchEvent(new Event("
                            + "'orientationchange'));",
                            null);
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    public boolean isDestroyed() {
        return destroyed;
    }

    /** Best-effort, tidak pernah crash. */
    public void destroy() {
        removeFullscreenVideoView();
        destroyed = true;
        closePopup();
        destroyWebView(webView);
        webView = null;
        try {
            root.removeAllViews();
        } catch (Throwable ignored) {
        }
    }

    public static boolean multiProfileSupported() {
        try {
            return WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Hapus profil WebView milik profil aplikasi ini. Best-effort. */
    public static void deleteWebViewProfile(String profileId) {
        if (profileId == null || !multiProfileSupported()) {
            return;
        }
        try {
            String name = "p_" + profileId.replace("-", "");
            ProfileStore.getInstance().deleteProfile(name);
        } catch (Throwable ignored) {
        }
    }

    // ---------- pembangunan WebView ----------

    private void ensureMainWebView() {
        if (webView != null || destroyed) {
            return;
        }
        try {
            webView = buildWebView(false);
        } catch (Throwable t) {
            webView = null;
            lastBuildIsolated = false;
            isolated = false;
            reportError("WebView tidak bisa dibuat: "
                    + t.getClass().getSimpleName());
            return;
        }
        isolated = lastBuildIsolated;
        root.addView(webView, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (popup != null) {
            popup.bringToFront();
        }
    }

    /**
     * Buat WebView, pasang profil SEBELUM navigasi apa pun, lalu hardening.
     * Hasil isolasi pembangunan terakhir ada di lastBuildIsolated.
     */
    private WebView buildWebView(boolean isPopup) {
        WebView wv = new WebView(context);
        lastBuildIsolated = false;

        if (multiProfileSupported()) {
            try {
                String name = profile.webViewProfileName();
                androidx.webkit.Profile webProfile =
                        ProfileStore.getInstance().getOrCreateProfile(name);
                WebViewCompat.setProfile(wv, name);
                CookieManager cookies = webProfile.getCookieManager();
                profileCookieManager = cookies;
                cookies.setAcceptCookie(true);
                // Ruang/space muse.ai dimuat iframe lintas host dan
                // butuh cookie pihak ketiga untuk sesinya; tetap
                // terisolasi per profil WebView.
                cookies.setAcceptThirdPartyCookies(wv, true);
                lastBuildIsolated = true;
            } catch (Throwable t) {
                // Fail-closed: jangan klaim terisolasi bila pemasangan gagal.
                lastBuildIsolated = false;
            }
        } else {
            // Mode satu profil: cookie pihak ketiga tetap dimatikan lewat
            // CookieManager bawaan, tetapi isIsolated tetap false.
            try {
                CookieManager cookies = CookieManager.getInstance();
                profileCookieManager = cookies;
                cookies.setAcceptCookie(true);
                // Ruang/space muse.ai dimuat iframe lintas host dan
                // butuh cookie pihak ketiga untuk sesinya; tetap
                // terisolasi per profil WebView.
                cookies.setAcceptThirdPartyCookies(wv, true);
            } catch (Throwable ignored) {
            }
        }

        try {
            applyHardening(wv);
        } catch (Throwable ignored) {
            // Sebagian pengaturan gagal di WebView lama: lanjut dengan
            // pengaturan yang berhasil, kebijakan navigasi tetap menjaga.
        }
        syncWebRtcBlock(wv);
            applyToolsTo(wv);
        installBlobHookDocumentStart(wv);
        applyTextZoom(wv);
        if (!isPopup) {
            try {
                wv.setFindListener((activeMatchOrdinal, numberOfMatches,
                                    isDoneCounting) -> {
                    if (listener != null && isDoneCounting) {
                        try {
                            listener.onFindResult(
                                    numberOfMatches == 0 ? 0 : activeMatchOrdinal + 1,
                                    numberOfMatches);
                        } catch (Throwable ignored) {
                        }
                    }
                });
            } catch (Throwable ignored) {
            }
        }
        wv.setWebViewClient(new EngineWebViewClient());
        wv.setWebChromeClient(new EngineChromeClient(isPopup));
        wv.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            lastDownloadView = wv;
            dispatchDownload(wv, url, contentDisposition, mimeType, userAgent);
        });
        return wv;
    }

    /**
     * Teruskan unduhan ke koordinator beserta nama asli berkas dari
     * hook halaman (atribut download anchor / File.name / label
     * tombol). DownloadListener Android tidak membawa nama itu untuk
     * blob/data, jadi ditanyakan ke konteks halaman; bila halaman
     * tidak menjawab dalam 700 ms, unduhan tetap jalan tanpa nama
     * saran (nama dari Content-Disposition/URL/isi berkas).
     */
    private void dispatchDownload(WebView wv, String url,
                                  String contentDisposition, String mimeType,
                                  String userAgent) {
        if (listener == null) {
            return;
        }
        final java.util.concurrent.atomic.AtomicBoolean sent =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.function.Consumer<String> send = suggestedName -> {
            if (sent.compareAndSet(false, true) && listener != null) {
                try {
                    listener.onDownload(url, contentDisposition, mimeType,
                            userAgent, suggestedName);
                } catch (Throwable ignored) {
                }
            }
        };
        // URL data: bisa puluhan MB; jangan kutip utuh ke skrip JS
        // hanya untuk mencari nama. Nama terakhir hook cukup.
        boolean isData = url != null
                && url.regionMatches(true, 0, "data:", 0, 5);
        String quoted = org.json.JSONObject.quote(
                isData ? "data:" : (url == null ? "" : url));
        String script = "(function(){try{"
                + "var m=window.__mmDownloadNames||{};"
                + "var n=m[" + quoted + "]||'';"
                + "if(!n&&/^(blob|data):/i.test(" + quoted + ")"
                + "&&Date.now()-(window.__mmLastDownloadAt||0)<15000){"
                + "n=window.__mmLastDownloadName||'';}"
                + "return n;}catch(e){return '';}})()";
        try {
            wv.evaluateJavascript(script,
                    value -> send.accept(decodeJsString(value)));
        } catch (Throwable t) {
            send.accept(null);
            return;
        }
        new android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed(() -> send.accept(null), 700);
    }

    /**
     * Pasang/lepas pemblokir WebRTC pada satu WebView mengikuti
     * sakelar Settings. Jalur utama document-start script (berjalan
     * sebelum skrip halaman); WebView lama tanpa fitur itu memakai
     * suntikan onPageStarted/onPageFinished sebagai cadangan.
     */
    private void syncWebRtcBlock(WebView wv) {
        if (wv == null) {
            return;
        }
        boolean block = settings == null || settings.blockWebRtc();
        ScriptHandler existing = webRtcHandlers.get(wv);
        if (block && existing == null && documentStartSupported()) {
            try {
                ScriptHandler handler = WebViewCompat
                        .addDocumentStartJavaScript(wv, WEBRTC_BLOCK_SCRIPT,
                                java.util.Collections.singleton("*"));
                webRtcHandlers.put(wv, handler);
            } catch (Throwable ignored) {
                documentStartFailed.add(wv);
            }
        } else if (!block && existing != null) {
            try {
                existing.remove();
            } catch (Throwable ignored) {
            }
            webRtcHandlers.remove(wv);
        }
    }

    private void injectWebRtcBlockFallback(WebView view) {
        if (view == null || (documentStartSupported()
                && !documentStartFailed.contains(view))
                || (settings != null && !settings.blockWebRtc())) {
            return;
        }
        try {
            view.evaluateJavascript(WEBRTC_BLOCK_SCRIPT, null);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Terapkan perubahan sakelar Blokir WebRTC ke sesi ini: handler
     * dipasang/dilepas sekarang, halaman aktif dimuat ulang agar
     * keadaan barunya berlaku seketika; sesi hangat lain berlaku
     * pada navigasi berikutnya. Login dan profil tidak tersentuh.
     */
    public void applyWebRtcSetting(boolean reloadCurrentPage) {
        syncWebRtcBlock(webView);
        syncWebRtcBlock(popup);
        if (reloadCurrentPage && webView != null && !destroyed) {
            try {
                if (webView.getUrl() != null) {
                    webView.reload();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    /** Terapkan tools WebView dari Settings ke sesi ini. */
    public void applyWebTools(boolean reloadCurrentPage) {
        applyToolsTo(webView);
        applyToolsTo(popup);
        if (reloadCurrentPage && webView != null && !destroyed) {
            try {
                if (webView.getUrl() != null) {
                    webView.reload();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void applyToolsTo(WebView wv) {
        if (wv == null || settings == null) {
            return;
        }
        try {
            WebSettings s = wv.getSettings();
            s.setJavaScriptEnabled(settings.toolJavaScript());
            s.setLoadsImagesAutomatically(settings.toolImages());
            s.setBlockNetworkImage(!settings.toolImages());
            s.setMediaPlaybackRequiresUserGesture(!settings.toolAutoplay());
            s.setSupportMultipleWindows(!settings.toolBlockPopup());
            s.setJavaScriptCanOpenWindowsAutomatically(
                    !settings.toolBlockPopup());
            if (settings.toolDataSaver()) {
                s.setCacheMode(WebSettings.LOAD_CACHE_ELSE_NETWORK);
            }
            try {
                android.webkit.CookieManager cm = profileCookieManager != null
                        ? profileCookieManager
                        : android.webkit.CookieManager.getInstance();
                cm.setAcceptThirdPartyCookies(wv, settings.toolCookieThird());
            } catch (Throwable ignored) {
            }
            // Mode desktop = viewport lebar saja; User-Agent tetap
            // bawaan apa adanya (tanpa penyamaran).
            s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(settings.toolDesktopMode());
            if (androidx.webkit.WebViewFeature.isFeatureSupported(
                    androidx.webkit.WebViewFeature.FORCE_DARK)) {
                androidx.webkit.WebSettingsCompat.setForceDark(s,
                        settings.toolForceDark()
                                ? androidx.webkit.WebSettingsCompat.FORCE_DARK_ON
                                : androidx.webkit.WebSettingsCompat.FORCE_DARK_OFF);
            }
        } catch (Throwable ignored) {
        }
    }

    private void applyHardening(WebView wv) {
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        if (Build.VERSION.SDK_INT >= 27) {
            s.setSafeBrowsingEnabled(true);
        }
        s.setGeolocationEnabled(false);
        s.setSaveFormData(false);
        // User-Agent bawaan dipakai apa adanya: jangan diubah.
        // Tanpa jembatan JavaScript ke halaman.
        s.setSupportMultipleWindows(true);
        // Popup autentikasi sering dibuka sesudah proses async; kebijakan
        // navigasi yang sama tetap menjaga WebView anak.
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        // Video/audio halaman boleh berputar saat user mengetuknya di
        // halaman; mewajibkan gestur tambahan membuat pemutar video
        // lama macet di spinner (laporan user 27 Des 2026).
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setCacheMode(isOnline(context)
                ? WebSettings.LOAD_DEFAULT
                : WebSettings.LOAD_CACHE_ELSE_NETWORK);
        s.setOffscreenPreRaster(true);
        // Paket Pro WebView v3.2.0: render, kompatibilitas, keamanan
        // eksplisit (tidak mengandalkan bawaan yang bisa berubah).
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setLoadsImagesAutomatically(true);
        s.setBlockNetworkImage(false);
        s.setBlockNetworkLoads(false);
        s.setMinimumFontSize(8);
        s.setMinimumLogicalFontSize(8);
        s.setNeedInitialFocus(false);
        try {
            s.setSavePassword(false);
        } catch (Throwable ignored) {
        }
        try {
            if (androidx.webkit.WebViewFeature.isFeatureSupported(
                    androidx.webkit.WebViewFeature.FORCE_DARK)) {
                // Halaman muse.ai punya dark mode sendiri; jangan
                // dipaksa gelap dobel oleh WebView.
                androidx.webkit.WebSettingsCompat.setForceDark(s,
                        androidx.webkit.WebSettingsCompat.FORCE_DARK_OFF);
            }
        } catch (Throwable ignored) {
        }
        // Latar sewarna halaman gelap muse.ai: tidak ada kedip
        // putih saat ganti profil / halaman dimuat.
        wv.setBackgroundColor(0xFF171717);
        wv.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        wv.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        if (Build.VERSION.SDK_INT >= 26) {
            wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        }
    }

    private void closePopup() {
        WebView p = popup;
        popup = null;
        if (p != null) {
            try {
                root.removeView(p);
            } catch (Throwable ignored) {
            }
            destroyWebView(p);
        }
    }

    private void destroyWebView(WebView wv) {
        if (wv == null) {
            return;
        }
        try {
            wv.stopLoading();
        } catch (Throwable ignored) {
        }
        try {
            wv.setWebChromeClient(null);
        } catch (Throwable ignored) {
        }
        try {
            wv.setWebViewClient(null);
        } catch (Throwable ignored) {
        }
        try {
            ViewGroup parent = (ViewGroup) wv.getParent();
            if (parent != null) {
                parent.removeView(wv);
            }
        } catch (Throwable ignored) {
        }
        try {
            wv.destroy();
        } catch (Throwable ignored) {
        }
    }

    private void reportError(String msg) {
        if (listener != null && !destroyed) {
            try {
                listener.onError(msg);
            } catch (Throwable ignored) {
            }
        }
    }

    // ---------- WebViewClient ----------

    private final class EngineWebViewClient extends WebViewClient {

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            String url = request.getUrl() == null ? null : request.getUrl().toString();
            boolean mainFrame = request.isForMainFrame();
            NavigationPolicy.Decision decision = NavigationPolicy.decide(
                    url, settings != null && settings.metaLoginAllowed(), mainFrame);
            switch (decision) {
                case INTERNAL:
                    return false;
                case EXTERNAL_CONFIRM:
                    if (listener != null && url != null) {
                        try {
                            listener.onExternalUrl(url);
                        } catch (Throwable ignored) {
                        }
                    }
                    return true;
                case BLOCK:
                default:
                    if (mainFrame && isDangerousScheme(url)) {
                        reportError("Tautan diblokir demi keamanan.");
                    }
                    return true;
            }
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            super.onPageStarted(view, url, favicon);
            injectWebRtcBlockFallback(view);
            // shouldOverrideUrlLoading tidak selalu dipanggil untuk redirect
            // server (302). Periksa lagi di sini agar rantai redirect ke host
            // luar tidak lolos diam-diam ke dalam profil (fail-closed).
            NavigationPolicy.Decision decision = NavigationPolicy.decide(
                    url, settings != null && settings.metaLoginAllowed(), true);
            if (decision == NavigationPolicy.Decision.EXTERNAL_CONFIRM) {
                try {
                    view.stopLoading();
                } catch (Throwable ignored) {
                }
                if (view == popup) {
                    // Jangan tinggalkan overlay popup kosong menutupi induk.
                    // Ditunda keluar dari callback: menghancurkan WebView di
                    // dalam callback-nya sendiri bisa memicu crash native.
                    root.post(() -> closePopup());
                }
                if (listener != null && url != null) {
                    try {
                        listener.onExternalUrl(url);
                    } catch (Throwable ignored) {
                    }
                }
                return;
            }
            if (decision == NavigationPolicy.Decision.BLOCK
                    && url != null && !url.toLowerCase(java.util.Locale.ROOT)
                            .startsWith("about:blank")) {
                try {
                    view.stopLoading();
                } catch (Throwable ignored) {
                }
                if (view == popup) {
                    root.post(() -> closePopup());
                }
                return;
            }
            if (view == popup) {
                view.setVisibility(View.VISIBLE);
                repaint(view);
            }
            if (settings != null) {
                String host = NavigationPolicy.hostOf(url);
                if (host != null) {
                    // SettingsStore sendiri yang memeriksa sakelar log;
                    // hanya host bersih yang dicatat, tidak pernah URL penuh.
                    settings.addDomain(host);
                }
            }
            if (view == webView && listener != null) {
                try {
                    listener.onPageStarted(url);
                } catch (Throwable ignored) {
                }
            }
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            injectWebRtcBlockFallback(view);
            injectBlobHook(view);
            repaint(view);
            if (view == webView && listener != null) {
                try {
                    listener.onPageFinished(url, view.getTitle());
                } catch (Throwable ignored) {
                }
            }
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            // Selalu cancel, tidak pernah proceed.
            if (handler != null) {
                handler.cancel();
            }
            if (listener != null && view == webView) {
                try {
                    listener.onPageError(currentUrl(),
                            "Sertifikat TLS tidak valid, halaman diblokir.",
                            WebViewClient.ERROR_FAILED_SSL_HANDSHAKE);
                } catch (Throwable ignored) {
                }
            } else {
                reportError("Sertifikat TLS tidak valid, halaman diblokir.");
            }
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request,
                                    WebResourceError error) {
            super.onReceivedError(view, request, error);
            if (request != null && request.isForMainFrame()) {
                // -3 = ERROR_ABORTED: hasil stopLoading kita sendiri saat
                // memblokir redirect, bukan kegagalan yang perlu dilaporkan.
                if (error != null && error.getErrorCode() == -3) {
                    return;
                }
                CharSequence desc = error == null ? null : error.getDescription();
                String message = "Gagal memuat halaman"
                        + (desc == null ? "." : ": " + desc);
                if (listener != null && view == webView) {
                    try {
                        String failing = request.getUrl() == null
                                ? currentUrl() : request.getUrl().toString();
                        listener.onPageError(failing, message,
                                error == null ? WebViewClient.ERROR_UNKNOWN
                                        : error.getErrorCode());
                    } catch (Throwable ignored) {
                        reportError(message);
                    }
                } else {
                    reportError(message);
                    if (view == popup) {
                        // Popup login gagal: tutup agar user tidak
                        // terjebak overlay kosong di atas halaman utama.
                        new android.os.Handler(
                                android.os.Looper.getMainLooper())
                                .postDelayed(() -> closePopup(), 400);
                    }
                }
            }
        }

        @Override
        public void onSafeBrowsingHit(WebView view, WebResourceRequest request,
                                      int threatType, SafeBrowsingResponse callback) {
            if (Build.VERSION.SDK_INT >= 27 && callback != null) {
                callback.backToSafety(true);
            }
            if (listener != null && view == webView) {
                try {
                    listener.onPageError(currentUrl(),
                            "Halaman berbahaya diblokir Safe Browsing.", -999);
                } catch (Throwable ignored) {
                }
            } else {
                reportError("Halaman berbahaya diblokir Safe Browsing.");
            }
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            // API 26+; di perangkat lebih lama callback ini tidak dipanggil.
            boolean wasPopup = (view == popup);
            if (wasPopup) {
                popup = null;
                root.post(() -> destroyWebView(view));
            } else if (view == webView) {
                webView = null;
                root.post(() -> destroyWebView(view));
            } else {
                root.post(() -> destroyWebView(view));
            }
            if (!wasPopup && listener != null) {
                try {
                    listener.onRendererGone();
                } catch (Throwable ignored) {
                }
            }
            reportError("Proses render WebView berhenti. Ketuk Muat ulang"
                    + " atau buka ulang profil ini.");
            return true;
        }

        private boolean isDangerousScheme(String url) {
            if (url == null) {
                return false;
            }
            int colon = url.indexOf(':');
            if (colon <= 0) {
                return false;
            }
            String scheme = url.substring(0, colon).toLowerCase(java.util.Locale.ROOT);
            return scheme.equals("javascript") || scheme.equals("file")
                    || scheme.equals("data") || scheme.equals("content")
                    || scheme.equals("intent") || scheme.equals("blob");
        }
    }

    // ---------- WebChromeClient ----------

    /** View video layar penuh yang sedang tampil (custom view). */
    private volatile boolean blobReadCancelled;
    private final java.util.Set<WebView> documentStartFailed =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private View fullscreenVideoView;
    private WebChromeClient.CustomViewCallback fullscreenVideoCallback;

    /** True bila video layar penuh sedang tampil. */
    public boolean isFullscreenVideo() {
        return fullscreenVideoView != null;
    }

    /** Tutup video layar penuh (tombol Back). */
    public void hideFullscreenVideo() {
        if (fullscreenVideoCallback != null) {
            try {
                fullscreenVideoCallback.onCustomViewHidden();
            } catch (Throwable ignored) {
            }
        }
        removeFullscreenVideoView();
    }

    private void removeFullscreenVideoView() {
        if (fullscreenVideoView != null) {
            try {
                ViewGroup parent = (ViewGroup) fullscreenVideoView.getParent();
                if (parent != null) {
                    parent.removeView(fullscreenVideoView);
                }
            } catch (Throwable ignored) {
            }
            fullscreenVideoView = null;
        }
        fullscreenVideoCallback = null;
    }

    private final class EngineChromeClient extends WebChromeClient {

        private final boolean isPopup;

        EngineChromeClient(boolean isPopup) {
            this.isPopup = isPopup;
        }

        @Override
        public void onProgressChanged(WebView view, int newProgress) {
            super.onProgressChanged(view, newProgress);
            if (isPopup) {
                // Progres popup login bukan progres halaman utama;
                // jangan gerakkan progress bar / jeda sesi karenanya.
                return;
            }
            if (listener != null) {
                try {
                    listener.onProgress(newProgress);
                } catch (Throwable ignored) {
                }
            }
        }

        @Override
        public void onReceivedTitle(WebView view, String title) {
            super.onReceivedTitle(view, title);
            if (listener != null && !isPopup) {
                try {
                    listener.onTitle(title == null ? "" : title);
                } catch (Throwable ignored) {
                }
            }
        }

        @Override
        public void onPermissionRequest(PermissionRequest request) {
            // Kamera/MIDI selalu ditolak. Protected media (DRM)
            // diizinkan origin internal. Mikrofon origin internal
            // diteruskan ke koordinator untuk izin Android (dikte
            // suara muse.ai; screenshot user 1 Jan 2027).
            if (request == null) {
                return;
            }
            try {
                Uri origin = request.getOrigin();
                boolean internal = origin != null
                        && NavigationPolicy.isInternalMediaHost(origin.getHost());
                java.util.List<String> grant = new java.util.ArrayList<>();
                if (internal) {
                    for (String resource : request.getResources()) {
                        if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                                .equals(resource)) {
                            grant.add(resource);
                        }
                    }
                }
                boolean wantsMic = false;
                if (internal) {
                    for (String resource : request.getResources()) {
                        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE
                                .equals(resource)
                                || PermissionRequest.RESOURCE_VIDEO_CAPTURE
                                        .equals(resource)) {
                            wantsMic = true;
                        }
                    }
                }
                if (wantsMic && listener != null) {
                    if (!grant.isEmpty()) {
                        // Protected media digrant terpisah tidak bisa;
                        // satu request satu jawaban: serahkan semua
                        // ke koordinator.
                    }
                    listener.onMicPermission(request);
                    return;
                }
                if (grant.isEmpty()) {
                    request.deny();
                } else {
                    request.grant(grant.toArray(new String[0]));
                }
            } catch (Throwable t) {
                try {
                    request.deny();
                } catch (Throwable ignored) {
                }
            }
        }

        @Override
        public void onShowCustomView(View view,
                                     CustomViewCallback callback) {
            // Video layar penuh: tanpa ini pemutar HTML5 gagal masuk
            // fullscreen / tampil hitam di WebView.
            if (view == null) {
                if (callback != null) {
                    callback.onCustomViewHidden();
                }
                return;
            }
            removeFullscreenVideoView();
            fullscreenVideoView = view;
            fullscreenVideoCallback = callback;
            try {
                ViewGroup parent = (ViewGroup) view.getParent();
                if (parent != null) {
                    parent.removeView(view);
                }
            } catch (Throwable ignored) {
            }
            root.addView(view, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            view.bringToFront();
        }

        @Override
        public void onHideCustomView() {
            removeFullscreenVideoView();
        }

        @Override
        public void onGeolocationPermissionsShowPrompt(
                String origin, GeolocationPermissions.Callback callback) {
            if (callback != null) {
                callback.invoke(origin, false, false);
            }
        }

        @Override
        public boolean onShowFileChooser(WebView view,
                                         ValueCallback<Uri[]> filePathCallback,
                                         FileChooserParams fileChooserParams) {
            if (listener == null) {
                return false;
            }
            String[] acceptTypes = fileChooserParams == null
                    ? new String[0] : fileChooserParams.getAcceptTypes();
            boolean multiple = fileChooserParams != null
                    && fileChooserParams.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE;
            try {
                listener.onShowFileChooser(filePathCallback, acceptTypes, multiple);
                return true;
            } catch (Throwable t) {
                try {
                    filePathCallback.onReceiveValue(null);
                } catch (Throwable ignored) {
                }
                return true;
            }
        }

        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog,
                                      boolean isUserGesture, Message resultMsg) {
            if (destroyed || resultMsg == null
                    || !(resultMsg.obj instanceof WebView.WebViewTransport)) {
                return false;
            }
            closePopup();
            WebView child;
            try {
                child = buildWebView(true);
            } catch (Throwable t) {
                reportError("Popup tidak bisa dibuka: "
                        + t.getClass().getSimpleName());
                return false;
            }
            if (multiProfileSupported() && !lastBuildIsolated) {
                // Anak popup wajib profil + hardening yang sama; gagal
                // memasang profil berarti popup tidak dibuka sama sekali.
                destroyWebView(child);
                reportError("Popup login tidak dibuka karena profil terisolasi"
                        + " gagal dipasang.");
                return false;
            }
            popup = child;
            // Auto-konektor tautan luar: popup TIDAK ditampilkan
            // sebelum terbukti internal, jadi tautan luar tidak
            // pernah menyisakan blank page. Popup baru tampil di
            // onPageStarted internal; eksternal langsung ditutup
            // dan diteruskan ke konfirmasi buka di luar.
            child.setVisibility(View.INVISIBLE);
            root.addView(child, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            child.bringToFront();
            WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
            transport.setWebView(child);
            resultMsg.sendToTarget();
            final WebView opened = child;
            root.postDelayed(() -> {
                if (popup == opened) {
                    String u = null;
                    try {
                        u = opened.getUrl();
                    } catch (Throwable ignored) {
                    }
                    if (u == null || u.startsWith("about:blank")) {
                        closePopup();
                    }
                }
            }, 4000);
            return true;
        }

        @Override
        public void onCloseWindow(WebView view) {
            if (view == popup) {
                closePopup();
            }
        }
    }
}
