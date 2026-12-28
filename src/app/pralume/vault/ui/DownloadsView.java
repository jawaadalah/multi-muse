package app.pralume.vault.ui;

import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import app.pralume.vault.data.Profile;
import app.pralume.vault.data.ProfileRepository;

/**
 * Download manager satu profil: unduhan berjalan dengan progres, total
 * penyimpanan, daftar berkas urut terbaru, tombol Buka/Bagikan/Hapus.
 */
public final class DownloadsView {

    public interface Callback {
        void onBack();

        void onOpenFile(File f);

        void onShareFile(File f);

        void onSaveToPhone(File f);

        void onDeleteFile(File f);

        void onCancelDownload(String key);
    }

    /** Satu unduhan yang sedang berjalan di profil ini. */
    public static final class ActiveDownload {
        public final String key;
        public final String fileName;
        public final long downloaded;
        public final long total;
        public final long speedBps;

        public ActiveDownload(String key, String fileName, long downloaded,
                              long total, long speedBps) {
            this.key = key;
            this.fileName = fileName;
            this.downloaded = downloaded;
            this.total = total;
            this.speedBps = speedBps;
        }
    }

    private DownloadsView() {
    }

    public static View build(Context ctx, Profile profile,
                             List<ActiveDownload> active, Callback cb) {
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

        col.addView(Theme.text(ctx, Lang.t(ctx, "Unduhan"), 26, Theme.TEXT, true),
                Theme.matchWrap(ctx, 4));
        String subtitle = profile != null
                ? profile.label + "  ·  " + profile.code()
                : Lang.t(ctx, "Pilih profil dulu.");
        col.addView(Theme.text(ctx, subtitle, 14, Theme.MUTED, false),
                Theme.matchWrap(ctx, 4));
        col.addView(Theme.text(ctx, Lang.t(ctx,
                        "Hasil unduhan tetap di sini; tekan Simpan ke HP untuk menyalinnya ke folder Download/Privat Muse."),
                13, Theme.MUTED, false), Theme.matchWrap(ctx, 16));

        List<File> files = listDownloads(ctx, profile);
        long totalBytes = 0;
        for (File f : files) {
            totalBytes += Math.max(0, f.length());
        }
        LinearLayout summary = Theme.card(ctx);
        summary.addView(Theme.text(ctx,
                Lang.t(ctx, "Total unduhan profil ini"), 13, Theme.MUTED, true),
                Theme.matchWrap(ctx, 2));
        summary.addView(Theme.text(ctx,
                formatSize(totalBytes) + "  ·  " + files.size() + " "
                        + Lang.t(ctx, "Unduhan").toLowerCase(java.util.Locale.ROOT),
                18, Theme.TEXT, true), Theme.matchWrap(ctx, 0));
        col.addView(summary, Theme.matchWrap(ctx, 12));

        if (active != null && !active.isEmpty()) {
            col.addView(Theme.text(ctx, Lang.t(ctx, "Sedang diunduh"),
                    13, Theme.MUTED, true), Theme.matchWrap(ctx, 8));
            for (ActiveDownload item : active) {
                if (item != null) {
                    col.addView(activeCard(ctx, item, cb),
                            Theme.matchWrap(ctx, 12));
                }
            }
        }

        if (files.isEmpty() && (active == null || active.isEmpty())) {
            LinearLayout empty = Theme.card(ctx);
            String message = profile != null
                    ? Lang.t(ctx, "Belum ada unduhan di profil ini.")
                    : Lang.t(ctx, "Pilih profil dulu.");
            TextView emptyText = Theme.text(ctx, message, 15, Theme.MUTED, false);
            emptyText.setGravity(android.view.Gravity.CENTER);
            empty.addView(emptyText, Theme.matchWrap(ctx, 0));
            col.addView(empty, Theme.matchWrap(ctx, 0));
        } else {
            for (File f : files) {
                col.addView(fileCard(ctx, f, cb), Theme.matchWrap(ctx, 12));
            }
        }

        return Theme.scroll(ctx, col);
    }

    private static List<File> listDownloads(Context ctx, Profile profile) {
        if (profile == null || profile.id == null) {
            return Collections.emptyList();
        }
        File dir;
        try {
            dir = ProfileRepository.downloadsDir(ctx, profile.id);
        } catch (RuntimeException e) {
            return Collections.emptyList();
        }
        if (dir == null || !dir.isDirectory()) {
            return Collections.emptyList();
        }
        File[] entries = dir.listFiles();
        if (entries == null) {
            return Collections.emptyList();
        }
        List<File> files = new ArrayList<>();
        for (File entry : entries) {
            // Berkas .part adalah unduhan yang sedang berjalan / terputus,
            // bukan unduhan selesai: jangan tampilkan sebagai hasil.
            if (entry != null && entry.isFile()
                    && !entry.getName().endsWith(".part")) {
                files.add(entry);
            }
        }
        Collections.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return files;
    }

    private static View activeCard(Context ctx, ActiveDownload item,
                                   Callback cb) {
        LinearLayout card = Theme.card(ctx);
        card.addView(Theme.text(ctx,
                item.fileName == null ? Lang.t(ctx, "Unduhan") : item.fileName,
                16, Theme.TEXT, true), Theme.matchWrap(ctx, 6));
        ProgressBar bar = new ProgressBar(ctx, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        if (item.total > 0) {
            int percent = (int) Math.min(100,
                    item.downloaded * 100 / item.total);
            bar.setIndeterminate(false);
            bar.setProgress(percent);
            card.addView(bar, Theme.matchWrap(ctx, 6));
            card.addView(Theme.text(ctx,
                    percent + "%  ·  " + formatSize(item.downloaded)
                            + " / " + formatSize(item.total)
                            + speedEtaText(ctx, item),
                    13, Theme.MUTED, false), Theme.matchWrap(ctx, 8));
        } else {
            bar.setIndeterminate(true);
            card.addView(bar, Theme.matchWrap(ctx, 6));
            card.addView(Theme.text(ctx,
                    formatSize(item.downloaded) + speedEtaText(ctx, item),
                    13, Theme.MUTED, false), Theme.matchWrap(ctx, 8));
        }
        Button cancel = Theme.dangerButton(ctx, Lang.t(ctx, "Batal"));
        cancel.setOnClickListener(v -> {
            if (cb != null) {
                cb.onCancelDownload(item.key);
            }
        });
        card.addView(cancel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 48)));
        if (bar.getProgressDrawable() != null) {
            bar.getProgressDrawable().setColorFilter(
                    Theme.ACCENT, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        return card;
    }

    private static View fileCard(Context ctx, File f, Callback cb) {
        LinearLayout card = Theme.card(ctx);
        TextView name = Theme.text(ctx, f.getName(), 16, Theme.TEXT, true);
        name.setTextIsSelectable(true);
        card.addView(name, Theme.matchWrap(ctx, 4));

        String meta = typeLabel(ctx, f.getName()) + "  ·  "
                + formatSize(f.length()) + "  ·  "
                + formatDate(ctx, f.lastModified());
        card.addView(Theme.text(ctx, meta, 13, Theme.MUTED, false),
                Theme.matchWrap(ctx, 14));

        LinearLayout actions = new LinearLayout(ctx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button open = Theme.button(ctx, Lang.t(ctx, "Buka"), true);
        open.setOnClickListener(v -> {
            if (cb != null) {
                cb.onOpenFile(f);
            }
        });
        actions.addView(open, new LinearLayout.LayoutParams(
                0, Theme.dp(ctx, 56), 1f));
        View gap = new View(ctx);
        actions.addView(gap, new LinearLayout.LayoutParams(
                Theme.dp(ctx, 8), Theme.dp(ctx, 56)));
        Button share = Theme.button(ctx, Lang.t(ctx, "Bagikan"), false);
        share.setOnClickListener(v -> {
            if (cb != null) {
                cb.onShareFile(f);
            }
        });
        actions.addView(share, new LinearLayout.LayoutParams(
                0, Theme.dp(ctx, 56), 1.1f));
        View gap2 = new View(ctx);
        actions.addView(gap2, new LinearLayout.LayoutParams(
                Theme.dp(ctx, 8), Theme.dp(ctx, 56)));
        Button delete = Theme.dangerButton(ctx, Lang.t(ctx, "Hapus"));
        delete.setOnClickListener(v -> {
            if (cb != null) {
                cb.onDeleteFile(f);
            }
        });
        actions.addView(delete, new LinearLayout.LayoutParams(
                0, Theme.dp(ctx, 56), 1f));
        card.addView(actions, Theme.matchWrap(ctx, 8));
        Button save = Theme.button(ctx, Lang.t(ctx, "Simpan ke HP"), false);
        save.setOnClickListener(v -> {
            if (cb != null) {
                cb.onSaveToPhone(f);
            }
        });
        card.addView(save, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 56)));
        return card;
    }

    private static String typeLabel(Context ctx, String name) {
        if (name != null) {
            int dot = name.lastIndexOf('.');
            if (dot > 0 && dot < name.length() - 1) {
                String ext = name.substring(dot + 1);
                if (ext.length() <= 12) {
                    return ext.toUpperCase(Locale.ROOT);
                }
            }
        }
        return Lang.t(ctx, "Berkas");
    }

    private static String speedEtaText(Context ctx, ActiveDownload item) {
        if (item.speedBps <= 0) {
            return "";
        }
        String text = "  ·  " + formatSize(item.speedBps) + "/s";
        if (item.total > item.downloaded) {
            long seconds = Math.max(1,
                    (item.total - item.downloaded + item.speedBps - 1)
                            / item.speedBps);
            text += "  ·  " + Lang.t(ctx, "sisa") + " ±"
                    + (seconds < 60 ? seconds + " dtk"
                    : ((seconds + 59) / 60) + " mnt");
        }
        return text;
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return trimOneDecimal(kb) + " KB";
        }
        double mb = kb / 1024.0;
        if (mb < 1024) {
            return trimOneDecimal(mb) + " MB";
        }
        return trimOneDecimal(mb / 1024.0) + " GB";
    }

    private static String trimOneDecimal(double value) {
        String s = String.format(Locale.US, "%.1f", value);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    private static String formatDate(Context ctx, long millis) {
        Locale locale = Locale.forLanguageTag(Lang.code(ctx));
        SimpleDateFormat format = new SimpleDateFormat("d MMM yyyy, HH:mm", locale);
        return format.format(new Date(millis));
    }
}
