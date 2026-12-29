package com.github.vanes430.zenlogin;

import com.github.vanes430.zenlogin.limbo.FakeLimboManager;
import com.github.vanes430.zenlogin.limbo.VelocityLimboInjector;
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
public final class ZenLogin {

    private final ProxyServer server;
    private final Logger logger;
    private final Path dataDirectory;
    private AuthDatabase database;
    private ZenConfig config;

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

        VelocityLimboInjector.inject(server, logger);

        FakeLimboManager limboManager = new FakeLimboManager(logger);
        AuthListener authListener = new AuthListener(this, server, database, config);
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
    }
}
