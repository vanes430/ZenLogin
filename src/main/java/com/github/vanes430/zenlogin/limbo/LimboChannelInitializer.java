package com.github.vanes430.zenlogin.limbo;

import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelPipeline;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.Consumer;

/**
 * Wraps Velocity's original {@link ChannelInitializer} to inject ZenLogin's
 * fake-limbo handler into the Netty pipeline (adapted from Sonar's pattern).
 */
public final class LimboChannelInitializer extends ChannelInitializer<Channel> {

    public static final String HANDLER_NAME = "zenlogin-limbo-inbound";

    private static final MethodHandle INIT_CHANNEL_METHOD;

    static {
        try {
            INIT_CHANNEL_METHOD = MethodHandles.privateLookupIn(ChannelInitializer.class, MethodHandles.lookup())
                .findVirtual(ChannelInitializer.class, "initChannel", MethodType.methodType(void.class, Channel.class));
        } catch (Throwable t) {
            throw new ExceptionInInitializerError(t);
        }
    }

    private final ChannelInitializer<Channel> originalInitializer;
    private final Consumer<ChannelPipeline> pipelineInjector;

    public LimboChannelInitializer(
        ChannelInitializer<Channel> originalInitializer,
        Consumer<ChannelPipeline> pipelineInjector
    ) {
        this.originalInitializer = originalInitializer;
        this.pipelineInjector = pipelineInjector;
    }

    @Override
    protected void initChannel(Channel channel) throws Exception {
        if (!channel.isActive()) {
            return;
        }
        try {
            INIT_CHANNEL_METHOD.invokeExact(originalInitializer, channel);
        } catch (Throwable t) {
            throw new RuntimeException("Failed to invoke original ChannelInitializer", t);
        }
        if (channel.isActive()) {
            pipelineInjector.accept(channel.pipeline());
        }
    }
}
