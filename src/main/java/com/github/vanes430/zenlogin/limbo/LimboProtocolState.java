package com.github.vanes430.zenlogin.limbo;

/**
 * Modern Minecraft (1.21+ / 26.x) connection state machine for fake limbo.
 */
public enum LimboProtocolState {
    HANDSHAKE,
    LOGIN,
    CONFIGURATION,
    PLAY
}
