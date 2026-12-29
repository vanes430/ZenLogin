package com.github.vanes430.zenlogin.config;

import com.github.vanes430.zenlogin.security.PasswordHasher;
import dev.dejvokep.boostedyaml.YamlDocument;
import dev.dejvokep.boostedyaml.dvs.versioning.BasicVersioning;
import dev.dejvokep.boostedyaml.settings.dumper.DumperSettings;
import dev.dejvokep.boostedyaml.settings.general.GeneralSettings;
import dev.dejvokep.boostedyaml.settings.loader.LoaderSettings;
import dev.dejvokep.boostedyaml.settings.updater.UpdaterSettings;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

public final class ZenConfig {

    private final Path configPath;
    private final Path messagesPath;
    private final Path badPasswordsPath;

    public String authServer = "auth";
    public String lobbyServer = "survival";
    public boolean dialogEnabled = true;
    public boolean debug = false;
    public int minPasswordLength = 6;
    public String hashAlgorithm = "SHA-512";
    public int loginTimeoutSeconds = 60;
    public int maxLoginAttempts = 3;
    public int banLevel2Seconds = 60;
    public int banLevel3Seconds = 3600;
    public int ipSessionSeconds = 180;
    public int maxAccountsPerIp = 2;
    public volatile Set<String> badPasswords = Set.of(
        "123456", "1234567", "12345678", "123456789", "1234567890",
        "654321", "111111", "000000", "222222", "123123", "112233",
        "password", "password1", "password123", "pass123", "qwerty",
        "qwerty123", "asdfgh", "zxcvbn", "abcdef", "letmein",
        "welcome", "monkey", "dragon", "minecraft", "admin123",
        "nervasmp", "indonesia", "rahasia"
    );

    public String prefix = "<aqua><bold>ɴᴇʀᴠᴀsᴍᴘ</bold></aqua> <dark_gray>┃</dark_gray> <gold>ʟᴏɢɪɴ</gold> <dark_gray>»</dark_gray> ";
    public String promptLogin = "<gray>Silahkan</gray> <green>/login <password></green> <gray>atau</gray> <yellow>/register <password> <ulangi></yellow>";
    public String autoLoginPremium = "<green>Auto-login premium berhasil! Selamat datang kembali.</green>";
    public String autoLoginSession = "<green>Auto-login sesi IP berhasil! Selamat datang kembali.</green>";
    public String kickTimeout = "<red>Waktu login habis! Silahkan masuk kembali.</red>";
    public String kickWrongPassword = "<red>Terlalu banyak percobaan password salah!</red>";
    public String kickBanned = "<red>IP kamu diblokir sementara selama <white>{time}</white> karena terlalu banyak salah password.</red>";
    public String kickMaxIp = "<red>Batas maksimal <white>{max}</white> akun aktif per IP telah tercapai!</red>";
    public String kickDisconnect = "<aqua><bold>ɴᴇʀᴠᴀsᴍᴘ</bold></aqua>\n\n<gray>Kamu keluar dari layar autentikasi.</gray>";
    public String kickPremiumEnabled = "<aqua><bold>ɴᴇʀᴠᴀsᴍᴘ</bold></aqua>\n\n<gold>Mode Premium berhasil diaktifkan!</gold>\n<gray>Silakan masuk ulang untuk verifikasi akun Mojang.</gray>";
    public String errPasswordEmpty = "<red>Password tidak boleh kosong!</red>";
    public String errConfirmEmpty = "<red>Konfirmasi password tidak boleh kosong!</red>";
    public String errPasswordShort = "<red>Password minimal {min} karakter!</red>";
    public String errPasswordMismatch = "<red>Konfirmasi password tidak sama!</red>";
    public String errPasswordWeak = "<red>Password terlalu mudah ditebak! Gunakan kombinasi yang lebih kuat.</red>";
    public String errPasswordWrong = "<red>Password salah! Sisa <white>{remaining}</white> percobaan.</red>";
    public String errPremiumConfirm = "<red>Centang konfirmasi terlebih dahulu jika ingin mengaktifkan mode premium.</red>";

    public ZenConfig(Path dataDirectory) {
        this.configPath = dataDirectory.resolve("config.yml");
        this.messagesPath = dataDirectory.resolve("messages.yml");
        this.badPasswordsPath = dataDirectory.resolve("bad-passwords.txt");
    }

    public void load() throws IOException {
        Files.createDirectories(configPath.getParent());

        YamlDocument cfg = loadDoc(configPath, "/config.yml");
        authServer = cfg.getString("auth-server", authServer);
        lobbyServer = cfg.getString("lobby-server", lobbyServer);
        dialogEnabled = cfg.getBoolean("dialog-enabled", dialogEnabled);
        debug = cfg.getBoolean("debug", debug);
        minPasswordLength = cfg.getInt("min-password-length", minPasswordLength);
        hashAlgorithm = cfg.getString("hash-algorithm", hashAlgorithm);
        PasswordHasher.setAlgorithm(hashAlgorithm);
        loginTimeoutSeconds = cfg.getInt("login-timeout-seconds", loginTimeoutSeconds);
        maxLoginAttempts = cfg.getInt("max-login-attempts", maxLoginAttempts);
        banLevel2Seconds = cfg.getInt("ban-level-2-seconds", banLevel2Seconds);
        banLevel3Seconds = cfg.getInt("ban-level-3-seconds", banLevel3Seconds);
        ipSessionSeconds = cfg.getInt("ip-session-seconds", ipSessionSeconds);
        maxAccountsPerIp = cfg.getInt("max-accounts-per-ip", maxAccountsPerIp);
        loadBadPasswords();

        YamlDocument msg = loadDoc(messagesPath, "/messages.yml");
        prefix = msg.getString("prefix", prefix);
        promptLogin = msg.getString("prompt-login", promptLogin);
        autoLoginPremium = msg.getString("auto-login-premium", autoLoginPremium);
        autoLoginSession = msg.getString("auto-login-session", autoLoginSession);
        kickTimeout = msg.getString("kick-timeout", kickTimeout);
        kickWrongPassword = msg.getString("kick-wrong-password", kickWrongPassword);
        kickBanned = msg.getString("kick-banned", kickBanned);
        kickMaxIp = msg.getString("kick-max-ip", kickMaxIp);
        kickDisconnect = msg.getString("kick-disconnect", kickDisconnect);
        kickPremiumEnabled = msg.getString("kick-premium-enabled", kickPremiumEnabled);
        errPasswordEmpty = msg.getString("errors.password-empty", errPasswordEmpty);
        errConfirmEmpty = msg.getString("errors.confirm-empty", errConfirmEmpty);
        errPasswordShort = msg.getString("errors.password-short", errPasswordShort);
        errPasswordMismatch = msg.getString("errors.password-mismatch", errPasswordMismatch);
        errPasswordWeak = msg.getString("errors.password-weak", errPasswordWeak);
        errPasswordWrong = msg.getString("errors.password-wrong", errPasswordWrong);
        errPremiumConfirm = msg.getString("errors.premium-confirm", errPremiumConfirm);
    }

    private YamlDocument loadDoc(Path path, String resource) throws IOException {
        try (InputStream defaults = ZenConfig.class.getResourceAsStream(resource)) {
            if (defaults == null) {
                throw new IOException("Missing bundled resource: " + resource);
            }
            YamlDocument doc = YamlDocument.create(
                path.toFile(),
                defaults,
                GeneralSettings.DEFAULT,
                LoaderSettings.builder().setAutoUpdate(true).build(),
                DumperSettings.DEFAULT,
                UpdaterSettings.builder()
                    .setVersioning(new BasicVersioning("config-version"))
                    .setOptionSorting(UpdaterSettings.OptionSorting.SORT_BY_DEFAULTS)
                    .build()
            );
            doc.update();
            doc.save();
            return doc;
        }
    }

    private void loadBadPasswords() throws IOException {
        if (Files.notExists(badPasswordsPath)) {
            try (InputStream defaults = ZenConfig.class.getResourceAsStream("/bad-passwords.txt")) {
                if (defaults != null) {
                    Files.copy(defaults, badPasswordsPath);
                }
            }
        }
        if (Files.exists(badPasswordsPath)) {
            badPasswords = Files.readAllLines(badPasswordsPath).stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty() && !s.startsWith("#"))
                .map(s -> s.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
        }
    }
}
