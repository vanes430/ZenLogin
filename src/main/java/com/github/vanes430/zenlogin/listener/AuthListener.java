package com.github.vanes430.zenlogin.listener;

import com.github.vanes430.zenlogin.config.ZenConfig;
import com.github.vanes430.zenlogin.database.AuthDatabase;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.command.CommandExecuteEvent;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.connection.PreLoginEvent;
import com.velocitypowered.api.event.player.GameProfileRequestEvent;
import com.velocitypowered.api.event.player.PlayerChatEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.scheduler.ScheduledTask;
import com.velocitypowered.api.util.GameProfile;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;

public final class AuthListener {

    private static final Set<String> ALLOWED_COMMANDS = Set.of("login", "l", "register", "reg");

    private static Field INITIAL_CONNECTION_DELEGATE;
    private static Field INITIAL_MINECRAFT_CONNECTION;
    private static Field CHANNEL_FIELD;
    private static Object FLOODGATE_ATTR_KEY;
    private static Method CHANNEL_ATTR_METHOD;
    private static Method ATTR_GET_METHOD;

    static {
        try {
            Class<?> attrKeyCls = Class.forName("io.netty.util.AttributeKey");
            FLOODGATE_ATTR_KEY = attrKeyCls.getMethod("valueOf", String.class).invoke(null, "floodgate-player");
            Class<?> channelCls = Class.forName("io.netty.channel.Channel");
            CHANNEL_ATTR_METHOD = channelCls.getMethod("attr", attrKeyCls);
            Class<?> attrCls = Class.forName("io.netty.util.Attribute");
            ATTR_GET_METHOD = attrCls.getMethod("get");

            Class<?> initialInbound = Class.forName("com.velocitypowered.proxy.connection.client.InitialInboundConnection");
            INITIAL_MINECRAFT_CONNECTION = initialInbound.getDeclaredField("connection");
            INITIAL_MINECRAFT_CONNECTION.setAccessible(true);
            Class<?> mcConn = Class.forName("com.velocitypowered.proxy.connection.MinecraftConnection");
            CHANNEL_FIELD = mcConn.getDeclaredField("channel");
            CHANNEL_FIELD.setAccessible(true);
            try {
                Class<?> loginInbound = Class.forName("com.velocitypowered.proxy.connection.client.LoginInboundConnection");
                INITIAL_CONNECTION_DELEGATE = loginInbound.getDeclaredField("delegate");
                INITIAL_CONNECTION_DELEGATE.setAccessible(true);
            } catch (ClassNotFoundException | NoSuchFieldException ignored) {
            }
        } catch (Exception ignored) {
        }
    }

    private static boolean isFloodgateConnection(InboundConnection connection) {
        if (INITIAL_MINECRAFT_CONNECTION == null || CHANNEL_FIELD == null || FLOODGATE_ATTR_KEY == null) {
            return false;
        }
        try {
            InboundConnection target = connection;
            if (INITIAL_CONNECTION_DELEGATE != null && INITIAL_CONNECTION_DELEGATE.getDeclaringClass().isInstance(target)) {
                target = (InboundConnection) INITIAL_CONNECTION_DELEGATE.get(target);
            }
            Object mcConn = INITIAL_MINECRAFT_CONNECTION.get(target);
            Object channel = CHANNEL_FIELD.get(mcConn);
            if (channel == null) {
                return false;
            }
            Object attr = CHANNEL_ATTR_METHOD.invoke(channel, FLOODGATE_ATTR_KEY);
            return attr != null && ATTR_GET_METHOD.invoke(attr) != null;
        } catch (Exception ignored) {
            return false;
        }
    }

    private record IpSession(String ip, long disconnectAtMs) {}
    private record BanState(int level, long bannedUntilMs) {}

    private final Object plugin;
    private final ProxyServer server;
    private final AuthDatabase database;
    private final ZenConfig config;
    private final Set<UUID> authenticated = ConcurrentHashMap.newKeySet();
    private final Set<UUID> floodgatePlayers = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<UUID, String[]> pendingTitles = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, IpSession> ipSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Integer> failedAttempts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, BanState> ipBans = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, BossBar> activeBossBars = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, ScheduledTask> countdownTasks = new ConcurrentHashMap<>();
    private final MiniMessage mm = MiniMessage.miniMessage();
    private Runnable releaseCallback;

    public void setOnAuthenticated(java.util.function.Consumer<UUID> cb) {
        this.onAuthenticated = cb;
    }

    private java.util.function.Consumer<UUID> onAuthenticated;

    public AuthListener(Object plugin, ProxyServer server, AuthDatabase database, ZenConfig config) {
        this.plugin = plugin;
        this.server = server;
        this.database = database;
        this.config = config;
    }

    public static UUID offlineUuid(String username) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(StandardCharsets.UTF_8));
    }

    public static String getIp(Player player) {
        return player.getRemoteAddress().getAddress() != null
            ? player.getRemoteAddress().getAddress().getHostAddress()
            : "";
    }

    public boolean isAuthenticated(UUID uuid) {
        return authenticated.contains(uuid);
    }

    public void setAuthenticated(UUID uuid) {
        authenticated.add(uuid);
        hideCountdownBar(uuid);
        if (onAuthenticated != null) {
            onAuthenticated.accept(uuid);
        }
        server.getPlayer(uuid).ifPresent(player -> {
            queueStatusTitle(uuid, "<green>ᴄʀᴀᴄᴋᴇᴅ sᴇssɪᴏɴ</green>", "<gray>Login berhasil! Selamat bermain</gray>");
            player.getCurrentServer().ifPresent(cur -> {
                if (cur.getServerInfo().getName().equalsIgnoreCase(config.authServer)) {
                    server.getServer(config.lobbyServer).ifPresent(target ->
                        player.createConnectionRequest(target).fireAndForget()
                    );
                }
            });
        });
    }

    public void clearSession(UUID uuid) {
        authenticated.remove(uuid);
        ipSessions.remove(uuid);
        hideCountdownBar(uuid);
    }

    private void hideCountdownBar(UUID uuid) {
        ScheduledTask task = countdownTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
        BossBar bar = activeBossBars.remove(uuid);
        if (bar != null) {
            server.getPlayer(uuid).ifPresent(p -> p.hideBossBar(bar));
        }
    }

    private void startCountdownBar(Player player, boolean registered) {
        UUID uuid = player.getUniqueId();
        hideCountdownBar(uuid);
        int total = Math.max(1, config.loginTimeoutSeconds);
        AtomicInteger remaining = new AtomicInteger(total);
        BossBar.Color color = registered ? BossBar.Color.GREEN : BossBar.Color.YELLOW;
        String label = registered
            ? "<green><bold>ʟᴏɢɪɴ</bold></green> <dark_gray>┃</dark_gray> <white>Ketik</white> <green>/login <password></green> <gray>("
            : "<yellow><bold>ʀᴇɢɪsᴛᴇʀ</bold></yellow> <dark_gray>┃</dark_gray> <white>Ketik</white> <yellow>/register <password> <ulangi></yellow> <gray>(";

        BossBar bar = BossBar.bossBar(
            mm.deserialize(label + total + "d)</gray>"),
            1.0f,
            color,
            BossBar.Overlay.PROGRESS
        );
        activeBossBars.put(uuid, bar);
        player.showBossBar(bar);

        ScheduledTask task = server.getScheduler().buildTask(plugin, () -> {
            if (!player.isActive() || isAuthenticated(uuid)) {
                hideCountdownBar(uuid);
                return;
            }
            int left = remaining.decrementAndGet();
            if (left <= 0) {
                hideCountdownBar(uuid);
                player.disconnect(mm.deserialize(config.kickTimeout));
                return;
            }
            float progress = Math.max(0.0f, Math.min(1.0f, (float) left / (float) total));
            bar.progress(progress);
            bar.name(mm.deserialize(label + left + "d)</gray>"));
            if (left % 2 == 0) {
                if (registered) {
                    player.sendMessage(mm.deserialize(config.prefix + "<gray>Silahkan login:</gray> <green>/login <password></green>"));
                } else {
                    player.sendMessage(mm.deserialize(config.prefix + "<gray>Akun belum terdaftar! Silahkan daftar:</gray> <yellow>/register <password> <ulangi></yellow>"));
                }
            }
        }).delay(1, TimeUnit.SECONDS).repeat(1, TimeUnit.SECONDS).schedule();
        countdownTasks.put(uuid, task);
    }

    public void handleWrongPassword(Player player) {
        String ip = getIp(player);
        int tries = failedAttempts.merge(ip, 1, Integer::sum);
        if (tries < config.maxLoginAttempts) {
            int left = config.maxLoginAttempts - tries;
            player.sendMessage(mm.deserialize(config.prefix + "<red>Password salah! Sisa percobaan: <white>" + left + "</white></red>"));
            return;
        }
        failedAttempts.remove(ip);
        long now = System.currentTimeMillis();
        BanState prev = ipBans.get(ip);
        int newLevel = (prev == null) ? 1 : Math.min(3, prev.level + 1);
        long durationMs = switch (newLevel) {
            case 2 -> Duration.ofMinutes(1).toMillis();
            case 3 -> Duration.ofHours(1).toMillis();
            default -> 0L;
        };
        ipBans.put(ip, new BanState(newLevel, durationMs > 0 ? now + durationMs : 0L));
        if (newLevel == 1) {
            player.disconnect(mm.deserialize(config.kickWrongPassword));
        } else {
            String timeLabel = newLevel == 2 ? "1 menit" : "1 jam";
            player.disconnect(mm.deserialize(config.kickBanned.replace("{time}", timeLabel)));
        }
    }

    public String recordFailureAndGetKick(String ip) {
        int count = failedAttempts.merge(ip, 1, Integer::sum);
        if (count < config.maxLoginAttempts) {
            return null;
        }
        failedAttempts.remove(ip);
        long now = System.currentTimeMillis();
        BanState prev = ipBans.get(ip);
        int newLevel = Math.min(3, (prev == null ? 0 : prev.level) + 1);
        long durationMs = switch (newLevel) {
            case 2 -> 60_000L;
            case 3 -> 3_600_000L;
            default -> 0L;
        };
        ipBans.put(ip, new BanState(newLevel, durationMs > 0 ? now + durationMs : 0L));
        if (newLevel == 1) {
            return config.kickWrongPassword;
        }
        String timeLabel = newLevel == 2 ? "1 menit" : "1 jam";
        return config.kickBanned.replace("{time}", timeLabel);
    }

    public int getRemainingAttempts(String ip) {
        return Math.max(0, config.maxLoginAttempts - failedAttempts.getOrDefault(ip, 0));
    }

    public void resetAttempts(String ip) {
        failedAttempts.remove(ip);
        ipBans.remove(ip);
    }

    @Subscribe
    public void onPreLogin(PreLoginEvent event) {
        String ip = event.getConnection().getRemoteAddress().getAddress() != null
            ? event.getConnection().getRemoteAddress().getAddress().getHostAddress()
            : "";
        BanState ban = ipBans.get(ip);
        if (ban != null && ban.bannedUntilMs > 0) {
            long rem = ban.bannedUntilMs - System.currentTimeMillis();
            if (rem > 0) {
                long secs = Math.max(1, rem / 1000L);
                String label = secs >= 60 ? (secs / 60) + " menit" : secs + " detik";
                event.setResult(PreLoginEvent.PreLoginComponentResult.denied(
                    mm.deserialize(config.kickBanned.replace("{time}", label))
                ));
                return;
            }
        }

        if (config.maxAccountsPerIp > 0 && !ip.isEmpty()) {
            long onlineSameIp = server.getAllPlayers().stream()
                .filter(p -> ip.equals(getIp(p)))
                .count();
            if (onlineSameIp >= config.maxAccountsPerIp) {
                event.setResult(PreLoginEvent.PreLoginComponentResult.denied(
                    mm.deserialize(config.kickMaxIp.replace("{max}", String.valueOf(config.maxAccountsPerIp)))
                ));
                return;
            }
        }

        UUID offline = offlineUuid(event.getUsername());
        if (isFloodgateConnection(event.getConnection())) {
            floodgatePlayers.add(offline);
            return;
        }
        floodgatePlayers.remove(offline);
        if (database.isPremium(offline)) {
            event.setResult(PreLoginEvent.PreLoginComponentResult.forceOnlineMode());
        } else {
            event.setResult(PreLoginEvent.PreLoginComponentResult.forceOfflineMode());
        }
    }

    @Subscribe
    public void onGameProfileRequest(GameProfileRequestEvent event) {
        GameProfile profile = event.getGameProfile();
        if (profile.getId() != null && profile.getId().getMostSignificantBits() == 0L) {
            floodgatePlayers.add(offlineUuid(event.getUsername()));
            return;
        }
        UUID forcedUuid = offlineUuid(event.getUsername());
        event.setGameProfile(profile.withId(forcedUuid));
    }

    private void queueStatusTitle(UUID uuid, String title, String subtitle) {
        pendingTitles.put(uuid, new String[]{title, subtitle});
    }

    public void flushPendingTitle(UUID uuid, com.github.retrooper.packetevents.protocol.player.User user) {
        String[] pending = pendingTitles.remove(uuid);
        if (pending != null && user != null) {
            server.getScheduler().buildTask(plugin, () -> {
                user.sendPacket(new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleTimes(4, 50, 10));
                user.sendPacket(new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleSubtitle(mm.deserialize(pending[1])));
                user.sendPacket(new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleText(mm.deserialize(pending[0])));
            }).delay(Duration.ofMillis(500)).schedule();
        }
    }

    private void showStatusTitle(Player player, String title, String subtitle) {
        var user = com.github.retrooper.packetevents.PacketEvents.getAPI().getPlayerManager().getUser(player);
        if (user != null) {
            user.sendPacket(new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleTimes(4, 50, 10));
            user.sendPacket(new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleSubtitle(mm.deserialize(subtitle)));
            user.sendPacket(new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleText(mm.deserialize(title)));
            return;
        }
        player.showTitle(Title.title(
            mm.deserialize(title),
            mm.deserialize(subtitle),
            Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2500), Duration.ofMillis(500))
        ));
    }

    @Subscribe
    public void onPostLogin(PostLoginEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        String ip = getIp(player);

        // 0. Bedrock / Floodgate bypass login completely
        if (floodgatePlayers.contains(uuid)) {
            authenticated.add(uuid);
            database.updateLastLogin(uuid, ip);
            queueStatusTitle(uuid, "<aqua>ʙᴇᴅʀᴏᴄᴋ</aqua>", "<gray>Sesi Bedrock terverifikasi</gray>");
            return;
        }

        // 1. Premium auto-login
        if (player.isOnlineMode() && database.isPremium(uuid)) {
            authenticated.add(uuid);
            database.updateLastLogin(uuid, ip);
            player.sendMessage(mm.deserialize(config.prefix + config.autoLoginPremium));
            queueStatusTitle(uuid, "<gold>ᴘʀᴇᴍɪᴜᴍ</gold>", "<gray>Sesi Mojang terverifikasi</gray>");
            return;
        }

        // 2. IP session auto-login (measured from disconnect)
        IpSession sess = ipSessions.remove(uuid);
        if (sess != null && sess.ip.equals(ip)) {
            long elapsedMs = System.currentTimeMillis() - sess.disconnectAtMs;
            if (elapsedMs <= config.ipSessionSeconds * 1000L) {
                authenticated.add(uuid);
                database.updateLastLogin(uuid, ip);
                player.sendMessage(mm.deserialize(config.prefix + config.autoLoginSession));
                queueStatusTitle(uuid, "<green>ʀᴇsᴛᴏʀᴇᴅ sᴇssɪᴏɴ</green>", "<gray>Sesi IP dipulihkan otomatis</gray>");
                return;
            }
        }

        boolean registered = database.isRegistered(uuid);
        authenticated.remove(uuid);
        if (registered) {
            player.sendMessage(mm.deserialize(config.prefix + "<gray>Silahkan login:</gray> <green>/login <password></green>"));
        } else {
            player.sendMessage(mm.deserialize(config.prefix + "<gray>Akun belum terdaftar! Silahkan daftar:</gray> <yellow>/register <password> <ulangi></yellow>"));
        }
        startCountdownBar(player, registered);
    }

    @Subscribe
    public void onServerPreConnect(ServerPreConnectEvent event) {
        Player player = event.getPlayer();
        if (isAuthenticated(player.getUniqueId())) {
            return;
        }
        // 1.21.6+ (771+) are held in CONFIGURATION phase by LoginDialogService
        if (player.getProtocolVersion().getProtocol() >= 771) {
            return;
        }
        server.getServer(config.authServer).ifPresent(authServer -> {
            if (!event.getOriginalServer().equals(authServer)) {
                event.setResult(ServerPreConnectEvent.ServerResult.allowed(authServer));
            }
        });
    }

    @Subscribe
    public void onCommandExecute(CommandExecuteEvent event) {
        if (!(event.getCommandSource() instanceof Player player)) {
            return;
        }
        if (isAuthenticated(player.getUniqueId())) {
            return;
        }
        String base = event.getCommand().trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
        if (!ALLOWED_COMMANDS.contains(base)) {
            event.setResult(CommandExecuteEvent.CommandResult.denied());
            player.sendMessage(mm.deserialize(config.prefix + "<red>Harap login terlebih dahulu!</red>"));
        }
    }

    @Subscribe
    public void onPlayerChat(PlayerChatEvent event) {
        Player player = event.getPlayer();
        if (!isAuthenticated(player.getUniqueId())) {
            event.setResult(PlayerChatEvent.ChatResult.denied());
            player.sendMessage(mm.deserialize(config.prefix + "<red>Harap login terlebih dahulu sebelum mengirim chat!</red>"));
        }
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        hideCountdownBar(uuid);
        floodgatePlayers.remove(uuid);
        if (authenticated.remove(uuid)) {
            ipSessions.put(uuid, new IpSession(getIp(player), System.currentTimeMillis()));
        }
    }
}
