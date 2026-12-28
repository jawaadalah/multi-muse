package app.pralume.vault.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import app.pralume.vault.data.Profile;
import app.pralume.vault.data.ProfileRepository;

/**
 * Layar daftar profil: judul, banner MODE SATU PROFIL bila WebView tidak
 * mendukung profil terpisah, kartu tiap profil, tombol profil baru
 * (nonaktif dalam mode satu profil bila sudah ada profil), disclaimer Meta.
 */
public final class ProfileListView {

    public interface Callback {
        void onOpen(Profile p);

        void onEdit(Profile p);

        void onCreate();

        void onDelete(Profile p);

        void onTogglePin(Profile p);

        void onProfileMenu(Profile p);
    }

    /** Status sesi satu profil untuk indikator daftar/drawer. */
    public static final class Status {
        public final String label;
        public final long lastOpenedAt;
        public final boolean pinned;
        /** Theme.STATUS_COLD / STATUS_WARM / STATUS_ACTIVE. */
        public final int kind;

        public Status(String label, long lastOpenedAt, boolean pinned) {
            this(label, lastOpenedAt, pinned, Theme.STATUS_COLD);
        }

        public Status(String label, long lastOpenedAt, boolean pinned,
                      int kind) {
            this.label = label;
            this.lastOpenedAt = lastOpenedAt;
            this.pinned = pinned;
            this.kind = kind;
        }
    }

    private ProfileListView() {
    }

    public static View build(Context ctx, List<Profile> profiles, String activeId,
                             boolean multiProfile, Map<String, Status> statuses,
                             Callback cb) {
        List<Profile> list = profiles == null ? Collections.<Profile>emptyList() : profiles;
        LinearLayout col = Theme.column(ctx);

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(Theme.logo(ctx, 56));
        LinearLayout titles = new LinearLayout(ctx);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titlesLp.leftMargin = Theme.dp(ctx, 14);
        titles.addView(Theme.text(ctx, "Privat Muse", 30, Theme.TEXT, true));
        titles.addView(Theme.text(ctx,
                Lang.t(ctx, "Sesi terpisah untuk tiap akun muse.ai."),
                15, Theme.MUTED, false));
        header.addView(titles, titlesLp);
        col.addView(header, Theme.matchWrap(ctx, 20));

        if (!multiProfile) {
            col.addView(singleProfileBanner(ctx), Theme.matchWrap(ctx, 16));
        }

        TextView section = Theme.text(ctx, Lang.t(ctx, "Semua profil"),
                13, Theme.MUTED, true);
        col.addView(section, Theme.matchWrap(ctx, 10));

        final List<View> cards = new ArrayList<>();
        Map<String, Integer> avatarColors = new HashMap<>();
        Map<String, String> avatarInitials = new HashMap<>();
        Map<String, Integer> avatarPatterns = new HashMap<>();
        List<Profile> byCreated = new ArrayList<>(list);
        Collections.sort(byCreated, Comparator.comparingLong(p -> p.createdAt));
        List<String> labelsByCreated = new ArrayList<>();
        for (Profile profile : byCreated) {
            labelsByCreated.add(profile.label);
        }
        List<String> uniqueInitials = Theme.uniqueInitials(labelsByCreated);
        for (int i = 0; i < byCreated.size(); i++) {
            avatarColors.put(byCreated.get(i).id, Theme.avatarColorForIndex(i));
            avatarInitials.put(byCreated.get(i).id, uniqueInitials.get(i));
            avatarPatterns.put(byCreated.get(i).id,
                    Theme.avatarPatternForIndex(i));
        }
        if (list.size() > 3) {
            EditText search = Theme.input(ctx, Lang.t(ctx, "Cari profil"));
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
                            : s.toString().trim().toLowerCase(Locale.ROOT);
                    for (View card : cards) {
                        Object tag = card.getTag();
                        String haystack = tag == null ? "" : tag.toString();
                        card.setVisibility(query.isEmpty()
                                || haystack.contains(query)
                                ? View.VISIBLE : View.GONE);
                    }
                }

                @Override
                public void afterTextChanged(Editable s) {
                }
            });
            col.addView(search, Theme.matchWrap(ctx, 12));
        }

        if (list.isEmpty()) {
            LinearLayout empty = Theme.card(ctx);
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView emptyTitle = Theme.text(ctx, Lang.t(ctx, "Belum ada profil"),
                    18, Theme.TEXT, true);
            emptyTitle.setGravity(Gravity.CENTER);
            empty.addView(emptyTitle, Theme.matchWrap(ctx, 4));
            TextView emptySub = Theme.text(ctx,
                    Lang.t(ctx, "Buat profil pertama untuk mulai."),
                    14, Theme.MUTED, false);
            emptySub.setGravity(Gravity.CENTER);
            empty.addView(emptySub, Theme.matchWrap(ctx, 0));
            col.addView(empty, Theme.matchWrap(ctx, 16));
        } else {
            for (Profile p : list) {
                if (p != null) {
                    boolean active = activeId != null && activeId.equals(p.id);
                    Status status = statuses == null ? null : statuses.get(p.id);
                    Integer color = avatarColors.get(p.id);
                    String initials = avatarInitials.get(p.id);
                    Integer pattern = avatarPatterns.get(p.id);
                    View card = profileCard(ctx, p, active, status,
                            color == null ? Theme.avatarColor(p.id) : color,
                            initials == null ? Theme.initialsFor(p.label)
                                    : initials,
                            pattern == null ? 0 : pattern, cb);
                    card.setTag((p.label + " " + p.code())
                            .toLowerCase(Locale.ROOT));
                    cards.add(card);
                    col.addView(card, Theme.matchWrap(ctx, 12));
                }
            }
        }

        boolean createEnabled = multiProfile || list.isEmpty();
        Button create = Theme.button(ctx, Lang.t(ctx, "+ Profil baru"), true);
        create.setEnabled(createEnabled);
        create.setOnClickListener(v -> {
            if (cb != null) {
                cb.onCreate();
            }
        });
        LinearLayout.LayoutParams createLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Theme.dp(ctx, 56));
        createLp.topMargin = Theme.dp(ctx, 4);
        col.addView(create, createLp);

        if (!createEnabled) {
            TextView note = Theme.text(ctx,
                    Lang.t(ctx, "Profil baru tidak tersedia dalam mode satu profil."),
                    13, Theme.MUTED, false);
            note.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams noteLp = Theme.matchWrap(ctx, 0);
            noteLp.topMargin = Theme.dp(ctx, 10);
            col.addView(note, noteLp);
        }

        TextView disclaimer = Theme.text(ctx,
                Lang.t(ctx, "Bukan aplikasi resmi Meta dan tidak berafiliasi dengan Meta."),
                12, Theme.MUTED, false);
        disclaimer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams discLp = Theme.matchWrap(ctx, 0);
        discLp.topMargin = Theme.dp(ctx, 24);
        col.addView(disclaimer, discLp);

        return Theme.scroll(ctx, col);
    }

    /** Foto profil pilihan user dari folder profil, atau null (pakai inisial). */
    private static android.graphics.Bitmap loadAvatar(Context ctx, Profile p) {
        try {
            return Theme.cachedAvatar(ProfileRepository.avatarFile(ctx, p.id));
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static View singleProfileBanner(Context ctx) {
        LinearLayout banner = new LinearLayout(ctx);
        banner.setOrientation(LinearLayout.VERTICAL);
        int pad = Theme.dp(ctx, 16);
        banner.setPadding(pad, pad, pad, pad);
        banner.setBackground(Theme.edgeSurface(ctx, Theme.SURFACE, 24, Theme.DANGER, false));
        banner.addView(Theme.text(ctx, Lang.t(ctx, "MODE SATU PROFIL"),
                15, Theme.DANGER, true), Theme.matchWrap(ctx, 6));
        banner.addView(Theme.text(ctx, Lang.t(ctx,
                        "WebView perangkat ini tidak mendukung profil terpisah. Perbarui Android System WebView / Chrome agar multi-akun terisolasi bisa dipakai."),
                14, Theme.TEXT, false), Theme.matchWrap(ctx, 0));
        return banner;
    }

    private static View profileCard(Context ctx, Profile p, boolean active,
                                    Status status, int avatarColor,
                                    String avatarInitials, int avatarPattern,
                                    Callback cb) {
        LinearLayout card = Theme.card(ctx);
        // Kartu flat yang bisa diketuk: umpan balik hanya garis tepi
        // menebal/beraksen; profil aktif tepinya aksen permanen.
        int statusKind = status == null ? Theme.STATUS_COLD : status.kind;
        card.setBackground(Theme.clickableEdge(ctx, Theme.SURFACE, 24,
                active ? Theme.statusColor(Theme.STATUS_ACTIVE)
                        : Theme.LINE));
        Theme.applyTouchPress(card);
        card.setContentDescription(p.label);

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Theme.avatar(ctx, p.label, avatarInitials,
                avatarPattern, 48, avatarColor, loadAvatar(ctx, p),
                statusKind));
        LinearLayout headTexts = new LinearLayout(ctx);
        headTexts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams headTextsLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        headTextsLp.leftMargin = Theme.dp(ctx, 12);
        headTexts.addView(Theme.text(ctx, p.label, 20, Theme.TEXT, true));
        String statusLabel = status != null && status.label != null
                ? status.label : Lang.t(ctx, "Dingin");
        String lastOpened = status == null || status.lastOpenedAt <= 0
                ? Lang.t(ctx, "Belum pernah dibuka")
                : Lang.t(ctx, "Terakhir dibuka") + " "
                        + new SimpleDateFormat("d MMM, HH:mm",
                                Locale.forLanguageTag(Lang.code(ctx)))
                                .format(new Date(status.lastOpenedAt));
        headTexts.addView(Theme.text(ctx,
                statusLabel + "  ·  " + p.code() + "  ·  " + lastOpened,
                12, Theme.statusColor(statusKind),
                statusKind != Theme.STATUS_COLD));
        head.addView(headTexts, headTextsLp);
        boolean pinned = status != null && status.pinned;
        Button pin = Theme.button(ctx,
                Lang.t(ctx, pinned ? "Disematkan" : "Sematkan"), pinned);
        pin.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
        pin.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 6),
                Theme.dp(ctx, 10), Theme.dp(ctx, 6));
        pin.setMinHeight(Theme.dp(ctx, 44));
        pin.setMinimumHeight(Theme.dp(ctx, 44));
        pin.setOnClickListener(v -> {
            if (cb != null) {
                cb.onTogglePin(p);
            }
        });
        head.addView(pin, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Theme.dp(ctx, 44)));
        card.addView(head, Theme.matchWrap(ctx, 14));

        LinearLayout actions = new LinearLayout(ctx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button open = Theme.button(ctx, Lang.t(ctx, "Buka"), true);
        open.setOnClickListener(v -> {
            if (cb != null) {
                cb.onOpen(p);
            }
        });
        actions.addView(open, new LinearLayout.LayoutParams(
                0, Theme.dp(ctx, 56), 1.15f));
        View gap = new View(ctx);
        actions.addView(gap, new LinearLayout.LayoutParams(
                Theme.dp(ctx, 10), Theme.dp(ctx, 56)));
        Button edit = Theme.button(ctx, Lang.t(ctx, "Edit"), false);
        edit.setOnClickListener(v -> {
            if (cb != null) {
                cb.onEdit(p);
            }
        });
        actions.addView(edit, new LinearLayout.LayoutParams(
                0, Theme.dp(ctx, 56), 0.85f));
        View gap2 = new View(ctx);
        actions.addView(gap2, new LinearLayout.LayoutParams(
                Theme.dp(ctx, 10), Theme.dp(ctx, 56)));
        Button delete = Theme.dangerButton(ctx, Lang.t(ctx, "Hapus"));
        delete.setOnClickListener(v -> {
            if (cb != null) {
                cb.onDelete(p);
            }
        });
        actions.addView(delete, new LinearLayout.LayoutParams(
                0, Theme.dp(ctx, 56), 1f));
        card.addView(actions, Theme.matchWrap(ctx, 0));

        card.setOnClickListener(v -> {
            if (cb != null) {
                cb.onOpen(p);
            }
        });
        card.setOnLongClickListener(v -> {
            if (cb != null) {
                cb.onProfileMenu(p);
            }
            return true;
        });
        return card;
    }
}
