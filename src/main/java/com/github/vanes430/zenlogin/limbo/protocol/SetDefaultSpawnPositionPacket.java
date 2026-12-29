package com.github.vanes430.zenlogin.limbo.protocol;

import io.netty.buffer.ByteBuf;

public final class SetDefaultSpawnPositionPacket implements LimboPacket {

    private final String dimensionName;
    private final int x;
    private final int y;
    private final int z;

    public SetDefaultSpawnPositionPacket(String dimensionName, int x, int y, int z) {
        this.dimensionName = dimensionName;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    @Override
    public void encode(ByteBuf buf, LimboProtocolVersion version) {
        if (version.atLeast(LimboProtocolVersion.MINECRAFT_1_21_9)) {
            ProtocolUtil.writeString(buf, dimensionName);
        }
        long encoded = ((x & 0x3FFFFFFL) << 38) | ((y & 0x3FFFFFFL) << 12) | (z & 0xFFFL);
        buf.writeLong(encoded);
        buf.writeFloat(0f); // yaw
        if (version.atLeast(LimboProtocolVersion.MINECRAFT_1_21_9)) {
            buf.writeFloat(0f); // pitch
        }
    }
}
