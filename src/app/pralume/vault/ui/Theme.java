package app.pralume.vault.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import app.pralume.vault.R;

/**
 * Tema Privat Muse: bawaan biru, TANPA oranye (keputusan user 25 Des 2026,
 * menggantikan aksen oranye bawaan dokumen spek). Lima varian warna berbeda
 * (biru, ungu, hijau zamrud, merah rubi, putih salju) bisa
 * dipilih di layar Keamanan; pilihan tersimpan di SettingsStore dan
 * diterapkan lewat applyPalette() sebelum layar dibangun. Semua warna UI
 * membaca field statis di kelas ini, jadi ganti palet = bangun ulang layar.
 * Dibangun hanya dari framework Android (tanpa Material/AndroidX).
 */
public final class Theme {

    public static int BG;
    public static int SURFACE;
    public static int SURFACE_UP;
    public static int LINE;
    public static int ACCENT;
    public static int ON_ACCENT;
    public static int TEXT;
    public static int MUTED;
    public static int DANGER;
    public static int SUCCESS;
    public static int DRAWER;

    private static int ACCENT_PRESSED;
    private static int DANGER_SURFACE;

    /** Satu palet warna lengkap. name adalah teks-sumber Indonesia untuk Lang. */
    public static final class Palette {
        public final String id;
        public final String name;
        public final boolean light;
        public final int bg, surface, surfaceUp, line, accent, accentPressed,
                onAccent, text, muted, danger, dangerSurface, success, drawer;

        Palette(String id, String name, boolean light, int bg, int surface,
                int surfaceUp, int line, int accent, int accentPressed,
                int onAccent, int text, int muted, int danger,
                int dangerSurface, int success, int drawer) {
            this.id = id; this.name = name; this.light = light;
            this.bg = bg; this.surface = surface; this.surfaceUp = surfaceUp;
            this.line = line; this.accent = accent;
            this.accentPressed = accentPressed; this.onAccent = onAccent;
            this.text = text; this.muted = muted; this.danger = danger;
            this.dangerSurface = dangerSurface; this.success = success;
            this.drawer = drawer;
        }
    }

    public static final Palette[] PALETTES = {
            // 1. Biru (bawaan)
            new Palette("samudra", "Biru Samudra", false,
                    0xFF081426, 0xFF10233F, 0xFF18345C, 0xFF234876,
                    0xFF2F80ED, 0xFF1D6FD1, 0xFFFFFFFF,
                    0xFFF2F7FF, 0xFFA9BEDD, 0xFFFF7A7A, 0xFF2A1830,
                    0xFF35D0A5, 0xFF050D1A),
            // 2. Ungu
            new Palette("ungu", "Ungu Nebula", false,
                    0xFF120826, 0xFF1E123D, 0xFF2B1B57, 0xFF45307A,
                    0xFF8B5CF6, 0xFF7C3AED, 0xFFFFFFFF,
                    0xFFF5F0FF, 0xFFBDB0E0, 0xFFFB7185, 0xFF33182B,
                    0xFF34D399, 0xFF0A0518),
            // 3. Hijau zamrud
            new Palette("zamrud", "Hijau Zamrud", false,
                    0xFF041A12, 0xFF0A2B1E, 0xFF11402D, 0xFF1C5C40,
                    0xFF10B981, 0xFF059669, 0xFF022C22,
                    0xFFECFFF5, 0xFFA7CBB8, 0xFFFB7185, 0xFF2E1A20,
                    0xFF2DD4BF, 0xFF02120B),
            // 4. Merah rubi
            new Palette("rubi", "Merah Rubi", false,
                    0xFF1D0710, 0xFF33101E, 0xFF4A1830, 0xFF6E2747,
                    0xFFF43F5E, 0xFFE11D48, 0xFFFFFFFF,
                    0xFFFFF1F4, 0xFFE0AEBB, 0xFFFFA4A4, 0xFF451423,
                    0xFF34D399, 0xFF12040A),
            // 5. Putih salju (terang, netral)
            new Palette("salju", "Putih Salju", true,
                    0xFFF4F6F8, 0xFFFFFFFF, 0xFFE6EBF0, 0xFFC9D4DF,
                    0xFF334155, 0xFF1E293B, 0xFFFFFFFF,
                    0xFF111827, 0xFF5B6B7C, 0xFFC62828, 0xFFFDECEC,
                    0xFF0E7A55, 0xFFE9EEF3),
    };

    private static Palette current = PALETTES[0];

    static {
        applyPalette(PALETTES[0].id);
    }

    public static Palette currentPalette() {
        return current;
    }

    public static Palette paletteById(String id) {
        // Migrasi id tema lama v1.3.0 (semua biru) ke varian terdekat,
        // agar pilihan tersimpan user tidak hilang / tidak force close.
        if ("langit".equals(id)) {
            id = "salju";
        } else if ("indigo".equals(id)) {
            id = "ungu";
        } else if ("toska".equals(id)) {
            id = "zamrud";
        } else if ("malam".equals(id)) {
            id = "samudra";
        }
        if (id != null) {
            for (Palette p : PALETTES) {
                if (p.id.equals(id)) {
                    return p;
                }
            }
        }
        return PALETTES[0];
    }

    /** Terapkan palet ke semua field warna. Id tidak dikenal = Biru Samudra. */
    public static void applyPalette(String id) {
        Palette p = paletteById(id);
        current = p;
        BG = p.bg; SURFACE = p.surface; SURFACE_UP = p.surfaceUp;
        LINE = p.line; ACCENT = p.accent; ACCENT_PRESSED = p.accentPressed;
        ON_ACCENT = p.onAccent; TEXT = p.text; MUTED = p.muted;
        DANGER = p.danger; DANGER_SURFACE = p.dangerSurface;
        SUCCESS = p.success; DRAWER = p.drawer;
    }

    /** Warna aksen dengan alpha tertentu, untuk highlight/track sakelar. */
    static int accentAlpha(int alpha) {
        return (alpha << 24) | (ACCENT & 0x00FFFFFF);
    }

    private Theme() {
    }

    public static int dp(Context ctx, float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value,
                ctx.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable rounded(int fillColor, float radiusDp, Context ctx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(dp(ctx, radiusDp));
        return d;
    }

    public static GradientDrawable rounded(int fillColor, float radiusDp,
                                           int strokeColor, Context ctx) {
        GradientDrawable d = rounded(fillColor, radiusDp, ctx);
        d.setStroke(Math.max(1, dp(ctx, 1)), strokeColor);
        return d;
    }

    public static TextView text(Context ctx, String s, float sizeSp,
                                int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s == null ? "" : s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        t.setTextColor(color);
        t.setTypeface(bold ? Typeface.create("sans-serif-medium", Typeface.BOLD)
                : Typeface.DEFAULT);
        t.setLineSpacing(0f, 1.15f);
        t.setIncludeFontPadding(true);
        return t;
    }

    // ---------- permukaan flat + garis tepi ----------

    static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    /** Campur warna ke arah putih (ratio 0..1) untuk variasi flat/tepian. */
    static int lighten(int color, float ratio) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        r += (int) ((255 - r) * ratio);
        g += (int) ((255 - g) * ratio);
        b += (int) ((255 - b) * ratio);
        return Color.rgb(r, g, b);
    }

    static int darken(int color, float ratio) {
        int r = (int) (Color.red(color) * (1f - ratio));
        int g = (int) (Color.green(color) * (1f - ratio));
        int b = (int) (Color.blue(color) * (1f - ratio));
        return Color.rgb(r, g, b);
    }

    /**
     * Permukaan flat tanpa gradasi/efek kaca. Karakter visualnya hanya
     * garis tepi: tipis saat normal, lebih tebal dan berwarna aksen saat
     * ditekan/fokus. Isi hanya berubah sangat sedikit agar tetap rapi.
     */
    public static GradientDrawable edgeSurface(Context ctx, int base, float radiusDp,
                                               int strokeColor, boolean pressed) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(pressed ? lighten(base, 0.055f) : base);
        d.setCornerRadius(dp(ctx, radiusDp));
        int stroke;
        if (strokeColor == 0) {
            stroke = lighten(base, pressed ? 0.48f : 0.34f);
        } else if (pressed && strokeColor == LINE) {
            stroke = ACCENT;
        } else {
            stroke = pressed ? lighten(strokeColor, 0.20f) : strokeColor;
        }
        d.setStroke(Math.max(1, dp(ctx, pressed ? 1.75f : 1.15f)), stroke);
        return d;
    }

    /**
     * Permukaan flat yang bisa diketuk. Umpan balik sentuh hanya pada
     * tepian (menebal + aksen), tanpa ripple/gradasi kaca di seluruh isi.
     */
    public static Drawable clickableEdge(Context ctx, int base, float radiusDp,
                                         int strokeColor) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},
                edgeSurface(ctx, base, radiusDp, strokeColor, true));
        states.addState(new int[]{android.R.attr.state_focused},
                edgeSurface(ctx, base, radiusDp, strokeColor, true));
        states.addState(new int[]{},
                edgeSurface(ctx, base, radiusDp, strokeColor, false));
        return states;
    }

    /**
     * Animasi tekan sangat halus: sedikit mengecil, tanpa terangkat,
     * tanpa cahaya. Listener mengembalikan false agar klik tetap normal.
     */
    public static void applyTouchPress(View view) {
        if (view == null) {
            return;
        }
        view.setOnTouchListener((v, event) -> {
            if (!v.isEnabled()) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.985f).scaleY(0.985f)
                            .setDuration(80).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f)
                            .setDuration(130).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private static final int[] AVATAR_COLORS = {
            0xFF2F80ED, 0xFF8B5CF6, 0xFF10B981, 0xFFF43F5E,
            0xFF06B6D4, 0xFF6366F1, 0xFF14B8A6, 0xFFD946EF,
            0xFF0EA5E9, 0xFF84CC16};

    /** Warna avatar menurut urutan buat profil: unik sampai 10 profil. */
    /**
     * Cache foto profil terdekode (maks 16): drawer/daftar profil
     * dibangun ulang tiap dibuka dan tidak boleh mendekode JPEG yang
     * sama berulang kali di utas utama. Kunci menyertakan waktu ubah
     * + ukuran berkas, jadi foto baru otomatis menggantikan cache lama.
     */
    private static final android.util.LruCache<String, android.graphics.Bitmap>
            AVATAR_CACHE = new android.util.LruCache<>(16);

    public static android.graphics.Bitmap cachedAvatar(java.io.File file) {
        if (file == null) {
            return null;
        }
        try {
            if (!file.isFile()) {
                return null;
            }
            String key = file.getAbsolutePath() + "|" + file.lastModified()
                    + "|" + file.length();
            android.graphics.Bitmap cached = AVATAR_CACHE.get(key);
            if (cached != null && !cached.isRecycled()) {
                return cached;
            }
            // Batas dimensi: avatar aplikasi 256x256; berkas rusak/
            // diganti besar tidak boleh mendekode penuh di UI thread.
            android.graphics.BitmapFactory.Options bounds =
                    new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(file.getPath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            android.graphics.BitmapFactory.Options opts =
                    new android.graphics.BitmapFactory.Options();
            opts.inSampleSize = 1;
            while (bounds.outWidth / opts.inSampleSize > 512
                    || bounds.outHeight / opts.inSampleSize > 512) {
                opts.inSampleSize *= 2;
            }
            android.graphics.Bitmap decoded = android.graphics.BitmapFactory
                    .decodeFile(file.getPath(), opts);
            if (decoded != null) {
                AVATAR_CACHE.put(key, decoded);
            }
            return decoded;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static int avatarColorForIndex(int index) {
        return AVATAR_COLORS[Math.floorMod(index, AVATAR_COLORS.length)];
    }

    /** Warna avatar deterministik dari id profil (tanpa oranye). */
    public static int avatarColor(String seed) {
        int h = seed == null ? 0 : seed.hashCode();
        return AVATAR_COLORS[Math.floorMod(h, AVATAR_COLORS.length)];
    }

    /** Jenis status sesi profil untuk warna indikator avatar. */
    public static final int STATUS_COLD = 0;
    public static final int STATUS_WARM = 1;
    public static final int STATUS_ACTIVE = 2;

    /** Aktif hijau, Hangat kuning, Dingin abu-biru redup. */
    public static int statusColor(int statusKind) {
        switch (statusKind) {
            case STATUS_ACTIVE:
                return 0xFF22C55E;
            case STATUS_WARM:
                return 0xFFFACC15;
            default:
                return 0xFF64748B;
        }
    }

    /** Inisial dasar satu nama (belum anti-duplikat). */
    public static String initialsFor(String label) {
        String clean = label == null ? "" : label.trim();
        if (clean.isEmpty()) {
            return "?";
        }
        String[] parts = clean.split("\\s+");
        if (parts.length > 1 && !parts[1].isEmpty()) {
            return firstGrapheme(parts[0]).toUpperCase(java.util.Locale.ROOT)
                    + firstGrapheme(parts[1])
                            .toUpperCase(java.util.Locale.ROOT);
        }
        String first = parts[0];
        String head = firstGrapheme(first);
        String rest = first.substring(head.length());
        return head.toUpperCase(java.util.Locale.ROOT)
                + (rest.isEmpty() ? ""
                        : firstGrapheme(rest)
                                .toLowerCase(java.util.Locale.ROOT));
    }

    /** Grafem pertama utuh (emoji/karakter gabungan tidak terpotong). */
    static String firstGrapheme(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        java.text.BreakIterator it =
                java.text.BreakIterator.getCharacterInstance();
        it.setText(text);
        int end = it.next();
        return end <= 0 ? text.substring(0, 1) : text.substring(0, end);
    }

    /**
     * Inisial anti-duplikat untuk daftar profil urutan buat: profil
     * pertama yang memakai inisial dasar mempertahankannya, profil
     * berikutnya yang tabrakan memakai pembeda dari namanya sendiri
     * (angka terakhir dulu: Almurup06 -> A6, Almurup02 -> A2; lalu
     * huruf/angka unik berikutnya; terakhir nomor urut tabrakan).
     * Hasil dijamin unik di dalam daftar yang diberikan.
     */
    public static java.util.List<String> uniqueInitials(
            java.util.List<String> labels) {
        java.util.List<String> result = new java.util.ArrayList<>();
        if (labels == null) {
            return result;
        }
        java.util.List<String> bases = new java.util.ArrayList<>();
        for (String label : labels) {
            bases.add(initialsFor(label));
        }
        // Cadangkan inisial dasar kemunculan pertama agar pembeda
        // profil tabrakan tidak mencuri inisial profil lain.
        java.util.Set<String> reserved = new java.util.HashSet<>();
        java.util.Set<String> seenBase = new java.util.HashSet<>();
        for (String base : bases) {
            if (seenBase.add(base)) {
                reserved.add(base);
            }
        }
        java.util.Set<String> used = new java.util.HashSet<>();
        java.util.Map<String, Integer> collisionCount =
                new java.util.HashMap<>();
        for (int i = 0; i < labels.size(); i++) {
            String base = bases.get(i);
            if (used.add(base)) {
                result.add(base);
                continue;
            }
            String label = labels.get(i) == null ? "" : labels.get(i).trim();
            String first = label.isEmpty() ? "?"
                    : firstGrapheme(label)
                            .toUpperCase(java.util.Locale.ROOT);
            java.util.List<String> candidates = new java.util.ArrayList<>();
            // Angka terakhir nama adalah pembeda paling dikenali.
            for (int j = label.length() - 1; j >= 0; j--) {
                char c = label.charAt(j);
                if (Character.isDigit(c)) {
                    candidates.add(first + c);
                    break;
                }
            }
            for (int j = 1; j < label.length(); j++) {
                char c = label.charAt(j);
                if (Character.isLetterOrDigit(c)) {
                    candidates.add(first + Character.toLowerCase(c));
                }
            }
            int n = collisionCount.containsKey(base)
                    ? collisionCount.get(base) + 1 : 2;
            collisionCount.put(base, n);
            for (int k = n; k < n + 20; k++) {
                candidates.add(first + (k % 10));
            }
            String chosen = null;
            for (String candidate : candidates) {
                if (!used.contains(candidate)
                        && !reserved.contains(candidate)) {
                    chosen = candidate;
                    break;
                }
            }
            if (chosen == null) {
                chosen = first + n;
            }
            used.add(chosen);
            result.add(chosen);
        }
        return result;
    }

    /** Pola latar avatar menurut urutan buat (10 pola bergilir). */
    public static int avatarPatternForIndex(int index) {
        return Math.floorMod(index, 10);
    }

    /** Gambar pola unik avatar di dalam lingkaran bounds. */
    private static void drawAvatarPattern(Canvas canvas,
                                          android.graphics.RectF bounds,
                                          int pattern, int color) {
        float cx = bounds.centerX();
        float cy = bounds.centerY();
        float r = Math.min(bounds.width(), bounds.height()) / 2f;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0x66FFFFFF);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.5f, r * 0.09f));
        canvas.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addOval(bounds, android.graphics.Path.Direction.CW);
        canvas.clipPath(clip);
        switch (Math.floorMod(pattern, 10)) {
            case 0: // cincin dalam
                canvas.drawCircle(cx, cy, r * 0.78f, paint);
                break;
            case 1: // garis diagonal
                for (float o = -r; o <= r; o += r * 0.45f) {
                    canvas.drawLine(cx + o - r, cy + r, cx + o + r, cy - r,
                            paint);
                }
                break;
            case 2: // titik-titik
                paint.setStyle(Paint.Style.FILL);
                for (int ix = -1; ix <= 1; ix++) {
                    for (int iy = -1; iy <= 1; iy++) {
                        if (ix == 0 && iy == 0) {
                            continue;
                        }
                        canvas.drawCircle(cx + ix * r * 0.55f,
                                cy + iy * r * 0.55f, r * 0.09f, paint);
                    }
                }
                break;
            case 3: // gelombang bawah
                android.graphics.Path wave = new android.graphics.Path();
                wave.moveTo(cx - r, cy + r * 0.45f);
                wave.quadTo(cx - r * 0.5f, cy + r * 0.1f, cx, cy + r * 0.45f);
                wave.quadTo(cx + r * 0.5f, cy + r * 0.8f, cx + r,
                        cy + r * 0.45f);
                canvas.drawPath(wave, paint);
                break;
            case 4: // segitiga atas
                android.graphics.Path tri = new android.graphics.Path();
                tri.moveTo(cx, cy - r * 0.95f);
                tri.lineTo(cx - r * 0.8f, cy - r * 0.15f);
                tri.lineTo(cx + r * 0.8f, cy - r * 0.15f);
                tri.close();
                canvas.drawPath(tri, paint);
                break;
            case 5: // belah ketupat
                android.graphics.Path diamond = new android.graphics.Path();
                diamond.moveTo(cx, cy - r * 0.85f);
                diamond.lineTo(cx + r * 0.85f, cy);
                diamond.lineTo(cx, cy + r * 0.85f);
                diamond.lineTo(cx - r * 0.85f, cy);
                diamond.close();
                canvas.drawPath(diamond, paint);
                break;
            case 6: // garis horizontal
                for (float o = -r * 0.6f; o <= r * 0.6f; o += r * 0.4f) {
                    canvas.drawLine(cx - r, cy + o, cx + r, cy + o, paint);
                }
                break;
            case 7: // cincin ganda
                canvas.drawCircle(cx, cy, r * 0.85f, paint);
                canvas.drawCircle(cx, cy, r * 0.62f, paint);
                break;
            case 8: // silang diagonal
                canvas.drawLine(cx - r * 0.8f, cy - r * 0.8f,
                        cx + r * 0.8f, cy + r * 0.8f, paint);
                canvas.drawLine(cx + r * 0.8f, cy - r * 0.8f,
                        cx - r * 0.8f, cy + r * 0.8f, paint);
                break;
            default: // bintik sudut
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx - r * 0.62f, cy - r * 0.62f,
                        r * 0.14f, paint);
                canvas.drawCircle(cx + r * 0.62f, cy - r * 0.62f,
                        r * 0.14f, paint);
                canvas.drawCircle(cx - r * 0.62f, cy + r * 0.62f,
                        r * 0.14f, paint);
                canvas.drawCircle(cx + r * 0.62f, cy + r * 0.62f,
                        r * 0.14f, paint);
                break;
        }
        canvas.restore();
    }

    /** Latar lingkaran avatar berwarna + pola unik + garis tepi. */
    private static final class AvatarDrawable extends Drawable {
        private final int color;
        private final int pattern;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

        AvatarDrawable(int color, int pattern) {
            this(color, pattern, lighten(color, 0.35f));
        }

        AvatarDrawable(int color, int pattern, int strokeColor) {
            this.color = color;
            this.pattern = pattern;
            fill.setColor(color);
            fill.setStyle(Paint.Style.FILL);
            stroke.setColor(strokeColor);
            stroke.setStyle(Paint.Style.STROKE);
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            android.graphics.RectF bounds = new android.graphics.RectF(b);
            canvas.drawOval(bounds, fill);
            drawAvatarPattern(canvas, bounds, pattern, color);
            stroke.setStrokeWidth(Math.max(2f, bounds.width() * 0.055f));
            android.graphics.RectF inset = new android.graphics.RectF(bounds);
            float half = stroke.getStrokeWidth() / 2f;
            inset.inset(half, half);
            canvas.drawOval(inset, stroke);
        }

        @Override
        public void setAlpha(int alpha) {
            fill.setAlpha(alpha);
            stroke.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            fill.setColorFilter(colorFilter);
            stroke.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Bitmap avatar (inisial + pola) untuk shortcut ikon aplikasi. */
    public static android.graphics.Bitmap avatarBitmap(
            String initials, int color, int pattern, int sizePx) {
        int size = Math.max(48, sizePx);
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(
                size, size, android.graphics.Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        android.graphics.RectF bounds =
                new android.graphics.RectF(0, 0, size, size);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(color);
        canvas.drawOval(bounds, fill);
        drawAvatarPattern(canvas, bounds, pattern, color);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.WHITE);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(size * 0.38f);
        android.graphics.Rect textBounds = new android.graphics.Rect();
        String shown = initials == null || initials.isEmpty() ? "?" : initials;
        text.getTextBounds(shown, 0, shown.length(), textBounds);
        canvas.drawText(shown, size / 2f,
                size / 2f - textBounds.exactCenterY(), text);
        return bitmap;
    }

    /** Avatar lingkaran berisi inisial nama profil. */
    public static View avatar(Context ctx, String label, String seed, int sizeDp) {
        return avatar(ctx, label, seed, sizeDp, avatarColor(seed), null);
    }

    /** Avatar warna eksplisit; foto pilihan user menggantikan inisial bila ada. */
    public static View avatar(Context ctx, String label, String seed,
                              int sizeDp, int color) {
        return avatar(ctx, label, seed, sizeDp, color, null);
    }

    public static View avatar(Context ctx, String label, String seed,
                              int sizeDp, int color, android.graphics.Bitmap photo) {
        return avatar(ctx, label, initialsFor(label),
                avatarPatternForIndex(seed == null ? 0 : seed.hashCode()),
                sizeDp, color, photo);
    }

    /**
     * Avatar identitas profil: inisial anti-duplikat + pola unik +
     * warna unik; foto pilihan user menggantikan semuanya bila ada.
     */
    public static View avatar(Context ctx, String label, String initials,
                              int pattern, int sizeDp, int color,
                              android.graphics.Bitmap photo) {
        String clean = label == null ? "" : label.trim();
        if (photo != null && !photo.isRecycled()) {
            ImageView iv = new ImageView(ctx);
            iv.setImageBitmap(photo);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setLayoutParams(new LinearLayout.LayoutParams(
                    dp(ctx, sizeDp), dp(ctx, sizeDp)));
            iv.setContentDescription(label);
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            });
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(android.graphics.Color.TRANSPARENT);
            ring.setStroke(Math.max(1, dp(ctx, 1.5f)), color);
            iv.setForeground(ring);
            return iv;
        }
        TextView t = new TextView(ctx);
        t.setText(initials == null || initials.isEmpty() ? "?" : initials);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeDp >= 48 ? 17 : 14);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setGravity(Gravity.CENTER);
        t.setBackground(new AvatarDrawable(color, pattern));
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp)));
        t.setContentDescription(clean);
        return t;
    }

    /**
     * Avatar identitas + indikator status profesional: cincin dan
     * titik status di kanan bawah berwarna hijau (Aktif), kuning
     * (Hangat), atau abu-biru (Dingin). Warna/pola/inisial identitas
     * profil tetap dipertahankan agar profil tetap dikenali.
     */
    public static View avatar(Context ctx, String label, String initials,
                              int pattern, int sizeDp, int color,
                              android.graphics.Bitmap photo, int statusKind) {
        int status = statusColor(statusKind);
        View base;
        if (photo != null && !photo.isRecycled()) {
            base = avatar(ctx, label, initials, pattern, sizeDp, color, photo);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(android.graphics.Color.TRANSPARENT);
            ring.setStroke(Math.max(2, dp(ctx, 2.5f)), status);
            base.setForeground(ring);
        } else {
            TextView t = new TextView(ctx);
            t.setText(initials == null || initials.isEmpty() ? "?" : initials);
            t.setTextColor(Color.WHITE);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeDp >= 48 ? 17 : 14);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            t.setGravity(Gravity.CENTER);
            t.setBackground(new AvatarDrawable(color, pattern, status));
            t.setContentDescription(label == null ? "" : label.trim());
            base = t;
        }
        android.widget.FrameLayout wrap = new android.widget.FrameLayout(ctx);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(
                dp(ctx, sizeDp), dp(ctx, sizeDp)));
        wrap.addView(base, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        View dot = new View(ctx);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(status);
        dotBg.setStroke(Math.max(2, dp(ctx, 2f)), BG);
        dot.setBackground(dotBg);
        int dotSize = dp(ctx, sizeDp >= 48 ? 15 : 13);
        android.widget.FrameLayout.LayoutParams dotLp =
                new android.widget.FrameLayout.LayoutParams(dotSize, dotSize);
        dotLp.gravity = Gravity.BOTTOM | Gravity.END;
        wrap.addView(dot, dotLp);
        wrap.setContentDescription(label);
        return wrap;
    }

    /** Logo aplikasi sebagai ImageView (ikon launcher yang sama). */
    public static ImageView logo(Context ctx, int sizeDp) {
        ImageView iv = new ImageView(ctx);
        try {
            iv.setImageResource(R.mipmap.ic_launcher);
        } catch (Throwable ignored) {
        }
        iv.setContentDescription("Privat Muse");
        iv.setLayoutParams(new LinearLayout.LayoutParams(
                dp(ctx, sizeDp), dp(ctx, sizeDp)));
        return iv;
    }

    /**
     * Tombol flat min 56dp corner 18dp. Tanpa gradasi kaca; penegasnya
     * garis tepi yang menebal/beraksen saat ditekan.
     * Primary: isi ACCENT teks ON_ACCENT. Non-primary: isi SURFACE_UP.
     */
    public static Button button(Context ctx, String label, boolean primary) {
        Button b = baseButton(ctx, label);
        if (primary) {
            b.setBackground(buttonBackground(ctx, ACCENT, ACCENT_PRESSED, SURFACE, 0));
            b.setTextColor(new ColorStateList(
                    new int[][]{{-android.R.attr.state_enabled}, {}},
                    new int[]{MUTED, ON_ACCENT}));
        } else {
            b.setBackground(buttonBackground(ctx, SURFACE_UP, LINE, SURFACE, LINE));
            b.setTextColor(new ColorStateList(
                    new int[][]{{-android.R.attr.state_enabled}, {}},
                    new int[]{MUTED, TEXT}));
        }
        return b;
    }

    public static Button dangerButton(Context ctx, String label) {
        Button b = baseButton(ctx, label);
        b.setBackground(buttonBackground(ctx, DANGER_SURFACE, DANGER, SURFACE, DANGER));
        b.setTextColor(new ColorStateList(
                new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{MUTED, DANGER}));
        return b;
    }

    // ---------- ikon toolbar modern (digambar, bukan huruf) ----------

    public static final int ICON_MENU = 1;
    public static final int ICON_BACK = 2;
    public static final int ICON_REFRESH = 3;
    public static final int ICON_DOWNLOAD = 4;
    public static final int ICON_SEARCH = 5;
    public static final int ICON_PROFILES = 6;
    public static final int ICON_SHIELD = 7;
    public static final int ICON_HISTORY = 8;
    public static final int ICON_GOOGLE = 9;

    /** Ikon kecil dalam lingkaran untuk baris menu drawer. */
    public static ImageView smallIcon(Context ctx, int kind) {
        ImageView iv = new ImageView(ctx);
        int pad = dp(ctx, 10);
        iv.setPadding(pad, pad, pad, pad);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setImageDrawable(new IconDrawable(ctx, kind));
        iv.setImageTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        iv.setBackground(ovalEdge(ctx, SURFACE_UP, LINE, false));
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 40)));
        iv.setContentDescription(iconDescription(kind));
        return iv;
    }

    /**
     * Tombol ikon toolbar modern: lingkaran kecil 40dp flat, ikon garis
     * tipis digambar vektor (konsisten di semua perangkat, tidak
     * tergantung font glyph). Sentuhan hanya menegaskan garis tepinya.
     */
    public static ImageButton iconButton(Context ctx, int kind) {
        ImageButton b = new ImageButton(ctx);
        b.setTag(kind);
        // Target sentuh 48dp; padding 14dp membuat ikon visual 20dp dan
        // latar lingkaran di-inset 4dp sehingga tetap tampak 40dp.
        int pad = dp(ctx, 14);
        b.setPadding(pad, pad, pad, pad);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        b.setStateListAnimator(null);
        b.setElevation(0f);
        b.setContentDescription(Lang.t(ctx, iconDescription(kind)));
        refreshIconButton(b);
        applyTouchPress(b);
        return b;
    }

    private static String iconDescription(int kind) {
        switch (kind) {
            case ICON_BACK:
                // Tombol ini kembali ke daftar semua profil, bukan riwayat web.
                return "Semua profil";
            case ICON_REFRESH:
                return "Muat ulang";
            case ICON_DOWNLOAD:
                return "Unduhan";
            case ICON_SEARCH:
                return "Cari di halaman";
            case ICON_PROFILES:
                return "Semua profil";
            case ICON_SHIELD:
                return "Settings";
            case ICON_HISTORY:
                return "Riwayat";
            case ICON_GOOGLE:
                return "Google";
            case ICON_MENU:
            default:
                return "Menu";
        }
    }

    /** Pasang ulang latar + warna ikon (mis. sesudah ganti tema). */
    public static void refreshIconButton(ImageButton b) {
        if (b == null) {
            return;
        }
        Context ctx = b.getContext();
        int kind = b.getTag() instanceof Integer ? (Integer) b.getTag() : ICON_MENU;
        b.setImageDrawable(new IconDrawable(ctx, kind));
        // Normal ikon TEXT; saat ditekan ikon + tepian lingkaran jadi aksen.
        b.setImageTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_pressed},
                        {android.R.attr.state_focused}, {}},
                new int[]{ACCENT, ACCENT, TEXT}));
        int inset = dp(ctx, 4);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},
                new InsetDrawable(ovalEdge(ctx, SURFACE_UP, ACCENT, true),
                        inset, inset, inset, inset));
        states.addState(new int[]{android.R.attr.state_focused},
                new InsetDrawable(ovalEdge(ctx, SURFACE_UP, ACCENT, true),
                        inset, inset, inset, inset));
        states.addState(new int[]{},
                new InsetDrawable(ovalEdge(ctx, SURFACE_UP, LINE, false),
                        inset, inset, inset, inset));
        b.setBackground(states);
    }

    /** Lingkaran flat: isi solid, hanya garis tepi sebagai penegas. */
    private static GradientDrawable ovalEdge(Context ctx, int base,
                                             int strokeColor, boolean pressed) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(pressed ? lighten(base, 0.055f) : base);
        d.setStroke(Math.max(1, dp(ctx, pressed ? 1.75f : 1.15f)), strokeColor);
        return d;
    }

    /** Ikon garis 24dp gaya modern: menu, kembali, muat ulang, unduhan. */
    private static final class IconDrawable extends Drawable {
        private final int kind;
        private final int sizePx;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconDrawable(Context ctx, int kind) {
            this.kind = kind;
            this.sizePx = dp(ctx, 24);
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.STROKE);
            // Lebar dalam satuan kanvas 24x24 (bukan dp): kanvas diskalakan
            // ke ukuran piksel, jadi memakai dp di sini membuat garis
            // berlipat tebal di layar berdensitas tinggi.
            paint.setStrokeWidth(1.45f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public void draw(Canvas canvas) {
            float u = sizePx / 24f;
            canvas.save();
            canvas.scale(u, u);
            switch (kind) {
                case ICON_BACK:
                    canvas.drawLine(14.5f, 5.5f, 8.5f, 12f, paint);
                    canvas.drawLine(8.5f, 12f, 14.5f, 18.5f, paint);
                    break;
                case ICON_REFRESH:
                    // Busur besar gaya rotate-cw + kepala panah sudut
                    // di kanan atas, menyambung ujung busur.
                    RectF arc = new RectF(5f, 5f, 19f, 19f);
                    canvas.drawArc(arc, 20f, 295f, false, paint);
                    canvas.drawLine(16.95f, 7.05f, 20f, 10f, paint);
                    canvas.drawLine(20f, 4.8f, 20f, 10f, paint);
                    canvas.drawLine(20f, 10f, 14.8f, 10f, paint);
                    break;
                case ICON_DOWNLOAD:
                    canvas.drawLine(12f, 4.5f, 12f, 14.5f, paint);
                    canvas.drawLine(7.5f, 10.5f, 12f, 15f, paint);
                    canvas.drawLine(16.5f, 10.5f, 12f, 15f, paint);
                    canvas.drawLine(5.5f, 16.8f, 5.5f, 19.5f, paint);
                    canvas.drawLine(5.5f, 19.5f, 18.5f, 19.5f, paint);
                    canvas.drawLine(18.5f, 19.5f, 18.5f, 16.8f, paint);
                    break;
                case ICON_SEARCH:
                    canvas.drawCircle(10.5f, 10.5f, 5.5f, paint);
                    canvas.drawLine(14.8f, 14.8f, 19.5f, 19.5f, paint);
                    break;
                case ICON_PROFILES:
                    canvas.drawCircle(8f, 8f, 3.2f, paint);
                    canvas.drawCircle(16.5f, 9.5f, 2.6f, paint);
                    canvas.drawArc(new RectF(3.5f, 13f, 12.5f, 21f),
                            180f, 180f, false, paint);
                    canvas.drawArc(new RectF(13f, 14f, 20.5f, 21f),
                            180f, 180f, false, paint);
                    break;
                case ICON_SHIELD:
                    android.graphics.Path shield = new android.graphics.Path();
                    shield.moveTo(12f, 3.5f);
                    shield.lineTo(19f, 6f);
                    shield.lineTo(19f, 11.5f);
                    shield.cubicTo(19f, 16.5f, 15.8f, 19.3f, 12f, 20.8f);
                    shield.cubicTo(8.2f, 19.3f, 5f, 16.5f, 5f, 11.5f);
                    shield.lineTo(5f, 6f);
                    shield.close();
                    canvas.drawPath(shield, paint);
                    canvas.drawLine(9.2f, 11.8f, 11.2f, 13.8f, paint);
                    canvas.drawLine(11.2f, 13.8f, 15f, 9.8f, paint);
                    break;
                case ICON_HISTORY:
                    canvas.drawArc(new RectF(4.5f, 4.5f, 19.5f, 19.5f),
                            130f, 300f, false, paint);
                    canvas.drawLine(4.2f, 5f, 4.4f, 9.6f, paint);
                    canvas.drawLine(4.4f, 9.6f, 9f, 9.2f, paint);
                    canvas.drawLine(12f, 8f, 12f, 12.5f, paint);
                    canvas.drawLine(12f, 12.5f, 15.5f, 14.5f, paint);
                    break;
                case ICON_GOOGLE:
                    canvas.drawArc(new RectF(5f, 5f, 19f, 19f),
                            55f, 305f, false, paint);
                    canvas.drawLine(12f, 12f, 19.2f, 12f, paint);
                    canvas.drawLine(19.2f, 12f, 19.2f, 16.5f, paint);
                    break;
                case ICON_MENU:
                default:
                    canvas.drawLine(5f, 7.5f, 19f, 7.5f, paint);
                    canvas.drawLine(5f, 12f, 19f, 12f, paint);
                    canvas.drawLine(5f, 16.5f, 19f, 16.5f, paint);
                    break;
            }
            canvas.restore();
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        @Override
        public int getIntrinsicWidth() {
            return sizePx;
        }

        @Override
        public int getIntrinsicHeight() {
            return sizePx;
        }
    }

    private static Button baseButton(Context ctx, String label) {
        Button b = new Button(ctx);
        b.setText(label == null ? "" : label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setMinHeight(dp(ctx, 56));
        b.setMinimumHeight(dp(ctx, 56));
        b.setMinWidth(dp(ctx, 48));
        b.setMinimumWidth(dp(ctx, 48));
        b.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12));
        b.setGravity(Gravity.CENTER);
        b.setStateListAnimator(null);
        b.setElevation(0f);
        applyTouchPress(b);
        return b;
    }

    private static Drawable buttonBackground(Context ctx, int normal,
                                             int pressedBase, int disabled,
                                             int strokeColor) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled},
                edgeSurface(ctx, disabled, 18, LINE, false));
        // Ditekan/fokus: isi hampir tetap, garis tepi menebal + beraksen.
        states.addState(new int[]{android.R.attr.state_pressed},
                edgeSurface(ctx, normal, 18, strokeColor, true));
        states.addState(new int[]{android.R.attr.state_focused},
                edgeSurface(ctx, normal, 18, strokeColor, true));
        states.addState(new int[]{},
                edgeSurface(ctx, normal, 18, strokeColor, false));
        return states;
    }

    /** Kartu flat vertikal: padding 16dp, radius 24dp, isi SURFACE + garis tepi. */
    public static LinearLayout card(Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(ctx, 16);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(edgeSurface(ctx, SURFACE, 24, LINE, false));
        card.setElevation(0f);
        return card;
    }

    public static EditText input(Context ctx, String hint) {
        EditText e = new EditText(ctx);
        e.setHint(hint == null ? "" : hint);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        e.setMinHeight(dp(ctx, 56));
        e.setMinimumHeight(dp(ctx, 56));
        e.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},
                edgeSurface(ctx, SURFACE_UP, 16, ACCENT, true));
        states.addState(new int[]{},
                edgeSurface(ctx, SURFACE_UP, 16, LINE, false));
        e.setBackground(states);
        e.setHighlightColor(accentAlpha(0x66));
        e.setGravity(Gravity.CENTER_VERTICAL);
        return e;
    }

    public static ScrollView scroll(Context ctx, View child) {
        ScrollView s = new ScrollView(ctx);
        s.setFillViewport(true);
        s.setSmoothScrollingEnabled(true);
        s.setBackgroundColor(BG);
        s.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        if (child != null) {
            s.addView(child, new ScrollView.LayoutParams(
                    ScrollView.LayoutParams.MATCH_PARENT,
                    ScrollView.LayoutParams.WRAP_CONTENT));
        }
        return s;
    }

    public static View spacer(Context ctx, int heightDp) {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, heightDp)));
        return v;
    }

    /** Kolom vertikal padding 20dp di atas latar BG. */
    public static LinearLayout column(Context ctx) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(ctx, 20);
        col.setPadding(pad, pad, pad, pad);
        col.setBackgroundColor(BG);
        return col;
    }

    /**
     * Baris sakelar: judul + subjudul di kiri, Switch framework di kanan
     * (tint ACCENT). Seluruh baris bisa diketuk untuk membalik sakelar,
     * target sentuh baris min 56dp. Listener dipasang sesudah nilai awal
     * agar tidak terpanggil saat baris dibangun.
     */
    public static void addSwitchRow(Context ctx, LinearLayout parent, String title,
                                    String subtitle, boolean checked,
                                    CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, 56));
        row.setPadding(0, dp(ctx, 8), 0, dp(ctx, 8));

        LinearLayout labels = new LinearLayout(ctx);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(text(ctx, title, 16, TEXT, true));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = text(ctx, subtitle, 13, MUTED, false);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(ctx, 2);
            labels.addView(sub, subLp);
        }
        row.addView(labels, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(ctx);
        sw.setContentDescription(title);
        sw.setShowText(false);
        sw.setMinHeight(dp(ctx, 48));
        sw.setMinimumHeight(dp(ctx, 48));
        sw.setMinWidth(dp(ctx, 56));
        sw.setPadding(dp(ctx, 12), 0, 0, 0);
        int[][] states = new int[][]{
                {android.R.attr.state_checked},
                {-android.R.attr.state_enabled},
                {}};
        sw.setThumbTintList(new ColorStateList(states,
                new int[]{ACCENT, MUTED, MUTED}));
        sw.setTrackTintList(new ColorStateList(states,
                new int[]{accentAlpha(0x80), LINE, LINE}));
        sw.setChecked(checked);
        if (listener != null) {
            sw.setOnCheckedChangeListener(listener);
        }
        row.addView(sw, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        row.setOnClickListener(v -> sw.toggle());
        parent.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    /** Garis pemisah tipis warna LINE, untuk dipakai di dalam kartu. */
    static View divider(Context ctx) {
        View v = new View(ctx);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 1)));
        lp.topMargin = dp(ctx, 4);
        lp.bottomMargin = dp(ctx, 4);
        v.setLayoutParams(lp);
        return v;
    }

    static LinearLayout.LayoutParams matchWrap(Context ctx, int bottomMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, bottomMarginDp);
        return lp;
    }
}
