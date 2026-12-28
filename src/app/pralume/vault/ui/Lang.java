package app.pralume.vault.ui;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;

/**
 * Pilihan bahasa aplikasi sejak versi pertama: id/en/es/pt/tr/vi.
 *
 * Satu penyimpanan preferensi tunggal untuk seluruh aplikasi:
 * prefs "pralume_settings", key "lang", default "id" (prefs yang sama
 * dengan SettingsStore, agar pilihan bahasa tidak pernah tersimpan di
 * berkas yang tidak dibaca).
 *
 * Kamus memakai teks-sumber Bahasa Indonesia sebagai kunci; t() mengembalikan
 * terjemahan bahasa aktif, atau teks sumber apa adanya bila bahasa aktif
 * Indonesia / teks tidak ada di kamus. Urutan tiap baris terjemahan:
 * en, es, pt, tr, vi.
 */
public final class Lang {

    public static final String[] CODES = {"id", "en", "es", "pt", "tr", "vi"};
    public static final String[] NAMES = {
            "Indonesia", "English", "Español", "Português", "Türkçe", "Tiếng Việt"};

    private static final String PREFS = "pralume_settings";
    private static final String KEY = "lang";
    private static final String DEFAULT_CODE = "id";

    private static final Map<String, String[]> DICT = buildDict();

    /** Cache kode bahasa: t() dipanggil ratusan kali saat layar dibangun. */
    private static volatile String cachedCode;

    private Lang() {
    }

    public static String code(Context ctx) {
        String cached = cachedCode;
        if (cached != null) {
            return cached;
        }
        if (ctx == null) {
            return DEFAULT_CODE;
        }
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String code = prefs.getString(KEY, DEFAULT_CODE);
            cachedCode = isValid(code) ? code : DEFAULT_CODE;
            return cachedCode;
        } catch (RuntimeException e) {
            return DEFAULT_CODE;
        }
    }

    public static void setCode(Context ctx, String code) {
        if (ctx == null || !isValid(code)) {
            return;
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, code).commit();
        cachedCode = code;
    }

    /** Terjemahkan teks-sumber Indonesia ke bahasa aktif. */
    public static String t(Context ctx, String indonesian) {
        if (indonesian == null) {
            return "";
        }
        String code = code(ctx);
        if (DEFAULT_CODE.equals(code)) {
            return indonesian;
        }
        String[] row = DICT.get(indonesian);
        if (row == null) {
            return indonesian;
        }
        int index = indexOf(code) - 1; // baris kamus mulai dari "en"
        if (index < 0 || index >= row.length) {
            return indonesian;
        }
        String translated = row[index];
        return (translated == null || translated.isEmpty()) ? indonesian : translated;
    }

    private static boolean isValid(String code) {
        return indexOf(code) >= 0;
    }

    private static int indexOf(String code) {
        if (code == null) {
            return -1;
        }
        for (int i = 0; i < CODES.length; i++) {
            if (CODES[i].equals(code)) {
                return i;
            }
        }
        return -1;
    }

    private static Map<String, String[]> buildDict() {
        Map<String, String[]> m = new HashMap<>();
        // en, es, pt, tr, vi
        put(m, "Profil",
                "Profile", "Perfil", "Perfil", "Profil", "Hồ sơ");
        put(m, "Semua profil",
                "All profiles", "Todos los perfiles", "Todos os perfis",
                "Tüm profiller", "Tất cả hồ sơ");
        put(m, "Profil baru",
                "New profile", "Nuevo perfil", "Novo perfil",
                "Yeni profil", "Hồ sơ mới");
        put(m, "+ Profil baru",
                "+ New profile", "+ Nuevo perfil", "+ Novo perfil",
                "+ Yeni profil", "+ Hồ sơ mới");
        put(m, "SESI PROFIL",
                "PROFILE SESSIONS", "SESIONES DE PERFIL", "SESSÕES DE PERFIL",
                "PROFİL OTURUMLARI", "PHIÊN HỒ SƠ");
        put(m, "LAINNYA",
                "OTHER", "OTROS", "OUTROS", "DİĞER", "KHÁC");
        put(m, "Keamanan & status perangkat",
                "Security & device status", "Seguridad y estado del dispositivo",
                "Segurança e estado do dispositivo", "Güvenlik ve cihaz durumu",
                "Bảo mật & trạng thái thiết bị");
        put(m, "Unduhan profil aktif",
                "Active profile downloads", "Descargas del perfil activo",
                "Downloads do perfil ativo", "Etkin profil indirmeleri",
                "Tải xuống của hồ sơ đang dùng");
        put(m, "Unduhan",
                "Downloads", "Descargas", "Downloads", "İndirmeler", "Tải xuống");
        put(m, "Buka",
                "Open", "Abrir", "Abrir", "Aç", "Mở");
        put(m, "Hapus",
                "Delete", "Eliminar", "Excluir", "Sil", "Xóa");
        put(m, "Batal",
                "Cancel", "Cancelar", "Cancelar", "İptal", "Hủy");
        put(m, "Buat",
                "Create", "Crear", "Criar", "Oluştur", "Tạo");
        put(m, "Nama profil",
                "Profile name", "Nombre del perfil", "Nome do perfil",
                "Profil adı", "Tên hồ sơ");
        put(m, "mis. Akun utama",
                "e.g. Main account", "ej. Cuenta principal", "ex. Conta principal",
                "örn. Ana hesap", "vd. Tài khoản chính");
        put(m, "Belum ada profil",
                "No profiles yet", "Aún no hay perfiles", "Ainda não há perfis",
                "Henüz profil yok", "Chưa có hồ sơ nào");
        put(m, "Buat profil pertama untuk mulai.",
                "Create your first profile to get started.",
                "Crea tu primer perfil para empezar.",
                "Crie seu primeiro perfil para começar.",
                "Başlamak için ilk profilinizi oluşturun.",
                "Tạo hồ sơ đầu tiên để bắt đầu.");
        put(m, "MODE SATU PROFIL",
                "SINGLE-PROFILE MODE", "MODO DE UN SOLO PERFIL",
                "MODO DE PERFIL ÚNICO", "TEK PROFİL MODU", "CHẾ ĐỘ MỘT HỒ SƠ");
        put(m, "WebView perangkat ini tidak mendukung profil terpisah. Perbarui Android System WebView / Chrome agar multi-akun terisolasi bisa dipakai.",
                "This device's WebView does not support separate profiles. Update Android System WebView / Chrome so isolated multi-account use is available.",
                "El WebView de este dispositivo no admite perfiles separados. Actualiza Android System WebView / Chrome para poder usar varias cuentas aisladas.",
                "O WebView deste dispositivo não suporta perfis separados. Atualize o Android System WebView / Chrome para usar várias contas isoladas.",
                "Bu cihazın WebView'ı ayrı profilleri desteklemiyor. Yalıtılmış çoklu hesap kullanımı için Android System WebView / Chrome'u güncelleyin.",
                "WebView của thiết bị này không hỗ trợ hồ sơ riêng biệt. Hãy cập nhật Android System WebView / Chrome để dùng nhiều tài khoản tách biệt.");
        put(m, "Bukan aplikasi resmi Meta dan tidak berafiliasi dengan Meta.",
                "Not an official Meta app and not affiliated with Meta.",
                "No es una aplicación oficial de Meta ni está afiliada a Meta.",
                "Não é um aplicativo oficial da Meta nem é afiliado à Meta.",
                "Resmi bir Meta uygulaması değildir ve Meta ile bağlantılı değildir.",
                "Không phải ứng dụng chính thức của Meta và không liên kết với Meta.");
        put(m, "Kunci aplikasi",
                "App lock", "Bloqueo de la aplicación", "Bloqueio do aplicativo",
                "Uygulama kilidi", "Khóa ứng dụng");
        put(m, "Biometrik / kredensial perangkat saat membuka aplikasi",
                "Biometrics / device credential when opening the app",
                "Biometría / credencial del dispositivo al abrir la aplicación",
                "Biometria / credencial do dispositivo ao abrir o aplicativo",
                "Uygulamayı açarken biyometri / cihaz kimliği",
                "Sinh trắc học / thông tin xác thực thiết bị khi mở ứng dụng");
        put(m, "Izin login Meta",
                "Meta login permission", "Permiso de inicio de sesión de Meta",
                "Permissão de login da Meta", "Meta giriş izni",
                "Quyền đăng nhập Meta");
        put(m, "Izinkan facebook.com & instagram.com di dalam profil",
                "Allow facebook.com & instagram.com inside the profile",
                "Permitir facebook.com e instagram.com dentro del perfil",
                "Permitir facebook.com e instagram.com dentro do perfil",
                "Profil içinde facebook.com ve instagram.com'a izin ver",
                "Cho phép facebook.com & instagram.com trong hồ sơ");
        put(m, "Catat domain",
                "Log domains", "Registrar dominios", "Registrar domínios",
                "Alan adlarını kaydet", "Ghi lại tên miền");
        put(m, "Hanya nama host, maks 200, untuk membuktikan rantai login",
                "Host names only, max 200, to prove the login chain",
                "Solo nombres de host, máx. 200, para comprobar la cadena de inicio de sesión",
                "Apenas nomes de host, máx. 200, para comprovar a cadeia de login",
                "Yalnızca ana bilgisayar adları, en fazla 200, giriş zincirini kanıtlamak için",
                "Chỉ tên máy chủ, tối đa 200, để chứng minh chuỗi đăng nhập");
        put(m, "Log domain",
                "Domain log", "Registro de dominios", "Registro de domínios",
                "Alan adı günlüğü", "Nhật ký tên miền");
        put(m, "Bersihkan log",
                "Clear log", "Borrar registro", "Limpar registro",
                "Günlüğü temizle", "Xóa nhật ký");
        put(m, "Bahasa",
                "Language", "Idioma", "Idioma", "Dil", "Ngôn ngữ");
        put(m, "Status perangkat",
                "Device status", "Estado del dispositivo", "Estado do dispositivo",
                "Cihaz durumu", "Trạng thái thiết bị");
        put(m, "Tingkat kompatibilitas",
                "Compatibility tier", "Nivel de compatibilidad",
                "Nível de compatibilidade", "Uyumluluk düzeyi", "Mức tương thích");
        put(m, "Versi Android",
                "Android version", "Versión de Android", "Versão do Android",
                "Android sürümü", "Phiên bản Android");
        put(m, "WebView",
                "WebView", "WebView", "WebView", "WebView", "WebView");
        put(m, "Multi-profil",
                "Multi-profile", "Perfiles múltiples", "Vários perfis",
                "Çoklu profil", "Nhiều hồ sơ");
        put(m, "Didukung",
                "Supported", "Compatible", "Suportado",
                "Destekleniyor", "Được hỗ trợ");
        put(m, "Tidak didukung",
                "Not supported", "No compatible", "Não suportado",
                "Desteklenmiyor", "Không được hỗ trợ");
        put(m, "Batas perlindungan",
                "Protection limits", "Límites de protección", "Limites de proteção",
                "Koruma sınırları", "Giới hạn bảo vệ");
        put(m, "Muat ulang",
                "Reload", "Recargar", "Recarregar", "Yenile", "Tải lại");
        put(m, "Kembali",
                "Back", "Atrás", "Voltar", "Geri", "Quay lại");
        put(m, "Terkunci",
                "Locked", "Bloqueado", "Bloqueado", "Kilitli", "Đã khóa");
        put(m, "Buka kunci",
                "Unlock", "Desbloquear", "Desbloquear", "Kilidi aç", "Mở khóa");
        put(m, "Hapus profil ini?",
                "Delete this profile?", "¿Eliminar este perfil?",
                "Excluir este perfil?", "Bu profil silinsin mi?", "Xóa hồ sơ này?");
        put(m, "Sesi dan unduhan profil ini akan dihapus dari perangkat.",
                "This profile's session and downloads will be deleted from the device.",
                "La sesión y las descargas de este perfil se eliminarán del dispositivo.",
                "A sessão e os downloads deste perfil serão excluídos do dispositivo.",
                "Bu profilin oturumu ve indirmeleri cihazdan silinecek.",
                "Phiên và các tệp tải xuống của hồ sơ này sẽ bị xóa khỏi thiết bị.");
        put(m, "Belum ada unduhan di profil ini.",
                "No downloads in this profile yet.",
                "Aún no hay descargas en este perfil.",
                "Ainda não há downloads neste perfil.",
                "Bu profilde henüz indirme yok.",
                "Chưa có tệp tải xuống nào trong hồ sơ này.");
        put(m, "Pilih profil dulu.",
                "Choose a profile first.", "Elige primero un perfil.",
                "Escolha um perfil primeiro.", "Önce bir profil seçin.",
                "Hãy chọn một hồ sơ trước.");
        put(m, "Buka di luar Privat Muse?",
                "Open outside Privat Muse?", "¿Abrir fuera de Privat Muse?",
                "Abrir fora do Privat Muse?", "Privat Muse dışında açılsın mı?",
                "Mở bên ngoài Privat Muse?");
        put(m, "Tautan ini dibuka di browser sistem.",
                "This link will open in the system browser.",
                "Este enlace se abrirá en el navegador del sistema.",
                "Este link será aberto no navegador do sistema.",
                "Bu bağlantı sistem tarayıcısında açılacak.",
                "Liên kết này sẽ mở trong trình duyệt hệ thống.");
        put(m, "Profil aktif",
                "Active profile", "Perfil activo", "Perfil ativo",
                "Etkin profil", "Hồ sơ đang hoạt động");
        put(m, "Ketuk untuk membuka sesi profil ini.",
                "Tap to open this profile session.",
                "Toca para abrir la sesión de este perfil.",
                "Toque para abrir a sessão deste perfil.",
                "Bu profil oturumunu açmak için dokunun.",
                "Chạm để mở phiên của hồ sơ này.");
        // String tambahan yang benar-benar dipakai layar-layar ui.
        put(m, "Sesi terpisah untuk tiap akun muse.ai.",
                "A separate session for each muse.ai account.",
                "Una sesión separada para cada cuenta de muse.ai.",
                "Uma sessão separada para cada conta muse.ai.",
                "Her muse.ai hesabı için ayrı bir oturum.",
                "Một phiên riêng cho mỗi tài khoản muse.ai.");
        put(m, "Profil baru tidak tersedia dalam mode satu profil.",
                "New profiles are unavailable in single-profile mode.",
                "Los perfiles nuevos no están disponibles en el modo de un solo perfil.",
                "Novos perfis não estão disponíveis no modo de perfil único.",
                "Tek profil modunda yeni profil kullanılamaz.",
                "Không thể tạo hồ sơ mới trong chế độ một hồ sơ.");
        put(m, "Status perangkat dan pengaturan perlindungan.",
                "Device status and protection settings.",
                "Estado del dispositivo y ajustes de protección.",
                "Estado do dispositivo e configurações de proteção.",
                "Cihaz durumu ve koruma ayarları.",
                "Trạng thái thiết bị và cài đặt bảo vệ.");
        put(m, "Belum ada log domain.",
                "No domain log yet.", "Aún no hay registro de dominios.",
                "Ainda não há registro de domínios.",
                "Henüz alan adı günlüğü yok.", "Chưa có nhật ký tên miền.");
        put(m, "Hanya nama host yang dicatat, tanpa URL lengkap atau isi halaman.",
                "Only host names are recorded, never full URLs or page content.",
                "Solo se registran nombres de host, nunca URL completas ni contenido de páginas.",
                "Apenas nomes de host são registrados, nunca URLs completas ou conteúdo de páginas.",
                "Yalnızca ana bilgisayar adları kaydedilir; tam URL veya sayfa içeriği asla kaydedilmez.",
                "Chỉ ghi lại tên máy chủ, không bao giờ ghi URL đầy đủ hay nội dung trang.");
        put(m, "Kunci aplikasi adalah gerbang akses, bukan enkripsi atas cookie atau data WebView.",
                "The app lock is an access gate, not encryption of cookies or WebView data.",
                "El bloqueo de la aplicación es una puerta de acceso, no un cifrado de cookies ni de datos de WebView.",
                "O bloqueio do aplicativo é uma barreira de acesso, não criptografia de cookies ou dados do WebView.",
                "Uygulama kilidi bir erişim kapısıdır; çerezlerin veya WebView verilerinin şifrelenmesi değildir.",
                "Khóa ứng dụng là cổng truy cập, không phải mã hóa cookie hay dữ liệu WebView.");
        put(m, "Tanpa proxy, spoofing lokasi, atau penyamaran User-Agent. Alamat IP dan lokasi jaringan tetap apa adanya.",
                "No proxy, location spoofing, or User-Agent disguise. Your IP address and network location remain as they are.",
                "Sin proxy, suplantación de ubicación ni disfraz de User-Agent. Tu dirección IP y ubicación de red permanecen como están.",
                "Sem proxy, falsificação de localização ou disfarce de User-Agent. Seu endereço IP e localização de rede permanecem como estão.",
                "Proxy, konum sahteciliği veya User-Agent gizleme yok. IP adresiniz ve ağ konumunuz olduğu gibi kalır.",
                "Không proxy, không giả mạo vị trí, không ngụy trang User-Agent. Địa chỉ IP và vị trí mạng của bạn giữ nguyên.");
        put(m, "Unduhan berjalan tanpa cookie sesi, jadi berkas yang butuh login bisa gagal di server.",
                "Downloads run without session cookies, so files that require login may fail on the server.",
                "Las descargas se realizan sin cookies de sesión, por lo que los archivos que requieren iniciar sesión pueden fallar en el servidor.",
                "Os downloads ocorrem sem cookies de sessão, então arquivos que exigem login podem falhar no servidor.",
                "İndirmeler oturum çerezleri olmadan yapılır; bu yüzden giriş gerektiren dosyalar sunucuda başarısız olabilir.",
                "Tệp được tải xuống mà không có cookie phiên, nên các tệp cần đăng nhập có thể thất bại trên máy chủ.");
        put(m, "Tidak ada notifikasi push seperti aplikasi resmi.",
                "There are no push notifications like in the official app.",
                "No hay notificaciones push como en la aplicación oficial.",
                "Não há notificações push como no aplicativo oficial.",
                "Resmi uygulamadaki gibi anlık bildirim yoktur.",
                "Không có thông báo đẩy như ứng dụng chính thức.");
        put(m, "Aplikasi tidak menyimpan kata sandi, cookie, token, atau OTP; sesi hidup di profil WebView masing-masing.",
                "The app does not store passwords, cookies, tokens, or OTPs; sessions live in each WebView profile.",
                "La aplicación no guarda contraseñas, cookies, tokens ni OTP; las sesiones viven en cada perfil de WebView.",
                "O aplicativo não armazena senhas, cookies, tokens ou OTPs; as sessões vivem em cada perfil do WebView.",
                "Uygulama parola, çerez, token veya OTP saklamaz; oturumlar her WebView profilinde yaşar.",
                "Ứng dụng không lưu mật khẩu, cookie, token hay OTP; phiên nằm trong từng hồ sơ WebView.");
        put(m, "Tidak diketahui",
                "Unknown", "Desconocido", "Desconhecido", "Bilinmiyor", "Không rõ");
        put(m, "Pengaturan",
                "Settings", "Ajustes", "Configurações", "Ayarlar", "Cài đặt");
        put(m, "Berkas unduhan profil ini.",
                "Download files for this profile.",
                "Archivos descargados de este perfil.",
                "Arquivos baixados deste perfil.",
                "Bu profilin indirilen dosyaları.",
                "Các tệp tải xuống của hồ sơ này.");
        put(m, "Tema",
                "Theme", "Tema", "Tema", "Tema", "Chủ đề");
        put(m, "Pilih tema warna aplikasi. Biru adalah warna bawaan.",
                "Choose the app color theme. Blue is the default.",
                "Elige el tema de color de la aplicación. El azul es el predeterminado.",
                "Escolha o tema de cores do aplicativo. O azul é o padrão.",
                "Uygulama renk temasını seçin. Varsayılan renk mavidir.",
                "Chọn chủ đề màu của ứng dụng. Màu xanh dương là mặc định.");
        put(m, "Biru Samudra",
                "Ocean Blue", "Azul océano", "Azul oceano",
                "Okyanus Mavisi", "Xanh đại dương");
        put(m, "Ungu Nebula",
                "Nebula Purple", "Púrpura nebulosa", "Roxo nebulosa",
                "Nebula Moru", "Tím tinh vân");
        put(m, "Hijau Zamrud",
                "Emerald Green", "Verde esmeralda", "Verde esmeralda",
                "Zümrüt Yeşili", "Xanh ngọc lục bảo");
        put(m, "Merah Rubi",
                "Ruby Red", "Rojo rubí", "Vermelho rubi",
                "Yakut Kırmızısı", "Đỏ hồng ngọc");
        put(m, "Putih Salju",
                "Snow White", "Blanco nieve", "Branco neve",
                "Kar Beyazı", "Trắng tuyết");
        put(m, "Menu",
                "Menu", "Menú", "Menu", "Menü", "Menu");
        put(m, "Edit",
                "Edit", "Editar", "Editar", "Düzenle", "Chỉnh sửa");
        put(m, "Simpan",
                "Save", "Guardar", "Salvar", "Kaydet", "Lưu");
        put(m, "Nama profil tidak boleh kosong.",
                "Profile name must not be empty.",
                "El nombre del perfil no puede estar vacío.",
                "O nome do perfil não pode ficar vazio.",
                "Profil adı boş olamaz.",
                "Tên hồ sơ không được để trống.");
        put(m, "Profil diperbarui.",
                "Profile updated.", "Perfil actualizado.", "Perfil atualizado.",
                "Profil güncellendi.", "Đã cập nhật hồ sơ.");
        put(m, "Cari di halaman",
                "Find in page", "Buscar en la página", "Localizar na página",
                "Sayfada bul", "Tìm trong trang");
        put(m, "Cari profil",
                "Search profiles", "Buscar perfiles", "Pesquisar perfis",
                "Profil ara", "Tìm hồ sơ");
        put(m, "Aktif",
                "Active", "Activo", "Ativo",
                "Etkin", "Đang hoạt động");
        put(m, "Hangat",
                "Warm", "Caliente", "Aquecido",
                "Sıcak", "Đang ấm");
        put(m, "Dingin",
                "Cold", "Frío", "Frio",
                "Soğuk", "Đang nguội");
        put(m, "Terakhir dibuka",
                "Last opened", "Última apertura", "Última abertura",
                "Son açılma", "Mở lần cuối");
        put(m, "Belum pernah dibuka",
                "Never opened", "Nunca abierto", "Nunca aberto",
                "Hiç açılmadı", "Chưa từng mở");
        put(m, "Sematkan",
                "Pin", "Fijar", "Fixar",
                "Sabitle", "Ghim");
        put(m, "Disematkan",
                "Pinned", "Fijado", "Fixado",
                "Sabitlendi", "Đã ghim");
        put(m, "Mode baterai",
                "Battery mode", "Modo de batería", "Modo de bateria",
                "Pil modu", "Chế độ pin");
        put(m, "Irit",
                "Saver", "Ahorro", "Econômico",
                "Tasarruf", "Tiết kiệm");
        put(m, "Seimbang",
                "Balanced", "Equilibrado", "Equilibrado",
                "Dengeli", "Cân bằng");
        put(m, "Performa",
                "Performance", "Rendimiento", "Desempenho",
                "Performans", "Hiệu năng");
        put(m, "Buka profil terakhir otomatis",
                "Open last profile automatically", "Abrir el último perfil automáticamente", "Abrir o último perfil automaticamente",
                "Son profili otomatik aç", "Tự động mở hồ sơ gần nhất");
        put(m, "Saat aplikasi dibuka",
                "When the app opens", "Al abrir la aplicación", "Ao abrir o aplicativo",
                "Uygulama açıldığında", "Khi mở ứng dụng");
        put(m, "Pulihkan halaman terakhir",
                "Restore last page", "Restaurar la última página", "Restaurar a última página",
                "Son sayfayı geri yükle", "Khôi phục trang gần nhất");
        put(m, "Hanya path muse.ai, tanpa query atau token",
                "Only the muse.ai path, no query or token", "Solo la ruta de muse.ai, sin consulta ni token", "Apenas o caminho do muse.ai, sem consulta nem token",
                "Yalnızca muse.ai yolu, sorgu veya token yok", "Chỉ đường dẫn muse.ai, không truy vấn hay token");
        put(m, "Zoom teks profil aktif",
                "Active profile text zoom", "Zoom de texto del perfil activo", "Zoom de texto do perfil ativo",
                "Etkin profil metin yakınlaştırması", "Thu phóng văn bản hồ sơ đang hoạt động");
        put(m, "Tentang & diagnostik",
                "About & diagnostics", "Acerca de y diagnóstico", "Sobre e diagnóstico",
                "Hakkında ve tanılama", "Giới thiệu & chẩn đoán");
        put(m, "Salin laporan diagnostik",
                "Copy diagnostic report", "Copiar informe de diagnóstico", "Copiar relatório de diagnóstico",
                "Tanılama raporunu kopyala", "Sao chép báo cáo chẩn đoán");
        put(m, "Laporan diagnostik disalin.",
                "Diagnostic report copied.", "Informe de diagnóstico copiado.", "Relatório de diagnóstico copiado.",
                "Tanılama raporu kopyalandı.", "Đã sao chép báo cáo chẩn đoán.");
        put(m, "Riwayat profil aktif",
                "Active profile history", "Historial del perfil activo", "Histórico do perfil ativo",
                "Etkin profil geçmişi", "Lịch sử hồ sơ đang hoạt động");
        put(m, "Riwayat",
                "History", "Historial", "Histórico",
                "Geçmiş", "Lịch sử");
        put(m, "Bersihkan riwayat",
                "Clear history", "Borrar historial", "Limpar histórico",
                "Geçmişi temizle", "Xóa lịch sử");
        put(m, "Belum ada riwayat di sesi ini.",
                "No history in this session yet.", "Aún no hay historial en esta sesión.", "Ainda não há histórico nesta sessão.",
                "Bu oturumda henüz geçmiş yok.", "Chưa có lịch sử trong phiên này.");
        put(m, "Bagikan",
                "Share", "Compartir", "Compartilhar",
                "Paylaş", "Chia sẻ");
        put(m, "Sedang diunduh",
                "Downloading", "Descargando", "Baixando",
                "İndiriliyor", "Đang tải xuống");
        put(m, "Total unduhan profil ini",
                "Total downloads in this profile", "Total de descargas en este perfil", "Total de downloads neste perfil",
                "Bu profildeki toplam indirme", "Tổng tải xuống trong hồ sơ này");
        put(m, "Halaman gagal dimuat",
                "Page failed to load", "La página no se pudo cargar", "A página não carregou",
                "Sayfa yüklenemedi", "Trang không tải được");
        put(m, "Coba lagi",
                "Try again", "Intentar de nuevo", "Tentar novamente",
                "Tekrar dene", "Thử lại");
        put(m, "Periksa koneksi internet, lalu coba lagi. Halaman akan dimuat ulang otomatis saat koneksi kembali.",
                "Check your internet connection, then try again. The page reloads automatically when the connection returns.", "Revisa tu conexión a internet e inténtalo de nuevo. La página se recargará automáticamente cuando vuelva la conexión.", "Verifique sua conexão com a internet e tente novamente. A página recarrega automaticamente quando a conexão voltar.",
                "İnternet bağlantınızı kontrol edip tekrar deneyin. Bağlantı geri geldiğinde sayfa otomatik yenilenir.", "Kiểm tra kết nối internet rồi thử lại. Trang sẽ tự tải lại khi có kết nối.");
        put(m, "Tidak ditemukan",
                "Not found", "No encontrado", "Não encontrado",
                "Bulunamadı", "Không tìm thấy");
        put(m, "Tutup",
                "Close", "Cerrar", "Fechar",
                "Kapat", "Đóng");
        put(m, "WebRTC diblokir. IP lokal tidak bocor ke halaman.",
                "WebRTC blocked. Your local IP does not leak to pages.",
                "WebRTC bloqueado. Tu IP local no se filtra a las páginas.",
                "WebRTC bloqueado. Seu IP local não vaza para as páginas.",
                "WebRTC engellendi. Yerel IP'niz sayfalara sızmaz.",
                "Đã chặn WebRTC. IP cục bộ của bạn không rò rỉ vào trang.");
        put(m, "WebRTC diizinkan untuk panggilan di halaman web.",
                "WebRTC allowed for calls in web pages.",
                "WebRTC permitido para llamadas en páginas web.",
                "WebRTC permitido para chamadas em páginas web.",
                "Web sayfalarındaki aramalar için WebRTC'ye izin verildi.",
                "Đã cho phép WebRTC cho cuộc gọi trên trang web.");
        put(m, "Koneksi tidak stabil, mencoba lagi…",
                "Unstable connection, retrying…",
                "Conexión inestable, reintentando…",
                "Conexão instável, tentando novamente…",
                "Bağlantı kararsız, yeniden deneniyor…",
                "Kết nối không ổn định, đang thử lại…");
        put(m, "Koneksi lambat, halaman tetap dimuat…",
                "Slow connection, page is still loading…",
                "Conexión lenta, la página sigue cargando…",
                "Conexão lenta, a página continua carregando…",
                "Bağlantı yavaş, sayfa yüklenmeye devam ediyor…",
                "Kết nối chậm, trang vẫn đang tải…");
        put(m, "Koneksi terputus. Halaman dari cache tetap bisa dibuka.",
                "Connection lost. Cached pages can still be opened.",
                "Conexión perdida. Las páginas en caché aún se pueden abrir.",
                "Conexão perdida. Páginas em cache ainda podem ser abertas.",
                "Bağlantı koptu. Önbellekteki sayfalar hâlâ açılabilir.",
                "Mất kết nối. Trang đã lưu trong bộ nhớ đệm vẫn mở được.");
        put(m, "Blokir WebRTC",
                "Block WebRTC", "Bloquear WebRTC", "Bloquear WebRTC",
                "WebRTC'yi engelle", "Chặn WebRTC");
        put(m, "IP lokal WiFi/HP tidak bocor ke halaman; panggilan suara/video di halaman web tidak jalan",
                "Local WiFi/phone IP does not leak to pages; voice/video calls in web pages will not work",
                "La IP local del WiFi/teléfono no se filtra a las páginas; las llamadas de voz/video en páginas web no funcionarán",
                "O IP local do Wi-Fi/celular não vaza para as páginas; chamadas de voz/vídeo em páginas web não funcionarão",
                "Yerel WiFi/telefon IP'si sayfalara sızmaz; web sayfalarındaki sesli/görüntülü aramalar çalışmaz",
                "IP WiFi/điện thoại cục bộ không rò rỉ vào trang; cuộc gọi thoại/video trên trang web sẽ không hoạt động");
        put(m, "Browser Privat Muse",
                "Private Muse Browser", "Navegador privado de Muse", "Navegador privado do Muse",
                "Muse özel tarayıcı", "Trình duyệt Muse riêng tư");
        put(m, "Lepas sematan",
                "Unpin", "Desfijar", "Desafixar",
                "Sabitlemeyi kaldır", "Bỏ ghim");
        put(m, "Catatan rilis",
                "Release notes", "Notas de la versión", "Notas de lançamento",
                "Sürüm notları", "Ghi chú phát hành");
        put(m, "Salin laporan crash",
                "Copy crash report", "Copiar informe de fallos", "Copiar relatório de falha",
                "Çökme raporunu kopyala", "Sao chép báo cáo sự cố");
        put(m, "Laporan crash disalin.",
                "Crash report copied.", "Informe de fallos copiado.", "Relatório de falha copiado.",
                "Çökme raporu kopyalandı.", "Đã sao chép báo cáo sự cố.");
        put(m, "Tidak ada laporan crash tersimpan.",
                "No saved crash report.", "No hay informe de fallos guardado.", "Nenhum relatório de falha salvo.",
                "Kayıtlı çökme raporu yok.", "Không có báo cáo sự cố đã lưu.");
        put(m, "Profil sebelumnya",
                "Previous profile", "Perfil anterior", "Perfil anterior",
                "Önceki profil", "Hồ sơ trước");
        put(m, "Belum ada profil sebelumnya.",
                "No previous profile yet.", "Aún no hay perfil anterior.", "Ainda não há perfil anterior.",
                "Henüz önceki profil yok.", "Chưa có hồ sơ trước.");
        put(m, "Settings",
                "Settings", "Ajustes", "Configurações",
                "Ayarlar", "Cài đặt");
        put(m, "Logs",
                "Logs", "Registros", "Registros",
                "Kayıtlar", "Nhật ký");
        put(m, "Riwayat halaman dan catatan domain profil aktif.",
                "Page history and domain log of the active profile.",
                "Historial de páginas y registro de dominios del perfil activo.",
                "Histórico de páginas e registro de domínios do perfil ativo.",
                "Etkin profilin sayfa geçmişi ve alan adı kaydı.",
                "Lịch sử trang và nhật ký tên miền của hồ sơ đang hoạt động.");
        put(m, "Foto profil",
                "Profile photo", "Foto de perfil", "Foto de perfil",
                "Profil fotoğrafı", "Ảnh hồ sơ");
        put(m, "Pilih foto dari galeri",
                "Choose photo from gallery", "Elegir foto de la galería", "Escolher foto da galeria",
                "Galeriden fotoğraf seç", "Chọn ảnh từ thư viện");
        put(m, "Hapus foto",
                "Remove photo", "Quitar foto", "Remover foto",
                "Fotoğrafı kaldır", "Xóa ảnh");
        put(m, "Foto profil diperbarui.",
                "Profile photo updated.", "Foto de perfil actualizada.", "Foto de perfil atualizada.",
                "Profil fotoğrafı güncellendi.", "Đã cập nhật ảnh hồ sơ.");
        put(m, "Foto profil dihapus.",
                "Profile photo removed.", "Foto de perfil eliminada.", "Foto de perfil removida.",
                "Profil fotoğrafı kaldırıldı.", "Đã xóa ảnh hồ sơ.");
        put(m, "Gagal membaca foto itu.",
                "Could not read that photo.", "No se pudo leer esa foto.", "Não foi possível ler essa foto.",
                "Bu fotoğraf okunamadı.", "Không đọc được ảnh đó.");
        put(m, "Layanan Google di dalam aplikasi",
                "Google services inside the app", "Servicios de Google dentro de la aplicación", "Serviços do Google dentro do aplicativo",
                "Uygulama içinde Google hizmetleri", "Dịch vụ Google trong ứng dụng");
        put(m, "Gmail, Drive, Docs, YouTube, dan login Google tetap di profil ini",
                "Gmail, Drive, Docs, YouTube, and Google sign-in stay in this profile", "Gmail, Drive, Docs, YouTube y el acceso de Google permanecen en este perfil", "Gmail, Drive, Docs, YouTube e o login do Google ficam neste perfil",
                "Gmail, Drive, Docs, YouTube ve Google girişi bu profilde kalır", "Gmail, Drive, Docs, YouTube và đăng nhập Google ở trong hồ sơ này");
        put(m, "Google",
                "Google", "Google", "Google",
                "Google", "Google");
        put(m, "Berkas",
                "File", "Archivo", "Arquivo", "Dosya", "Tệp");
        put(m, "sisa",
                "left", "restante", "restante", "kalan", "còn lại");
        put(m, "Mengunduh",
                "Downloading", "Descargando", "Baixando",
                "İndiriliyor", "Đang tải xuống");
        put(m, "Unduhan dibatalkan",
                "Download cancelled", "Descarga cancelada",
                "Download cancelado", "İndirme iptal edildi",
                "Đã hủy tải xuống");
        put(m, "Sudah ada di Download/Privat Muse",
                "Already in Download/Privat Muse",
                "Ya está en Download/Privat Muse",
                "Já está em Download/Privat Muse",
                "Zaten Download/Privat Muse klasöründe",
                "Đã có trong Download/Privat Muse");
        put(m, "Izinkan Privat Muse memasang aplikasi, lalu ketuk Buka lagi.",
                "Allow Privat Muse to install apps, then tap Open again.",
                "Permite que Privat Muse instale aplicaciones y toca Abrir otra vez.",
                "Permita que o Privat Muse instale aplicativos e toque em Abrir novamente.",
                "Privat Muse uygulamasının uygulama yüklemesine izin verin, sonra tekrar Aç'a dokunun.",
                "Hãy cho phép Privat Muse cài đặt ứng dụng, rồi chạm Mở lại.");
        put(m, "Unduhan selesai",
                "Download finished", "Descarga finalizada",
                "Download concluído", "İndirme tamamlandı",
                "Tải xuống hoàn tất");
        put(m, "Ketuk Simpan ke HP untuk menyalinnya ke Download.",
                "Tap Save to phone to copy it to Download.",
                "Toca Guardar en el teléfono para copiarlo a Descargas.",
                "Toque em Salvar no celular para copiar para Downloads.",
                "Download klasörüne kopyalamak için Telefona kaydet'e dokun.",
                "Chạm Lưu vào điện thoại để sao chép vào Download.");
        put(m, "Hasil unduhan tetap di sini; tekan Simpan ke HP untuk menyalinnya ke folder Download/Privat Muse.",
                "Downloads stay here; tap Save to phone to copy them to the Download/Privat Muse folder.",
                "Las descargas se quedan aquí; toca Guardar en el teléfono para copiarlas a la carpeta Download/Privat Muse.",
                "Os downloads ficam aqui; toque em Salvar no celular para copiá-los para a pasta Download/Privat Muse.",
                "İndirilenler burada kalır; Download/Privat Muse klasörüne kopyalamak için Telefona kaydet'e dokun.",
                "Tệp tải xuống ở lại đây; chạm Lưu vào điện thoại để sao chép vào thư mục Download/Privat Muse.");
        put(m, "Unduhan memakai cookie sesi profil ini hanya saat mengunduh (tidak disimpan atau ditampilkan aplikasi); salinan ke Download/Privat Muse hanya saat kamu menekan Simpan ke HP.",
                "Downloads use this profile's session cookie only while downloading (never stored or shown by the app); a copy goes to Download/Privat Muse only when you tap Save to phone.",
                "Las descargas usan la cookie de sesión de este perfil solo al descargar (la app nunca la guarda ni la muestra); la copia va a Download/Privat Muse solo cuando tocas Guardar en el teléfono.",
                "Os downloads usam o cookie de sessão deste perfil apenas durante o download (o app nunca o guarda nem o mostra); a cópia vai para Download/Privat Muse apenas quando você toca em Salvar no celular.",
                "İndirmeler bu profilin oturum çerezini yalnızca indirme sırasında kullanır (uygulama asla saklamaz veya göstermez); kopya, yalnızca Telefona kaydet'e dokunduğunda Download/Privat Muse klasörüne gider.",
                "Tải xuống chỉ dùng cookie phiên của hồ sơ này khi đang tải (ứng dụng không bao giờ lưu hay hiển thị); bản sao chỉ vào Download/Privat Muse khi bạn chạm Lưu vào điện thoại.");
        put(m, "Simpan ke HP",
                "Save to phone", "Guardar en el teléfono", "Salvar no celular",
                "Telefona kaydet", "Lưu vào điện thoại");
        put(m, "Tersimpan di Download/Privat Muse",
                "Saved to Download/Privat Muse", "Guardado en Download/Privat Muse", "Salvo em Download/Privat Muse",
                "Download/Privat Muse klasörüne kaydedildi", "Đã lưu vào Download/Privat Muse");
        put(m, "Hasil unduhan juga disalin ke folder Download/Privat Muse di HP.",
                "Downloads are also copied to the Download/Privat Muse folder on your phone.", "Las descargas también se copian a la carpeta Download/Privat Muse del teléfono.", "Os downloads também são copiados para a pasta Download/Privat Muse do celular.",
                "İndirmeler telefondaki Download/Privat Muse klasörüne de kopyalanır.", "Tệp tải xuống cũng được sao chép vào thư mục Download/Privat Muse trên điện thoại.");
        put(m, "Unduhan memakai cookie sesi profil ini hanya saat mengunduh (tidak disimpan atau ditampilkan aplikasi) dan salinannya disimpan di Download/Privat Muse.",
                "Downloads use this profile's session cookie only while downloading (never stored or shown by the app) and a copy is saved to Download/Privat Muse.", "Las descargas usan la cookie de sesión de este perfil solo durante la descarga (la app nunca la guarda ni la muestra) y una copia se guarda en Download/Privat Muse.", "Os downloads usam o cookie de sessão deste perfil apenas durante o download (nunca armazenado ou exibido pelo app) e uma cópia é salva em Download/Privat Muse.",
                "İndirmeler bu profilin oturum çerezini yalnızca indirme sırasında kullanır (uygulama asla saklamaz veya göstermez) ve bir kopya Download/Privat Muse klasörüne kaydedilir.", "Tải xuống chỉ dùng cookie phiên của hồ sơ này trong lúc tải (ứng dụng không bao giờ lưu hay hiển thị) và một bản sao được lưu vào Download/Privat Muse.");
        return m;
    }

    private static void put(Map<String, String[]> m, String source,
                            String en, String es, String pt, String tr, String vi) {
        m.put(source, new String[]{en, es, pt, tr, vi});
    }
}
