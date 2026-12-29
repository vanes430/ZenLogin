package com.github.vanes430.zenlogin.api;

import java.util.UUID;

/**
 * Public API contract for integrating external Velocity plugins with ZenLogin.
 */
public interface ZenLoginAPI {

    boolean isAuthenticated(UUID offlineUuid);

    boolean isRegistered(UUID offlineUuid);

    boolean isPremium(UUID offlineUuid);

    String getHashAlgorithm();
}
