package com.github.vanes430.zenlogin.limbo.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/**
 * Encodes a {@link LimboPacket} into a length-prefixed Netty {@link ByteBuf}
 * ready to be written directly to a Minecraft client channel.
 */
public final class LimboPacketFrameEncoder {

    private LimboPacketFrameEncoder() {}

    public static ByteBuf encode(int packetId, LimboPacket packet, LimboProtocolVersion version) {
        ByteBuf body = Unpooled.buffer();
        try {
            ProtocolUtil.writeVarInt(body, packetId);
            packet.encode(body, version);

            ByteBuf frame = Unpooled.buffer(body.readableBytes() + 5);
            ProtocolUtil.writeVarInt(frame, body.readableBytes());
            frame.writeBytes(body);
            return frame;
        } finally {
            body.release();
        }
    }
}
