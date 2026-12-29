package com.github.vanes430.zenlogin.limbo.protocol;

import io.netty.buffer.ByteBuf;

public final class FinishConfigurationPacket implements LimboPacket {

    public static final FinishConfigurationPacket INSTANCE = new FinishConfigurationPacket();

    private FinishConfigurationPacket() {}

    @Override
    public void encode(ByteBuf buf, LimboProtocolVersion version) {
        // Empty packet
    }

    @Override
    public void decode(ByteBuf buf, LimboProtocolVersion version) {
        // Empty packet
    }
}
