package com.github.vanes430.zenlogin.limbo;

import com.velocitypowered.api.proxy.Player;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;

/**
 * Scaffold for the Netty-level fake limbo (inspired by Sonar).
 *
 * <p>Holds unauthenticated 1.21+ / 26.x players in a zero-backend virtual void state
 * before handing the connection over to the real backend server after /login or /register.
 */
public final class FakeLimboManager {

    private final Logger logger;
    private final Set<UUID> inLimbo = ConcurrentHashMap.newKeySet();

    public FakeLimboManager(Logger logger) {
        this.logger = logger;
    }

    public void enterLimbo(Player player) {
        inLimbo.add(player.getUniqueId());
        logger.debug("Player {} entered fake limbo state.", player.getUsername());
    }

    public void leaveLimbo(Player player) {
        if (inLimbo.remove(player.getUniqueId())) {
            logger.debug("Player {} left fake limbo state.", player.getUsername());
        }
    }

    public void clear(UUID uuid) {
        inLimbo.remove(uuid);
    }

    public boolean isInLimbo(UUID uuid) {
        return inLimbo.contains(uuid);
    }

    public int count() {
        return inLimbo.size();
    }
}
