package com.github.vanes430.zenlogin.command;

import com.github.vanes430.zenlogin.config.ZenConfig;
import com.github.vanes430.zenlogin.database.AuthDatabase;
import com.github.vanes430.zenlogin.security.PasswordHasher;
import com.github.vanes430.zenlogin.listener.AuthListener;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.minimessage.MiniMessage;

public final class AuthCommands {

    private final AuthDatabase database;
    private final AuthListener listener;
    private final ZenConfig config;
    private final MiniMessage mm = MiniMessage.miniMessage();
    private final Set<UUID> pendingPremium = ConcurrentHashMap.newKeySet();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public AuthCommands(AuthDatabase database, AuthListener listener, ZenConfig config) {
        this.database = database;
        this.listener = listener;
        this.config = config;
    }

    public void register(CommandManager cm, Object plugin) {
        cm.register(cm.metaBuilder("register").aliases("reg").plugin(plugin).build(), registerCmd());
        cm.register(cm.metaBuilder("login").aliases("l").plugin(plugin).build(), loginCmd());
        cm.register(cm.metaBuilder("premium").plugin(plugin).build(), premiumCmd());
        cm.register(cm.metaBuilder("cracked").plugin(plugin).build(), crackedCmd());
        cm.register(cm.metaBuilder("zenlogin").plugin(plugin).build(), adminCmd());
    }

    private void send(Player player, String msg) {
        player.sendMessage(mm.deserialize(config.prefix + msg));
    }

    private boolean existsOnMojang(String username) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("https://api.mojang.com/users/profiles/minecraft/" + username))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            return res.statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    private SimpleCommand registerCmd() {
        return invocation -> {
            if (!(invocation.source() instanceof Player player)) {
                invocation.source().sendMessage(mm.deserialize(config.prefix + "<red>Command ini hanya untuk pemain.</red>"));
                return;
            }
            if (listener.isAuthenticated(player.getUniqueId())) {
                send(player, "<yellow>Kamu sudah login.</yellow>");
                return;
            }
            if (database.isRegistered(player.getUniqueId())) {
                send(player, "<red>Akun ini sudah terdaftar! Gunakan</red> <green>/login <password></green>");
                return;
            }
            String[] args = invocation.arguments();
            if (args.length < 2) {
                send(player, "<yellow>Penggunaan:</yellow> <white>/register <password> <ulangi></white>");
                return;
            }
            String pass = args[0];
            String confirm = args[1];
            if (pass.length() < config.minPasswordLength) {
                send(player, "<red>Password minimal " + config.minPasswordLength + " karakter.</red>");
                return;
            }
            if (!pass.equals(confirm)) {
                send(player, "<red>Konfirmasi password tidak sama.</red>");
                return;
            }
            String hash = PasswordHasher.hash(pass);
            if (database.register(player.getUniqueId(), player.getUsername(), hash, AuthListener.getIp(player))) {
                listener.setAuthenticated(player.getUniqueId());
                listener.resetAttempts(AuthListener.getIp(player));
                send(player, "<green>Registrasi berhasil! Selamat bermain.</green>");
            } else {
                send(player, "<red>Gagal mendaftarkan akun. Coba lagi.</red>");
            }
        };
    }

    private SimpleCommand loginCmd() {
        return invocation -> {
            if (!(invocation.source() instanceof Player player)) {
                invocation.source().sendMessage(mm.deserialize(config.prefix + "<red>Command ini hanya untuk pemain.</red>"));
                return;
            }
            if (listener.isAuthenticated(player.getUniqueId())) {
                send(player, "<yellow>Kamu sudah login.</yellow>");
                return;
            }
            Optional<String> stored = database.getPasswordHash(player.getUniqueId());
            if (stored.isEmpty()) {
                send(player, "<red>Akun belum terdaftar! Gunakan</red> <yellow>/register <password> <ulangi></yellow>");
                return;
            }
            String[] args = invocation.arguments();
            if (args.length < 1) {
                send(player, "<yellow>Penggunaan:</yellow> <white>/login <password></white>");
                return;
            }
            if (!PasswordHasher.verify(args[0], stored.get())) {
                listener.handleWrongPassword(player);
                return;
            }
            String ip = AuthListener.getIp(player);
            listener.setAuthenticated(player.getUniqueId());
            listener.resetAttempts(ip);
            database.updateLastLogin(player.getUniqueId(), ip);
            send(player, "<green>Login berhasil! Selamat datang kembali.</green>");
        };
    }

    private SimpleCommand premiumCmd() {
        return invocation -> {
            if (!(invocation.source() instanceof Player player)) {
                invocation.source().sendMessage(mm.deserialize(config.prefix + "<red>Command ini hanya untuk pemain.</red>"));
                return;
            }
            if (!listener.isAuthenticated(player.getUniqueId())) {
                send(player, "<red>Harap login terlebih dahulu!</red>");
                return;
            }
            if (database.isPremium(player.getUniqueId())) {
                send(player, "<yellow>Akun kamu sudah aktif mode premium!</yellow>");
                return;
            }
            String[] args = invocation.arguments();
            if (args.length == 1 && args[0].equalsIgnoreCase("confirm")) {
                if (!pendingPremium.remove(player.getUniqueId())) {
                    send(player, "<red>Tidak ada konfirmasi premium yang menunggu.</red>");
                    return;
                }
                if (database.setPremium(player.getUniqueId(), true)) {
                    listener.clearSession(player.getUniqueId());
                    player.disconnect(mm.deserialize(
                        config.prefix + "<green>Mode premium berhasil diaktifkan!</green>\n<gray>Silahkan masuk kembali untuk verifikasi Mojang & auto-login.</gray>"
                    ));
                } else {
                    send(player, "<red>Gagal mengaktifkan mode premium.</red>");
                }
                return;
            }
            if (args.length < 1) {
                send(player, "<yellow>Penggunaan:</yellow> <white>/premium <password></white>");
                return;
            }
            Optional<String> stored = database.getPasswordHash(player.getUniqueId());
            if (stored.isEmpty() || !PasswordHasher.verify(args[0], stored.get())) {
                send(player, "<red>Password salah!</red>");
                return;
            }
            if (!existsOnMojang(player.getUsername())) {
                send(player, "<red>Nama <white>" + player.getUsername() + "</white> tidak terdaftar di database Mojang!</red>");
                return;
            }
            pendingPremium.add(player.getUniqueId());
            send(
                player,
                "<yellow>Aktifkan mode premium (auto-login)?</yellow> "
                    + "<click:run_command:'/premium confirm'><hover:show_text:'<green>Klik untuk mengonfirmasi</green>'><green><bold>[ᴋᴏɴꜰɪʀᴍᴀsɪ]</bold></green></hover></click>"
            );
        };
    }

    private SimpleCommand crackedCmd() {
        return invocation -> {
            if (!(invocation.source() instanceof Player player)) {
                invocation.source().sendMessage(mm.deserialize(config.prefix + "<red>Command ini hanya untuk pemain.</red>"));
                return;
            }
            if (!listener.isAuthenticated(player.getUniqueId())) {
                send(player, "<red>Harap login terlebih dahulu!</red>");
                return;
            }
            if (!database.isPremium(player.getUniqueId())) {
                send(player, "<yellow>Akun kamu sudah dalam mode cracked!</yellow>");
                return;
            }
            String[] args = invocation.arguments();
            if (args.length < 1) {
                send(player, "<yellow>Penggunaan:</yellow> <white>/cracked <password></white>");
                return;
            }
            String newPass = args[0];
            if (newPass.length() < config.minPasswordLength) {
                send(player, "<red>Password minimal " + config.minPasswordLength + " karakter.</red>");
                return;
            }
            String newHash = PasswordHasher.hash(newPass);
            if (database.updatePassword(player.getUniqueId(), newHash) && database.setPremium(player.getUniqueId(), false)) {
                listener.clearSession(player.getUniqueId());
                player.disconnect(mm.deserialize(
                    config.prefix + "<green>Mode cracked berhasil diaktifkan!</green>\n<gray>Silahkan masuk kembali dan login dengan password baru kamu.</gray>"
                ));
            } else {
                send(player, "<red>Gagal mengaktifkan mode cracked.</red>");
            }
        };
    }

    private SimpleCommand adminCmd() {
        return invocation -> {
            if (!invocation.source().hasPermission("zenlogin.admin")) {
                invocation.source().sendMessage(mm.deserialize(config.prefix + "<red>Kamu tidak punya izin.</red>"));
                return;
            }
            String[] args = invocation.arguments();
            if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
                try {
                    config.load();
                    invocation.source().sendMessage(mm.deserialize(config.prefix + "<green>config.yml & messages.yml berhasil dimuat ulang!</green>"));
                } catch (IOException e) {
                    invocation.source().sendMessage(mm.deserialize(config.prefix + "<red>Gagal memuat ulang config: " + e.getMessage() + "</red>"));
                }
                return;
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("unregister")) {
                String target = args[1];
                if (database.deleteByUsername(target)) {
                    listener.clearSession(AuthListener.offlineUuid(target));
                    invocation.source().sendMessage(mm.deserialize(config.prefix + "<green>Akun <white>" + target + "</white> berhasil dihapus.</green>"));
                } else {
                    invocation.source().sendMessage(mm.deserialize(config.prefix + "<red>Akun <white>" + target + "</white> tidak ditemukan.</red>"));
                }
                return;
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("info")) {
                String target = args[1];
                Optional<AuthDatabase.AccountInfo> infoOpt = database.getAccountInfo(target);
                if (infoOpt.isEmpty()) {
                    invocation.source().sendMessage(mm.deserialize(config.prefix + "<red>Akun <white>" + target + "</white> tidak ditemukan.</red>"));
                    return;
                }
                AuthDatabase.AccountInfo info = infoOpt.get();
                boolean onlineAuth = listener.isAuthenticated(AuthListener.offlineUuid(info.username()));
                invocation.source().sendMessage(mm.deserialize(
                    config.prefix + "<aqua>Info Akun <white>" + info.username() + "</white></aqua>\n"
                        + "<gray>UUID:</gray> <white>" + info.uuid() + "</white>\n"
                        + "<gray>Premium:</gray> " + (info.premium() ? "<gold>Ya</gold>" : "<gray>Tidak</gray>") + "\n"
                        + "<gray>Authenticated:</gray> " + (onlineAuth ? "<green>Ya</green>" : "<red>Tidak</red>") + "\n"
                        + "<gray>Last IP:</gray> <white>" + (info.lastIp() != null ? info.lastIp() : "-") + "</white>\n"
                        + "<gray>Created:</gray> <white>" + java.time.Instant.ofEpochSecond(info.createdAt()) + "</white>\n"
                        + "<gray>Last Login:</gray> <white>" + java.time.Instant.ofEpochSecond(info.lastLogin()) + "</white>"
                ));
                return;
            }
            if (args.length == 3 && args[0].equalsIgnoreCase("setpass")) {
                String target = args[1];
                String newPass = args[2];
                UUID targetUuid = AuthListener.offlineUuid(target);
                if (database.updatePassword(targetUuid, PasswordHasher.hash(newPass))) {
                    invocation.source().sendMessage(mm.deserialize(config.prefix + "<green>Password <white>" + target + "</white> berhasil diubah.</green>"));
                } else {
                    invocation.source().sendMessage(mm.deserialize(config.prefix + "<red>Akun <white>" + target + "</white> tidak ditemukan.</red>"));
                }
                return;
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("forcelogin")) {
                String target = args[1];
                UUID targetUuid = AuthListener.offlineUuid(target);
                listener.setAuthenticated(targetUuid);
                invocation.source().sendMessage(mm.deserialize(config.prefix + "<green>Force login berhasil untuk <white>" + target + "</white>.</green>"));
                return;
            }
            invocation.source().sendMessage(mm.deserialize(config.prefix + "<yellow>Penggunaan:</yellow> <white>/zenlogin <reload|info <nama>|setpass <nama> <pass>|forcelogin <nama>|unregister <nama>></white>"));
        };
    }
}
