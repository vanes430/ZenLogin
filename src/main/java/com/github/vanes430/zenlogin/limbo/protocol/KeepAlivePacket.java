package com.github.vanes430.zenlogin.limbo.protocol;

import io.netty.buffer.ByteBuf;

public final class KeepAlivePacket implements LimboPacket {

    private long id;

    public KeepAlivePacket() {}

    public KeepAlivePacket(long id) {
        this.id = id;
    }

    public long getId() {
        return id;
    }

    @Override
    public void encode(ByteBuf buf, LimboProtocolVersion version) {
        buf.writeLong(id);
    }

    @Override
    public void decode(ByteBuf buf, LimboProtocolVersion version) {
        this.id = buf.readLong();
    }
}
