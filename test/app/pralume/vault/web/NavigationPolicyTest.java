package app.pralume.vault.web;

import app.pralume.vault.web.NavigationPolicy.Decision;

/**
 * Unit test polos tanpa JUnit: jalankan main(), gagal -> exit 1.
 * Mencetak "ALL TESTS PASS (n)" bila semua kasus lolos.
 */
public final class NavigationPolicyTest {

    private static int count = 0;
    private static int failures = 0;

    private NavigationPolicyTest() {
    }

    private static void check(String name, Object actual, Object expected) {
        count++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            failures++;
            System.out.println("FAIL " + name + ": expected=" + expected + " actual=" + actual);
        }
    }

    private static void decide(String name, String url, boolean meta, boolean mainFrame,
                               Decision expected) {
        check(name, NavigationPolicy.decide(url, meta, mainFrame), expected);
    }


    public static void main(String[] args) {
        // Skema aplikasi: konfirmasi buka di luar, subframe blokir.
        decide("tel", "tel:+628123456789", false, true, Decision.EXTERNAL_CONFIRM);
        decide("mailto", "mailto:halo@example.com", false, true, Decision.EXTERNAL_CONFIRM);
        decide("geo", "geo:-7.4,112.7", false, true, Decision.EXTERNAL_CONFIRM);
        decide("intent", "intent://scan#Intent;scheme=zxing;end", false, true, Decision.EXTERNAL_CONFIRM);
        decide("tel subframe", "tel:+628123456789", false, false, Decision.BLOCK);
        decide("blob subframe", "blob:https://muse.ai/abc", false, false, Decision.INTERNAL);
        decide("data subframe", "data:text/html,halo", false, false, Decision.INTERNAL);
        decide("blob main", "blob:https://muse.ai/abc", false, true, Decision.BLOCK);
        decide("javascript", "javascript:alert(1)", false, true, Decision.BLOCK);
        decide("file", "file:///etc/passwd", false, true, Decision.BLOCK);

        // Internal: muse.ai + subdomain + rantai login Meta.
        decide("muse.ai", "https://muse.ai/", false, true, Decision.INTERNAL);
        decide("subdomain muse", "https://app.muse.ai/chat", false, true, Decision.INTERNAL);
        decide("subdomain dalam muse", "https://a.b.muse.ai/x?y=1", false, true, Decision.INTERNAL);
        decide("auth.meta.com", "https://auth.meta.com/login", false, true, Decision.INTERNAL);
        decide("accounts.meta.com", "https://accounts.meta.com/", false, true, Decision.INTERNAL);
        decide("subframe internal", "https://muse.ai/embed", false, false, Decision.INTERNAL);
        decide("subframe auth", "https://auth.meta.com/frame", false, false, Decision.INTERNAL);

        // Host mirip TIDAK internal.
        decide("evil-muse.ai", "https://evil-muse.ai/", false, true, Decision.EXTERNAL_CONFIRM);
        decide("muse.ai.evil.com", "https://muse.ai.evil.com/", false, true, Decision.EXTERNAL_CONFIRM);
        decide("notmuse.ai", "https://notmuse.ai/", false, true, Decision.EXTERNAL_CONFIRM);
        decide("sub auth.meta.com bukan internal",
                "https://x.auth.meta.com/", false, true, Decision.EXTERNAL_CONFIRM);

        // Toggle login Meta mati/nyala.
        decide("facebook toggle mati", "https://www.facebook.com/login",
                false, true, Decision.EXTERNAL_CONFIRM);
        decide("instagram toggle mati", "https://www.instagram.com/",
                false, true, Decision.EXTERNAL_CONFIRM);
        decide("facebook.com toggle nyala", "https://facebook.com/",
                true, true, Decision.INTERNAL);
        decide("www.facebook toggle nyala", "https://www.facebook.com/login",
                true, true, Decision.INTERNAL);
        decide("m.facebook toggle nyala", "https://m.facebook.com/",
                true, true, Decision.INTERNAL);
        decide("instagram.com toggle nyala", "https://instagram.com/",
                true, true, Decision.INTERNAL);
        decide("www.instagram toggle nyala", "https://www.instagram.com/accounts/login/",
                true, true, Decision.INTERNAL);
        decide("subdomain facebook sembarang tetap luar",
                "https://graph.facebook.com/", true, true, Decision.EXTERNAL_CONFIRM);

        // Google TIDAK internal (fitur dihapus v2.6.1, tidak kompatibel
        // dengan WebView tertanam): konfirmasi buka di luar.
        decide("google login eksternal", "https://accounts.google.com/signin",
                false, true, Decision.EXTERNAL_CONFIRM);
        decide("gmail eksternal", "https://mail.google.com/mail/u/0/",
                false, true, Decision.EXTERNAL_CONFIRM);
        decide("youtube eksternal", "https://www.youtube.com/watch?v=x",
                false, true, Decision.EXTERNAL_CONFIRM);
        decide("google subframe https", "https://accounts.google.com/gsi/iframe",
                false, false, Decision.INTERNAL);

        // Eksternal: frame utama konfirmasi, subframe blokir.
        decide("eksternal main", "https://example.com/page", false, true, Decision.EXTERNAL_CONFIRM);
        decide("eksternal subframe https", "https://example.com/frame", false, false, Decision.INTERNAL);
        decide("http muse bukan internal", "http://muse.ai/", false, true, Decision.EXTERNAL_CONFIRM);
        decide("http eksternal main", "http://example.com/", false, true, Decision.EXTERNAL_CONFIRM);
        decide("http eksternal subframe", "http://example.com/f", false, false, Decision.BLOCK);

        // Skema berbahaya / lain selalu blokir.
        decide("javascript", "javascript:alert(1)", false, true, Decision.BLOCK);
        decide("file", "file:///etc/passwd", false, true, Decision.BLOCK);
        decide("data", "data:text/html;base64,SGVsbG8=", false, true, Decision.BLOCK);
        decide("intent", "intent://scan#Intent;scheme=zxing;end", false, true, Decision.EXTERNAL_CONFIRM);
        decide("blob", "blob:https://muse.ai/550e8400-e29b-41d4-a716-446655440000",
                false, true, Decision.BLOCK);
        decide("content", "content://com.example.provider/file", false, true, Decision.BLOCK);
        decide("ftp", "ftp://example.com/file", false, true, Decision.BLOCK);
        decide("tanpa skema", "muse.ai/chat", false, true, Decision.BLOCK);
        decide("about lain", "about:config", false, true, Decision.BLOCK);

        // Kredensial tertanam selalu blokir, termasuk trik host palsu.
        decide("userinfo muse", "https://user:pass@muse.ai/", false, true, Decision.BLOCK);
        decide("userinfo saja", "https://user@muse.ai/", false, true, Decision.BLOCK);
        decide("trik userinfo host jahat", "https://muse.ai@evil.example/",
                false, true, Decision.BLOCK);

        // Normalisasi host: huruf besar + titik akhir.
        decide("host kapital titik akhir", "HTTPS://MUSE.AI./", false, true, Decision.INTERNAL);
        decide("subdomain kapital", "https://App.Muse.AI/chat", false, true, Decision.INTERNAL);
        decide("port internal", "https://muse.ai:443/chat", false, true, Decision.INTERNAL);

        // about:blank dan masukan kosong/rusak.
        decide("about:blank", "about:blank", false, true, Decision.INTERNAL);
        decide("about:blank query", "about:blank?x=1", false, true, Decision.INTERNAL);
        decide("about:blank frag", "about:blank#x", false, false, Decision.INTERNAL);
        decide("ABOUT:BLANK", "ABOUT:BLANK", false, false, Decision.INTERNAL);
        decide("null", null, false, true, Decision.BLOCK);
        decide("kosong", "", false, true, Decision.BLOCK);
        decide("spasi", "   ", false, true, Decision.BLOCK);
        decide("https tanpa host", "https://", false, true, Decision.BLOCK);
        decide("url rusak", "https://exa mple.com/", false, true, Decision.BLOCK);

        // hostOf: host bersih ternormalisasi atau null.
        check("hostOf kapital titik akhir",
                NavigationPolicy.hostOf("https://WWW.Example.COM.:8443/path?q=secret"),
                "www.example.com");
        check("hostOf muse", NavigationPolicy.hostOf("https://app.muse.ai/chat"), "app.muse.ai");
        check("hostOf javascript null", NavigationPolicy.hostOf("javascript:alert(1)"), null);
        check("hostOf about null", NavigationPolicy.hostOf("about:blank"), null);
        check("hostOf null", NavigationPolicy.hostOf(null), null);
        check("hostOf kosong", NavigationPolicy.hostOf(""), null);

        if (failures > 0) {
            System.out.println(failures + " of " + count + " tests FAILED");
            System.exit(1);
        }
        System.out.println("ALL TESTS PASS (" + count + ")");
    }
}
