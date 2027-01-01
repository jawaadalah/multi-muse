package app.pralume.vault.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;

import app.pralume.vault.data.SettingsStore;
import app.pralume.vault.security.DeviceInfo;

/**
 * Layar keamanan & status perangkat: kartu status (tier, Android, WebView,
 * multi-profil), tiga sakelar, pemilih bahasa 6, log domain, kartu batas
 * perlindungan yang jujur, dan disclaimer Meta.
 */
public final class SecurityView {

    public interface Callback {
        void onToggleAppLock(boolean v);

        void onToggleMeta(boolean v);

        void onToggleBlockWebRtc(boolean v);

        void onToggleMicCamera(boolean v);

        void onToggleWebTool(String tool, boolean v);


        void onToggleDomainLog(boolean v);

        void onClearDomainLog();

        void onBack();

        void onLanguageChanged();

        void onThemeChanged(String themeId);

        void onBatteryModeChanged(String mode);

        void onToggleAutoOpenLast(boolean v);

        void onToggleRestoreLastPage(boolean v);

        void onTextZoomChanged(int percent);

        void onCopyDiagnostics();

        void onShowChangelog();

        void onCopyCrashReport();

        void onOpenHistory();
    }

    private SecurityView() {
    }

    public static View build(Context ctx, DeviceInfo.Info info,
                             SettingsStore settings, String diagnostics,
                             String activeProfileLabel, int activeTextZoom,
                             Callback cb) {
        LinearLayout col = Theme.column(ctx);

        Button back = Theme.button(ctx, "‹ " + Lang.t(ctx, "Kembali"), false);
        back.setOnClickListener(v -> {
            if (cb != null) {
                cb.onBack();
            }
        });
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Theme.dp(ctx, 56));
        backLp.bottomMargin = Theme.dp(ctx, 16);
        col.addView(back, backLp);

        col.addView(Theme.text(ctx, Lang.t(ctx, "Settings"),
                26, Theme.TEXT, true), Theme.matchWrap(ctx, 4));
        col.addView(Theme.text(ctx,
                        Lang.t(ctx, "Status perangkat dan pengaturan perlindungan."),
                        14, Theme.MUTED, false),
                Theme.matchWrap(ctx, 16));

        col.addView(statusCard(ctx, info), Theme.matchWrap(ctx, 16));
        col.addView(settingsCard(ctx, settings, cb), Theme.matchWrap(ctx, 16));
        col.addView(batteryCard(ctx, settings, cb), Theme.matchWrap(ctx, 16));
        col.addView(textZoomCard(ctx, activeProfileLabel, activeTextZoom, cb),
                Theme.matchWrap(ctx, 16));
        col.addView(languageCard(ctx, cb), Theme.matchWrap(ctx, 16));
        col.addView(themeCard(ctx, cb), Theme.matchWrap(ctx, 16));
        col.addView(logsCard(ctx, cb), Theme.matchWrap(ctx, 16));
        col.addView(domainLogCard(ctx, settings, cb), Theme.matchWrap(ctx, 16));
        col.addView(diagnosticsCard(ctx, diagnostics, cb), Theme.matchWrap(ctx, 16));
        col.addView(limitsCard(ctx), Theme.matchWrap(ctx, 0));

        TextView disclaimer = Theme.text(ctx,
                Lang.t(ctx, "Bukan aplikasi resmi Meta dan tidak berafiliasi dengan Meta."),
                12, Theme.MUTED, false);
        disclaimer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams discLp = Theme.matchWrap(ctx, 0);
        discLp.topMargin = Theme.dp(ctx, 24);
        col.addView(disclaimer, discLp);

        return Theme.scroll(ctx, col);
    }

    private static View statusCard(Context ctx, DeviceInfo.Info info) {
        LinearLayout card = Theme.card(ctx);
        card.addView(Theme.text(ctx, Lang.t(ctx, "Status perangkat"),
                18, Theme.TEXT, true), Theme.matchWrap(ctx, 10));

        String unknown = Lang.t(ctx, "Tidak diketahui");
        String tier = info != null && info.tier != null && !info.tier.isEmpty()
                ? info.tier : "-";
        String android = unknown;
        if (info != null) {
            String version = info.androidVersion != null && !info.androidVersion.isEmpty()
                    ? info.androidVersion : unknown;
            android = info.api > 0 ? version + " (API " + info.api + ")" : version;
        }
        String webView = unknown;
        if (info != null && info.webViewPackage != null && !info.webViewPackage.isEmpty()) {
            webView = info.webViewPackage;
            if (info.webViewVersion != null && !info.webViewVersion.isEmpty()) {
                webView += "\n" + info.webViewVersion;
            }
        }
        boolean multi = info != null && info.multiProfile;

        card.addView(statusRow(ctx, Lang.t(ctx, "Tingkat kompatibilitas"),
                tier, Theme.ACCENT), Theme.matchWrap(ctx, 8));
        card.addView(statusRow(ctx, Lang.t(ctx, "Versi Android"),
                android, Theme.TEXT), Theme.matchWrap(ctx, 8));
        card.addView(statusRow(ctx, Lang.t(ctx, "WebView"),
                webView, Theme.TEXT), Theme.matchWrap(ctx, 8));
        card.addView(statusRow(ctx, Lang.t(ctx, "Multi-profil"),
                Lang.t(ctx, multi ? "Didukung" : "Tidak didukung"),
                multi ? Theme.SUCCESS : Theme.DANGER), Theme.matchWrap(ctx, 0));
        return card;
    }

    private static View statusRow(Context ctx, String label, String value, int valueColor) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Theme.dp(ctx, 48));
        row.addView(Theme.text(ctx, label, 14, Theme.MUTED, false),
                new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView valueText = Theme.text(ctx, value, 15, valueColor, true);
        valueText.setGravity(Gravity.END);
        row.addView(valueText, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f));
        return row;
    }

    private static View settingsCard(Context ctx, SettingsStore settings, Callback cb) {
        LinearLayout card = Theme.card(ctx);
        card.addView(Theme.text(ctx, Lang.t(ctx, "Pengaturan"),
                18, Theme.TEXT, true), Theme.matchWrap(ctx, 6));

        boolean appLock = settings == null || settings.appLockEnabled();
        boolean meta = settings != null && settings.metaLoginAllowed();
        boolean domainLog = settings != null && settings.domainLogEnabled();

        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Kunci aplikasi"),
                Lang.t(ctx, "Biometrik / kredensial perangkat saat membuka aplikasi"),
                appLock,
                (buttonView, isChecked) -> {
                    if (cb != null) {
                        cb.onToggleAppLock(isChecked);
                    }
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Izin login Meta"),
                Lang.t(ctx, "Izinkan facebook.com & instagram.com di dalam profil"),
                meta,
                (buttonView, isChecked) -> {
                    if (cb != null) {
                        cb.onToggleMeta(isChecked);
                    }
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Blokir WebRTC"),
                Lang.t(ctx, "IP lokal WiFi/HP tidak bocor ke halaman; "
                        + "panggilan suara/video di halaman web tidak jalan"),
                settings == null || settings.blockWebRtc(),
                (buttonView, isChecked) -> {
                    if (cb != null) {
                        cb.onToggleBlockWebRtc(isChecked);
                    }
                });
        card.addView(Theme.divider(ctx));
        boolean micAllowed = ctx.checkSelfPermission(
                android.Manifest.permission.RECORD_AUDIO)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Izinkan mikrofon & kamera"),
                Lang.t(ctx, "Dikte suara dan kamera muse.ai; "
                        + "hanya untuk halaman muse.ai"),
                micAllowed,
                (buttonView, isChecked) -> {
                    if (cb != null) {
                        cb.onToggleMicCamera(isChecked);
                    }
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Mode desktop"),
                Lang.t(ctx, "Tampilan situs versi komputer"),
                settings != null && settings.toolDesktopMode(),
                (buttonView, isChecked) -> {
                    if (cb != null) cb.onToggleWebTool("desktop", isChecked);
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "JavaScript"),
                Lang.t(ctx, "Matikan untuk halaman ringan tanpa skrip"),
                settings == null || settings.toolJavaScript(),
                (buttonView, isChecked) -> {
                    if (cb != null) cb.onToggleWebTool("js", isChecked);
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Muat gambar"),
                Lang.t(ctx, "Matikan untuk hemat data dan lebih cepat"),
                settings == null || settings.toolImages(),
                (buttonView, isChecked) -> {
                    if (cb != null) cb.onToggleWebTool("images", isChecked);
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Mode gelap paksa"),
                Lang.t(ctx, "Paksa halaman terang menjadi gelap"),
                settings != null && settings.toolForceDark(),
                (buttonView, isChecked) -> {
                    if (cb != null) cb.onToggleWebTool("dark", isChecked);
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Cookie pihak ketiga"),
                Lang.t(ctx, "Dibutuhkan ruang muse.ai; matikan untuk privasi"),
                settings == null || settings.toolCookieThird(),
                (buttonView, isChecked) -> {
                    if (cb != null) cb.onToggleWebTool("cookie3", isChecked);
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Putar media otomatis"),
                Lang.t(ctx, "Video dan audio langsung berputar"),
                settings == null || settings.toolAutoplay(),
                (buttonView, isChecked) -> {
                    if (cb != null) cb.onToggleWebTool("autoplay", isChecked);
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Hemat data"),
                Lang.t(ctx, "Utamakan cache, jaringan seperlunya"),
                settings != null && settings.toolDataSaver(),
                (buttonView, isChecked) -> {
                    if (cb != null) cb.onToggleWebTool("datasaver", isChecked);
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Blokir popup"),
                Lang.t(ctx, "Jendela baru dari halaman ditolak"),
                settings != null && settings.toolBlockPopup(),
                (buttonView, isChecked) -> {
                    if (cb != null) cb.onToggleWebTool("popup", isChecked);
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Catat domain"),
                Lang.t(ctx, "Hanya nama host, maks 200, untuk membuktikan rantai login"),
                domainLog,
                (buttonView, isChecked) -> {
                    if (cb != null) {
                        cb.onToggleDomainLog(isChecked);
                    }
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Buka profil terakhir otomatis"),
                Lang.t(ctx, "Saat aplikasi dibuka"),
                settings != null && settings.autoOpenLast(),
                (buttonView, isChecked) -> {
                    if (cb != null) {
                        cb.onToggleAutoOpenLast(isChecked);
                    }
                });
        card.addView(Theme.divider(ctx));
        Theme.addSwitchRow(ctx, card,
                Lang.t(ctx, "Pulihkan halaman terakhir"),
                Lang.t(ctx, "Hanya path muse.ai, tanpa query atau token"),
                settings == null || settings.restoreLastPage(),
                (buttonView, isChecked) -> {
                    if (cb != null) {
                        cb.onToggleRestoreLastPage(isChecked);
                    }
                });
        return card;
    }

    private static View batteryCard(Context ctx, SettingsStore settings, Callback cb) {
        LinearLayout card = Theme.card(ctx);
        card.addView(Theme.text(ctx, Lang.t(ctx, "Mode baterai"),
                18, Theme.TEXT, true), Theme.matchWrap(ctx, 12));
        String active = settings == null ? "seimbang" : settings.batteryMode();
        String[][] modes = {
                {"irit", "Irit"}, {"seimbang", "Seimbang"}, {"performa", "Performa"}};
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < modes.length; i++) {
            final String mode = modes[i][0];
            boolean isActive = mode.equals(active);
            Button chip = Theme.button(ctx,
                    (isActive ? "● " : "") + Lang.t(ctx, modes[i][1]), isActive);
            chip.setSelected(isActive);
            chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
            chip.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 8),
                    Theme.dp(ctx, 6), Theme.dp(ctx, 8));
            chip.setOnClickListener(v -> {
                if (cb != null) {
                    cb.onBatteryModeChanged(mode);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, Theme.dp(ctx, 56), 1f);
            if (i > 0) {
                lp.leftMargin = Theme.dp(ctx, 8);
            }
            row.addView(chip, lp);
        }
        card.addView(row, Theme.matchWrap(ctx, 0));
        return card;
    }

    private static View textZoomCard(Context ctx, String activeProfileLabel,
                                     int activeTextZoom, Callback cb) {
        LinearLayout card = Theme.card(ctx);
        card.addView(Theme.text(ctx, Lang.t(ctx, "Zoom teks profil aktif"),
                18, Theme.TEXT, true), Theme.matchWrap(ctx, 4));
        card.addView(Theme.text(ctx,
                activeProfileLabel == null || activeProfileLabel.isEmpty()
                        ? Lang.t(ctx, "Pilih profil dulu.")
                        : activeProfileLabel,
                13, Theme.MUTED, false), Theme.matchWrap(ctx, 12));
        int[] zooms = {90, 100, 110, 125, 150};
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < zooms.length; i++) {
            final int zoom = zooms[i];
            boolean isActive = zoom == activeTextZoom;
            Button chip = Theme.button(ctx,
                    (isActive ? "● " : "") + zoom + "%", isActive);
            chip.setSelected(isActive);
            chip.setEnabled(activeProfileLabel != null
                    && !activeProfileLabel.isEmpty());
            chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
            chip.setPadding(Theme.dp(ctx, 4), Theme.dp(ctx, 8),
                    Theme.dp(ctx, 4), Theme.dp(ctx, 8));
            chip.setOnClickListener(v -> {
                if (cb != null) {
                    cb.onTextZoomChanged(zoom);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, Theme.dp(ctx, 56), 1f);
            if (i > 0) {
                lp.leftMargin = Theme.dp(ctx, 6);
            }
            row.addView(chip, lp);
        }
        card.addView(row, Theme.matchWrap(ctx, 0));
        return card;
    }

    /** Fitur Logs: riwayat halaman profil aktif (log domain di kartu bawah). */
    private static View logsCard(Context ctx, Callback cb) {
        LinearLayout card = Theme.card(ctx);
        card.addView(Theme.text(ctx, Lang.t(ctx, "Logs"),
                18, Theme.TEXT, true), Theme.matchWrap(ctx, 4));
        card.addView(Theme.text(ctx,
                Lang.t(ctx, "Riwayat halaman dan catatan domain profil aktif."),
                13, Theme.MUTED, false), Theme.matchWrap(ctx, 12));
        Button history = Theme.button(ctx,
                Lang.t(ctx, "Riwayat profil aktif"), false);
        history.setOnClickListener(v -> {
            if (cb != null) {
                cb.onOpenHistory();
            }
        });
        card.addView(history, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 56)));
        return card;
    }

    private static View diagnosticsCard(Context ctx, String diagnostics, Callback cb) {
        LinearLayout card = Theme.card(ctx);
        card.addView(Theme.text(ctx, Lang.t(ctx, "Tentang & diagnostik"),
                18, Theme.TEXT, true), Theme.matchWrap(ctx, 10));
        TextView body = Theme.text(ctx,
                diagnostics == null ? "" : diagnostics, 13, Theme.MUTED, false);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextIsSelectable(true);
        body.setLineSpacing(0f, 1.35f);
        card.addView(body, Theme.matchWrap(ctx, 12));
        Button copy = Theme.button(ctx,
                Lang.t(ctx, "Salin laporan diagnostik"), true);
        copy.setOnClickListener(v -> {
            if (cb != null) {
                cb.onCopyDiagnostics();
            }
        });
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 56));
        copyLp.bottomMargin = Theme.dp(ctx, 10);
        card.addView(copy, copyLp);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button changelog = Theme.button(ctx, Lang.t(ctx, "Catatan rilis"), false);
        changelog.setOnClickListener(v -> {
            if (cb != null) {
                cb.onShowChangelog();
            }
        });
        row.addView(changelog, new LinearLayout.LayoutParams(
                0, Theme.dp(ctx, 56), 1f));
        View gap = new View(ctx);
        row.addView(gap, new LinearLayout.LayoutParams(
                Theme.dp(ctx, 10), Theme.dp(ctx, 56)));
        Button crash = Theme.button(ctx, Lang.t(ctx, "Salin laporan crash"), false);
        crash.setOnClickListener(v -> {
            if (cb != null) {
                cb.onCopyCrashReport();
            }
        });
        row.addView(crash, new LinearLayout.LayoutParams(
                0, Theme.dp(ctx, 56), 1.15f));
        card.addView(row, Theme.matchWrap(ctx, 0));
        return card;
    }

    private static View languageCard(Context ctx, Callback cb) {
        LinearLayout card = Theme.card(ctx);
        card.addView(Theme.text(ctx, Lang.t(ctx, "Bahasa"),
                18, Theme.TEXT, true), Theme.matchWrap(ctx, 12));

        String active = Lang.code(ctx);
        int perRow = 3;
        for (int start = 0; start < Lang.CODES.length; start += perRow) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = start; i < Math.min(start + perRow, Lang.CODES.length); i++) {
                final String code = Lang.CODES[i];
                boolean isActive = code.equals(active);
                Button chip = Theme.button(ctx,
                        (isActive ? "● " : "") + Lang.NAMES[i], isActive);
                chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
                chip.setSelected(isActive);
                chip.setContentDescription(Lang.NAMES[i]);
                chip.setPadding(Theme.dp(ctx, 6), Theme.dp(ctx, 8),
                        Theme.dp(ctx, 6), Theme.dp(ctx, 8));
                chip.setOnClickListener(v -> {
                    Lang.setCode(ctx, code);
                    if (cb != null) {
                        cb.onLanguageChanged();
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, Theme.dp(ctx, 56), 1f);
                if (i > start) {
                    lp.leftMargin = Theme.dp(ctx, 8);
                }
                row.addView(chip, lp);
            }
            boolean lastRow = start + perRow >= Lang.CODES.length;
            card.addView(row, Theme.matchWrap(ctx, lastRow ? 0 : 8));
        }
        return card;
    }

    /** Pilihan tema: lima varian warna, pratinjau titik warna tiap palet. */
    private static View themeCard(Context ctx, Callback cb) {
        LinearLayout card = Theme.card(ctx);
        card.addView(Theme.text(ctx, Lang.t(ctx, "Tema"),
                18, Theme.TEXT, true), Theme.matchWrap(ctx, 4));
        card.addView(Theme.text(ctx,
                        Lang.t(ctx, "Pilih tema warna aplikasi. Biru adalah warna bawaan."),
                        13, Theme.MUTED, false),
                Theme.matchWrap(ctx, 12));

        String activeId = Theme.currentPalette().id;
        for (Theme.Palette palette : Theme.PALETTES) {
            boolean isActive = palette.id.equals(activeId);
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Theme.dp(ctx, 56));
            row.setPadding(Theme.dp(ctx, 14), Theme.dp(ctx, 10),
                    Theme.dp(ctx, 14), Theme.dp(ctx, 10));
            row.setBackground(Theme.clickableEdge(ctx,
                    isActive ? Theme.SURFACE_UP : Theme.SURFACE, 16,
                    isActive ? Theme.ACCENT : Theme.LINE));
            Theme.applyTouchPress(row);

            // Pratinjau: titik latar, aksen, dan permukaan palet ini.
            int[] dots = {palette.bg, palette.accent, palette.surfaceUp};
            for (int dotColor : dots) {
                View dot = new View(ctx);
                android.graphics.drawable.GradientDrawable circle =
                        new android.graphics.drawable.GradientDrawable();
                circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                circle.setColor(dotColor);
                circle.setStroke(Math.max(1, Theme.dp(ctx, 1)), Theme.LINE);
                dot.setBackground(circle);
                LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(
                        Theme.dp(ctx, 22), Theme.dp(ctx, 22));
                dotLp.rightMargin = Theme.dp(ctx, 6);
                row.addView(dot, dotLp);
            }

            TextView name = Theme.text(ctx,
                    (isActive ? "\u25cf " : "") + Lang.t(ctx, palette.name),
                    16, isActive ? Theme.ACCENT : Theme.TEXT, isActive);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            nameLp.leftMargin = Theme.dp(ctx, 8);
            row.addView(name, nameLp);

            row.setSelected(isActive);
            row.setContentDescription(Lang.t(ctx, palette.name));
            final String themeId = palette.id;
            row.setOnClickListener(v -> {
                if (cb != null) {
                    cb.onThemeChanged(themeId);
                }
            });
            card.addView(row, Theme.matchWrap(ctx, 8));
        }
        return card;
    }

    private static View domainLogCard(Context ctx, SettingsStore settings, Callback cb) {
        LinearLayout card = Theme.card(ctx);
        card.addView(Theme.text(ctx, Lang.t(ctx, "Log domain"),
                18, Theme.TEXT, true), Theme.matchWrap(ctx, 6));
        card.addView(Theme.text(ctx,
                        Lang.t(ctx, "Hanya nama host yang dicatat, tanpa URL lengkap atau isi halaman."),
                        13, Theme.MUTED, false),
                Theme.matchWrap(ctx, 12));

        List<String> hosts = settings != null ? settings.domainLog() : null;
        if (hosts == null) {
            hosts = Collections.emptyList();
        }
        if (hosts.isEmpty()) {
            card.addView(Theme.text(ctx, Lang.t(ctx, "Belum ada log domain."),
                    14, Theme.MUTED, false), Theme.matchWrap(ctx, 12));
        } else {
            StringBuilder sb = new StringBuilder();
            for (String host : hosts) {
                if (host == null || host.isEmpty()) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(host);
            }
            TextView hostsText = Theme.text(ctx, sb.toString(), 13, Theme.TEXT, false);
            hostsText.setTypeface(Typeface.MONOSPACE);
            hostsText.setTextIsSelectable(true);
            hostsText.setLineSpacing(0f, 1.35f);
            LinearLayout.LayoutParams hostsLp = Theme.matchWrap(ctx, 12);
            card.addView(hostsText, hostsLp);
        }

        Button clear = Theme.dangerButton(ctx, Lang.t(ctx, "Bersihkan log"));
        clear.setEnabled(!hosts.isEmpty());
        clear.setOnClickListener(v -> {
            if (cb != null) {
                cb.onClearDomainLog();
            }
        });
        card.addView(clear, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 56)));
        return card;
    }

    private static View limitsCard(Context ctx) {
        LinearLayout card = Theme.card(ctx);
        card.addView(Theme.text(ctx, Lang.t(ctx, "Batas perlindungan"),
                18, Theme.TEXT, true), Theme.matchWrap(ctx, 10));
        String[] lines = {
                "Kunci aplikasi adalah gerbang akses, bukan enkripsi atas cookie atau data WebView.",
                "Aplikasi tidak menyimpan kata sandi, cookie, token, atau OTP; sesi hidup di profil WebView masing-masing.",
                "Tanpa proxy, spoofing lokasi, atau penyamaran User-Agent. Alamat IP dan lokasi jaringan tetap apa adanya.",
                "Unduhan memakai cookie sesi profil ini hanya saat mengunduh (tidak disimpan atau ditampilkan aplikasi); salinan ke Download/Privat Muse hanya saat kamu menekan Simpan ke HP.",
                "Tidak ada notifikasi push seperti aplikasi resmi.",
        };
        for (int i = 0; i < lines.length; i++) {
            TextView line = Theme.text(ctx, "•  " + Lang.t(ctx, lines[i]),
                    14, Theme.MUTED, false);
            card.addView(line, Theme.matchWrap(ctx, i == lines.length - 1 ? 0 : 10));
        }
        return card;
    }
}
