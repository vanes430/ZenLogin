package com.github.vanes430.zenlogin.limbo;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;

/**
 * Inbound Netty handler attached after Velocity's Minecraft decoder.
 * Tracks per-connection limbo state cleanly without interfering with normal traffic.
 */
public final class LimboInboundHandler extends ChannelInboundHandlerAdapter {

    private volatile LimboProtocolState state = LimboProtocolState.HANDSHAKE;

    public LimboProtocolState getState() {
        return state;
    }

    public void setState(LimboProtocolState state) {
        this.state = state;
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        super.channelRead(ctx, msg);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) throws Exception {
        super.exceptionCaught(ctx, cause);
    }
}
