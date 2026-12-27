package app.pralume.vault.ui;

import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;

/** Riwayat halaman sesi profil aktif (hanya di memori sesi). */
public final class HistoryView {

    public interface Callback {
        void onBack();

        void onOpenUrl(String url);

        void onClear();
    }

    private HistoryView() {
    }

    public static View build(Context ctx, String profileLabel,
                             List<String[]> entries, Callback cb) {
        List<String[]> list = entries == null
                ? Collections.<String[]>emptyList() : entries;
        LinearLayout col = Theme.column(ctx);

        Button back = Theme.button(ctx, "‹ " + Lang.t(ctx, "Kembali"), false);
        back.setOnClickListener(v -> {
            if (cb != null) cb.onBack();
        });
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Theme.dp(ctx, 56));
        backLp.bottomMargin = Theme.dp(ctx, 16);
        col.addView(back, backLp);

        col.addView(Theme.text(ctx, Lang.t(ctx, "Riwayat"), 26, Theme.TEXT, true),
                Theme.matchWrap(ctx, 4));
        col.addView(Theme.text(ctx,
                profileLabel == null ? "" : profileLabel,
                14, Theme.MUTED, false), Theme.matchWrap(ctx, 16));

        if (list.isEmpty()) {
            LinearLayout empty = Theme.card(ctx);
            TextView emptyText = Theme.text(ctx,
                    Lang.t(ctx, "Belum ada riwayat di sesi ini."),
                    15, Theme.MUTED, false);
            emptyText.setGravity(android.view.Gravity.CENTER);
            empty.addView(emptyText, Theme.matchWrap(ctx, 0));
            col.addView(empty, Theme.matchWrap(ctx, 16));
        } else {
            // Terbaru di atas.
            for (int i = list.size() - 1; i >= 0; i--) {
                String[] entry = list.get(i);
                if (entry == null || entry.length < 2 || entry[1] == null) {
                    continue;
                }
                final String url = entry[1];
                LinearLayout card = Theme.card(ctx);
                card.setBackground(Theme.clickableEdge(ctx, Theme.SURFACE, 24,
                        Theme.LINE));
                Theme.applyTouchPress(card);
                card.addView(Theme.text(ctx, entry[0], 15, Theme.TEXT, true),
                        Theme.matchWrap(ctx, 4));
                // Tampil host+path saja: query bisa memuat token.
                String shownUrl = url;
                int q = shownUrl.indexOf('?');
                if (q >= 0) {
                    shownUrl = shownUrl.substring(0, q);
                }
                int frag = shownUrl.indexOf('#');
                if (frag >= 0) {
                    shownUrl = shownUrl.substring(0, frag);
                }
                TextView urlText = Theme.text(ctx, shownUrl, 12,
                        Theme.MUTED, false);
                urlText.setSingleLine(true);
                urlText.setEllipsize(android.text.TextUtils.TruncateAt.END);
                card.addView(urlText, Theme.matchWrap(ctx, 0));
                card.setOnClickListener(v -> {
                    if (cb != null) cb.onOpenUrl(url);
                });
                col.addView(card, Theme.matchWrap(ctx, 10));
            }
        }

        Button clear = Theme.dangerButton(ctx, Lang.t(ctx, "Bersihkan riwayat"));
        clear.setEnabled(!list.isEmpty());
        clear.setOnClickListener(v -> {
            if (cb != null) cb.onClear();
        });
        col.addView(clear, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 56)));
        return Theme.scroll(ctx, col);
    }
}
