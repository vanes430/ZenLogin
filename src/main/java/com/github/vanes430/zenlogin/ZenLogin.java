package com.github.vanes430.zenlogin;

import com.github.vanes430.zenlogin.config.ZenConfig;
import com.github.vanes430.zenlogin.database.AuthDatabase;
import com.github.vanes430.zenlogin.security.PasswordHasher;
import com.github.vanes430.zenlogin.service.LoginDialogService;
import com.github.vanes430.zenlogin.listener.AuthListener;
import com.github.vanes430.zenlogin.api.ZenLoginAPI;
import com.github.vanes430.zenlogin.command.AuthCommands;
import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import java.nio.file.Path;
import net.byteflux.libby.Library;
import net.byteflux.libby.VelocityLibraryManager;
import org.slf4j.Logger;

@Plugin(
    id = "zenlogin",
    name = "ZenLogin",
    version = "1.0.0",
    description = "Custom Velocity login plugin",
    authors = {"vanes430"}
)
public final class ZenLogin implements ZenLoginAPI {

    private static volatile ZenLoginAPI apiInstance;

    private final ProxyServer server;
    private final Logger logger;
    private final Path dataDirectory;
    private AuthDatabase database;
    private ZenConfig config;
    private AuthListener authListener;

    public static ZenLoginAPI getAPI() {
        return apiInstance;
    }

    @Inject
    public ZenLogin(ProxyServer server, Logger logger, @DataDirectory Path dataDirectory) {
        this.server = server;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        loadLibraries();

        this.config = new ZenConfig(dataDirectory);
        try {
            config.load();
        } catch (Exception e) {
            logger.error("Failed to load ZenLogin configuration", e);
            return;
        }

        this.database = new AuthDatabase(dataDirectory);
        try {
            database.init();
        } catch (Exception e) {
            logger.error("Failed to initialize ZenLogin SQLite database", e);
            return;
        }

        String configuredAlgo = config.hashAlgorithm.trim().toUpperCase(java.util.Locale.ROOT);
        String dbAlgo = database.getMeta("hash_algorithm").orElse(null);
        if (dbAlgo == null || dbAlgo.isBlank()) {
            database.setMeta("hash_algorithm", configuredAlgo);
            PasswordHasher.setAlgorithm(configuredAlgo);
            logger.info("Locked database hash_algorithm to {}", configuredAlgo);
        } else {
            String normalizedDb = dbAlgo.trim().toUpperCase(java.util.Locale.ROOT);
            if (!normalizedDb.equals(configuredAlgo)) {
                logger.warn("Config hash-algorithm '{}' ditolak! Database terkunci ke '{}'. Tetap memakai '{}'.",
                    configuredAlgo, normalizedDb, normalizedDb);
            }
            config.hashAlgorithm = normalizedDb;
            PasswordHasher.setAlgorithm(normalizedDb);
        }

        this.authListener = new AuthListener(this, server, database, config);
        apiInstance = this;
        server.getEventManager().register(this, authListener);

        AuthCommands commands = new AuthCommands(database, authListener, config);
        commands.register(server.getCommandManager(), this);

        if (server.getPluginManager().isLoaded("packetevents")) {
            LoginDialogService dialogService = new LoginDialogService(database, authListener, config, logger);
            dialogService.register();
            server.getEventManager().register(this, dialogService);
            authListener.setOnAuthenticated(dialogService::release);
        }

        logger.info("ZenLogin enabled!");
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        if (database != null) {
            database.close();
        }
    }

    @Override
    public boolean isAuthenticated(java.util.UUID offlineUuid) {
        return authListener != null && authListener.isAuthenticated(offlineUuid);
    }

    @Override
    public boolean isRegistered(java.util.UUID offlineUuid) {
        return database != null && database.isRegistered(offlineUuid);
    }

    @Override
    public boolean isPremium(java.util.UUID offlineUuid) {
        return database != null && database.isPremium(offlineUuid);
    }

    @Override
    public String getHashAlgorithm() {
        return config != null ? config.hashAlgorithm : "SHA-512";
    }

    private void loadLibraries() {
        VelocityLibraryManager<ZenLogin> libManager =
            new VelocityLibraryManager<>(logger, dataDirectory, server.getPluginManager(), this);
        libManager.addMavenCentral();
        libManager.loadLibrary(Library.builder()
            .groupId("org{}xerial")
            .artifactId("sqlite-jdbc")
            .version("3.49.1.0")
            .build());
        libManager.loadLibrary(Library.builder()
            .groupId("dev{}dejvokep")
            .artifactId("boosted-yaml")
            .version("1.3.8")
            .build());
        libManager.loadLibrary(Library.builder()
            .groupId("org{}springframework{}security")
            .artifactId("spring-security-crypto")
            .version("7.2.1")
            .build());
        libManager.loadLibrary(Library.builder()
            .groupId("org{}bouncycastle")
            .artifactId("bcprov-jdk18on")
            .version("1.87")
            .build());
        libManager.loadLibrary(Library.builder()
            .groupId("commons-logging")
            .artifactId("commons-logging")
            .version("1.3.5")
            .build());
    }
}
