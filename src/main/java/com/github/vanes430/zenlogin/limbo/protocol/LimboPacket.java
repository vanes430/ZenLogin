package com.github.vanes430.zenlogin.limbo.protocol;

import io.netty.buffer.ByteBuf;

public interface LimboPacket {
    void encode(ByteBuf buf, LimboProtocolVersion version);

    default void decode(ByteBuf buf, LimboProtocolVersion version) {
        throw new UnsupportedOperationException("Packet decoding not supported: " + getClass().getSimpleName());
    }
}
