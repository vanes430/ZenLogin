package com.github.vanes430.zenlogin.service;

import com.github.vanes430.zenlogin.config.ZenConfig;
import com.github.vanes430.zenlogin.database.AuthDatabase;
import com.github.vanes430.zenlogin.security.PasswordHasher;
import com.github.vanes430.zenlogin.listener.AuthListener;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.dialog.CommonDialogData;
import com.github.retrooper.packetevents.protocol.dialog.Dialog;
import com.github.retrooper.packetevents.protocol.dialog.DialogAction;
import com.github.retrooper.packetevents.protocol.dialog.MultiActionDialog;
import com.github.retrooper.packetevents.protocol.dialog.action.DynamicCustomAction;
import com.github.retrooper.packetevents.protocol.dialog.body.PlainMessage;
import com.github.retrooper.packetevents.protocol.dialog.body.PlainMessageDialogBody;
import com.github.retrooper.packetevents.protocol.dialog.button.ActionButton;
import com.github.retrooper.packetevents.protocol.dialog.button.CommonButtonData;
import com.github.retrooper.packetevents.protocol.dialog.input.BooleanInputControl;
import com.github.retrooper.packetevents.protocol.dialog.input.Input;
import com.github.retrooper.packetevents.protocol.dialog.input.TextInputControl;
import com.github.retrooper.packetevents.protocol.nbt.NBT;
import com.github.retrooper.packetevents.protocol.nbt.NBTByte;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.wrapper.configuration.client.WrapperConfigClientCustomClickAction;
import com.github.retrooper.packetevents.wrapper.configuration.server.WrapperConfigServerClearDialog;
import com.github.retrooper.packetevents.wrapper.configuration.server.WrapperConfigServerDisconnect;
import com.github.retrooper.packetevents.wrapper.configuration.server.WrapperConfigServerShowDialog;
import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.configuration.PlayerConfigurationEvent;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.slf4j.Logger;

/**
 * Holds 1.21.6+ clients in CONFIGURATION state with a native Minecraft Dialog UI
 * using DynamicCustomAction + CUSTOM_CLICK_ACTION (no PLAY/chat needed).
 */
public final class LoginDialogService extends PacketListenerAbstract {

    private static final ResourceLocation ID_LOGIN = new ResourceLocation("zenlogin", "login");
    private static final ResourceLocation ID_REGISTER = new ResourceLocation("zenlogin", "register");
    private static final ResourceLocation ID_PREMIUM_CONFIRM = new ResourceLocation("zenlogin", "premium_confirm");
    private static final ResourceLocation ID_PREMIUM_BACK = new ResourceLocation("zenlogin", "premium_back");
    private static final ResourceLocation ID_DISCONNECT = new ResourceLocation("zenlogin", "disconnect");
    private static final Set<String> BAD_PASSWORDS = Set.of(
        "123456", "1234567", "12345678", "123456789", "1234567890",
        "654321", "111111", "000000", "222222", "123123", "112233",
        "password", "password1", "password123", "pass123", "qwerty",
        "qwerty123", "asdfgh", "zxcvbn", "abcdef", "letmein",
        "welcome", "monkey", "dragon", "minecraft", "admin123",
        "nervasmp", "indonesia", "rahasia"
    );

    private final AuthDatabase database;
    private final AuthListener listener;
    private final ZenConfig config;
    private final Logger logger;
    private final MiniMessage mm = MiniMessage.miniMessage();
    private final ConcurrentHashMap<UUID, User> heldUsers = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, CompletableFuture<Void>> pendingFutures = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Long> lastActionMs = new ConcurrentHashMap<>();

    public LoginDialogService(AuthDatabase database, AuthListener listener, ZenConfig config, Logger logger) {
        super(PacketListenerPriority.NORMAL);
        this.database = database;
        this.listener = listener;
        this.config = config;
        this.logger = logger;
    }

    public void register() {
        PacketEvents.getAPI().getEventManager().registerListener(this);
        logger.info("Registered PacketEvents Configuration Dialog UI for 1.21.6+ clients (Velocity native PlayerConfigurationEvent).");
    }

    @Subscribe
    public EventTask onConfiguration(PlayerConfigurationEvent event) {
        if (!config.dialogEnabled || event.player().getProtocolVersion().getProtocol() < 771) {
            return null;
        }
        String name = event.player().getUsername();
        UUID offlineUuid = AuthListener.offlineUuid(name);
        if (listener.isAuthenticated(offlineUuid)) {
            heldUsers.remove(offlineUuid);
            return null;
        }
        User user = PacketEvents.getAPI().getPlayerManager().getUser(event.player());
        if (user == null) {
            logger.warn("[DialogDebug] PacketEvents User is null for {} in PlayerConfigurationEvent", name);
            return null;
        }
        CompletableFuture<Void> future = new CompletableFuture<>();
        heldUsers.put(offlineUuid, user);
        pendingFutures.put(offlineUuid, future);
        boolean registered = database.isRegistered(offlineUuid);
        logger.info("[DialogDebug] Hold PlayerConfigurationEvent for {} (protocol={}, state={}, registered={})",
            name, event.player().getProtocolVersion().getProtocol(), user.getEncoderState(), registered);
        Dialog dialog = registered ? buildLoginDialog(null) : buildRegisterDialog(null);
        sendDialog(user, dialog);
        return EventTask.resumeWhenComplete(future);
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        UUID offlineUuid = AuthListener.offlineUuid(event.getPlayer().getUsername());
        heldUsers.remove(offlineUuid);
        lastActionMs.remove(offlineUuid);
        CompletableFuture<Void> future = pendingFutures.remove(offlineUuid);
        if (future != null) {
            future.complete(null);
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.KEEP_ALIVE) {
            String name = event.getUser().getName();
            if (name != null && !name.isBlank()) {
                listener.flushPendingTitle(AuthListener.offlineUuid(name), event.getUser());
            }
            return;
        }
        if (event.getPacketType() != PacketType.Configuration.Client.CUSTOM_CLICK_ACTION) {
            return;
        }
        WrapperConfigClientCustomClickAction packet = new WrapperConfigClientCustomClickAction(event);
        ResourceLocation id = packet.getId();
        if (!ID_LOGIN.equals(id) && !ID_REGISTER.equals(id) && !ID_PREMIUM_CONFIRM.equals(id) && !ID_PREMIUM_BACK.equals(id) && !ID_DISCONNECT.equals(id)) {
            return;
        }
        event.setCancelled(true);

        User user = event.getUser();
        if (ID_DISCONNECT.equals(id)) {
            user.sendPacket(new WrapperConfigServerDisconnect(
                mm.deserialize("<aqua><bold>ɴᴇʀᴠᴀsᴍᴘ</bold></aqua>\n\n<gray>Kamu keluar dari layar autentikasi.</gray>")
            ));
            user.closeConnection();
            return;
        }
        String username = user.getName();
        if (username == null || username.isBlank()) {
            return;
        }
        UUID uuid = AuthListener.offlineUuid(username);
        String ip = user.getAddress() != null && user.getAddress().getAddress() != null
            ? user.getAddress().getAddress().getHostAddress()
            : "";

        NBT rawPayload = packet.getPayload();
        NBTCompound data = rawPayload instanceof NBTCompound c ? c : new NBTCompound();
        String password = data.getStringTagValueOrDefault("password", "");
        logger.info("Dialog action {} from {} (state={}, payload={})", id, username, user.getEncoderState(), rawPayload);

        if (ID_PREMIUM_BACK.equals(id)) {
            sendDialog(user, buildRegisterDialog(null));
            return;
        }

        if (ID_PREMIUM_CONFIRM.equals(id)) {
            NBT confirmTag = data.getTagOrNull("confirm_premium");
            boolean confirmed = (confirmTag instanceof NBTByte b && b.getAsByte() != 0)
                || "true".equalsIgnoreCase(data.getStringTagValueOrDefault("confirm_premium", "false"));
            if (!confirmed) {
                sendDialog(user, buildRegisterDialog("<red>Centang konfirmasi terlebih dahulu jika ingin mengaktifkan mode premium.</red>"));
                return;
            }
            String randomPass = UUID.randomUUID().toString();
            if (database.register(uuid, username, PasswordHasher.hash(randomPass), ip) && database.setPremium(uuid, true)) {
                listener.clearSession(uuid);
                user.sendPacket(new WrapperConfigServerDisconnect(
                    mm.deserialize("<aqua><bold>ɴᴇʀᴠᴀsᴍᴘ</bold></aqua>\n\n<gold>Mode Premium berhasil diaktifkan!</gold>\n<gray>Silakan masuk ulang untuk verifikasi akun Mojang.</gray>")
                ));
                user.closeConnection();
            } else {
                sendDialog(user, buildRegisterDialog("<red>Gagal mengaktifkan mode premium.</red>"));
            }
            return;
        }

        if (ID_LOGIN.equals(id)) {
            if (password.isBlank()) {
                sendDialog(user, buildLoginDialog("<red>Password tidak boleh kosong!</red>"));
                return;
            }
            Optional<String> stored = database.getPasswordHash(uuid);
            if (stored.isEmpty()) {
                sendDialog(user, buildRegisterDialog("<red>Akun belum terdaftar!</red>"));
                return;
            }
            if (!PasswordHasher.verify(password, stored.get())) {
                String kickMsg = listener.recordFailureAndGetKick(ip);
                if (kickMsg != null) {
                    user.sendPacket(new WrapperConfigServerDisconnect(mm.deserialize(kickMsg)));
                    user.closeConnection();
                    return;
                }
                int rem = listener.getRemainingAttempts(ip);
                sendDialog(user, buildLoginDialog("<red>Password salah! Sisa <white>" + rem + "</white> percobaan.</red>"));
                return;
            }
            listener.resetAttempts(ip);
            database.updateLastLogin(uuid, ip);
            listener.setAuthenticated(uuid);
            release(uuid);
        } else {
            NBT premTag = data.getTagOrNull("is_premium");
            boolean wantPremium = (premTag instanceof NBTByte b && b.getAsByte() != 0)
                || "true".equalsIgnoreCase(data.getStringTagValueOrDefault("is_premium", "false"));
            if (wantPremium) {
                sendDialog(user, buildPremiumConfirmDialog(username));
                return;
            }
            String confirm = data.getStringTagValueOrDefault("confirm", "");
            if (password.isBlank()) {
                sendDialog(user, buildRegisterDialog("<red>Password tidak boleh kosong!</red>"));
                return;
            }
            int minLen = Math.max(6, config.minPasswordLength);
            if (password.length() < minLen) {
                sendDialog(user, buildRegisterDialog("<red>Password minimal " + minLen + " karakter!</red>"));
                return;
            }
            String lowerPass = password.toLowerCase(Locale.ROOT);
            boolean isBad = BAD_PASSWORDS.contains(lowerPass)
                || config.badPasswords.contains(lowerPass)
                || lowerPass.equals(username.toLowerCase(Locale.ROOT));
            if (isBad) {
                sendDialog(user, buildRegisterDialog("<red>Password terlalu mudah ditebak! Gunakan kombinasi yang lebih kuat.</red>"));
                return;
            }
            if (confirm.isBlank()) {
                sendDialog(user, buildRegisterDialog("<red>Konfirmasi password tidak boleh kosong!</red>"));
                return;
            }
            if (!password.equals(confirm)) {
                sendDialog(user, buildRegisterDialog("<red>Konfirmasi password tidak sama!</red>"));
                return;
            }
            String hash = PasswordHasher.hash(password);
            if (database.register(uuid, username, hash, ip)) {
                listener.resetAttempts(ip);
                listener.setAuthenticated(uuid);
                release(uuid);
            } else {
                sendDialog(user, buildRegisterDialog("<red>Gagal mendaftar, coba lagi.</red>"));
            }
        }
    }

    private void sendDialog(User user, Dialog dialog) {
        if (user == null) {
            logger.warn("[DialogDebug] Skip sendDialog: user is null");
            return;
        }
        logger.info("[DialogDebug] Sending dialog {} to {} (state={})", dialog.getClass().getSimpleName(), user.getName(), user.getEncoderState());
        user.sendPacket(new WrapperConfigServerShowDialog(dialog));
    }

    public void release(UUID uuid) {
        User user = heldUsers.remove(uuid);
        if (user != null) {
            logger.info("[DialogDebug] Releasing {} (sending ClearDialog + resuming PlayerConfigurationEvent)", user.getName());
            user.sendPacket(new WrapperConfigServerClearDialog());
        }
        CompletableFuture<Void> future = pendingFutures.remove(uuid);
        if (future != null) {
            future.complete(null);
        } else {
            logger.warn("[DialogDebug] Skip release for {}: no pending future", uuid);
        }
    }

    private Dialog buildLoginDialog(String errorLine) {
        String bodyText = (errorLine != null
            ? errorLine + "\n<gray>Masukkan password kamu untuk masuk.</gray>"
            : "<gray>Selamat datang kembali! Masukkan password kamu untuk masuk ke server.</gray>")
            + "\n<gold>⚠</gold> <gray>Hati-hati jika sedang live streaming/share screen agar password tidak bocor.</gray>";
        CommonDialogData common = new CommonDialogData(
            mm.deserialize("<aqua><bold>ɴᴇʀᴠᴀsᴍᴘ</bold></aqua> <dark_gray>┃</dark_gray> <green>ʟᴏɢɪɴ</green>"),
            mm.deserialize("<green>ʟᴏɢɪɴ</green>"),
            false,
            true,
            DialogAction.CLOSE,
            List.of(new PlainMessageDialogBody(new PlainMessage(mm.deserialize(bodyText), 260))),
            List.of(new Input(
                "password",
                new TextInputControl(220, mm.deserialize("<white>Password</white>"), true, "", 64, null)
            ))
        );
        ActionButton submit = new ActionButton(
            new CommonButtonData(mm.deserialize("<green><bold>Masuk</bold></green>"), mm.deserialize("<gray>Klik untuk login</gray>"), 120),
            new DynamicCustomAction(ID_LOGIN, new NBTCompound())
        );
        ActionButton quit = new ActionButton(
            new CommonButtonData(mm.deserialize("<red><bold>Keluar</bold></red>"), mm.deserialize("<gray>Putuskan koneksi dari server</gray>"), 120),
            new DynamicCustomAction(ID_DISCONNECT, new NBTCompound())
        );
        return new MultiActionDialog(common, List.of(submit, quit), null, 2);
    }

    private Dialog buildRegisterDialog(String errorLine) {
        String baseText = "<gray>Akun baru terdeteksi! Buat password minimal <white>" + config.minPasswordLength + "</white> karakter.</gray>"
            + "\n<gold>⚠</gold> <gray>Hati-hati jika sedang live streaming/share screen agar password tidak bocor.</gray>";
        String bodyText = errorLine != null ? baseText + "\n" + errorLine : baseText;
        CommonDialogData common = new CommonDialogData(
            mm.deserialize("<aqua><bold>ɴᴇʀᴠᴀsᴍᴘ</bold></aqua> <dark_gray>┃</dark_gray> <yellow>ʀᴇɢɪsᴛᴇʀ</yellow>"),
            mm.deserialize("<yellow>ʀᴇɢɪsᴛᴇʀ</yellow>"),
            false,
            true,
            DialogAction.CLOSE,
            List.of(new PlainMessageDialogBody(new PlainMessage(mm.deserialize(bodyText), 260))),
            List.of(
                new Input("password", new TextInputControl(220, mm.deserialize("<white>Password</white>"), true, "", 64, null)),
                new Input("confirm", new TextInputControl(220, mm.deserialize("<white>Ulangi Password</white>"), true, "", 64, null)),
                new Input("is_premium", new BooleanInputControl(mm.deserialize("<gold>Akun Premium?</gold> <gray>(auto-login Mojang)</gray>"), false, "true", "false"))
            )
        );
        ActionButton submit = new ActionButton(
            new CommonButtonData(mm.deserialize("<yellow><bold>Daftar</bold></yellow>"), mm.deserialize("<gray>Klik untuk mendaftarkan akun</gray>"), 120),
            new DynamicCustomAction(ID_REGISTER, new NBTCompound())
        );
        ActionButton quit = new ActionButton(
            new CommonButtonData(mm.deserialize("<red><bold>Keluar</bold></red>"), mm.deserialize("<gray>Putuskan koneksi dari server</gray>"), 120),
            new DynamicCustomAction(ID_DISCONNECT, new NBTCompound())
        );
        return new MultiActionDialog(common, List.of(submit, quit), null, 2);
    }

    private Dialog buildPremiumConfirmDialog(String username) {
        CommonDialogData common = new CommonDialogData(
            mm.deserialize("<aqua><bold>ɴᴇʀᴠᴀsᴍᴘ</bold></aqua> <dark_gray>┃</dark_gray> <gold>ᴋᴏɴꜰɪʀᴍᴀsɪ ᴘʀᴇᴍɪᴜᴍ</gold>"),
            mm.deserialize("<gold>ᴘʀᴇᴍɪᴜᴍ</gold>"),
            false,
            true,
            DialogAction.CLOSE,
            List.of(new PlainMessageDialogBody(new PlainMessage(
                mm.deserialize(
                    "<gray>Aktifkan mode premium untuk <white>" + username + "</white>?</gray>\n"
                    + "<gray>Password akan dilewati dan kamu akan diminta login ulang untuk verifikasi Mojang.</gray>\n"
                    + "<red>Peringatan:</red> <gray>Jika akunmu sebenarnya bukan akun premium asli, kamu tidak akan bisa masuk ke server dan harus menghubungi admin untuk reset akun.</gray>"
                ),
                260
            ))),
            List.of(
                new Input("confirm_premium", new BooleanInputControl(mm.deserialize("<gold>Saya yakin ini akun premium asli</gold>"), false, "true", "false"))
            )
        );
        ActionButton confirm = new ActionButton(
            new CommonButtonData(mm.deserialize("<green><bold>Ya, Masuk</bold></green>"), mm.deserialize("<gray>Aktifkan premium & login ulang</gray>"), 120),
            new DynamicCustomAction(ID_PREMIUM_CONFIRM, new NBTCompound())
        );
        ActionButton back = new ActionButton(
            new CommonButtonData(mm.deserialize("<red><bold>Kembali</bold></red>"), mm.deserialize("<gray>Kembali ke form register</gray>"), 120),
            new DynamicCustomAction(ID_PREMIUM_BACK, new NBTCompound())
        );
        return new MultiActionDialog(common, List.of(confirm, back), null, 2);
    }
}
