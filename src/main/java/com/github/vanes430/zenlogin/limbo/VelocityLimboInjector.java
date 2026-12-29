package com.github.vanes430.zenlogin.limbo;

import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.slf4j.Logger;

/**
 * Injects {@link LimboChannelInitializer} into Velocity's ConnectionManager
 * (adapted from Sonar's VelocityInjector, using pure reflection so no Velocity
 * proxy internals are required on the compile classpath).
 */
public final class VelocityLimboInjector {

    private static final String MINECRAFT_DECODER = "minecraft-decoder";

    private VelocityLimboInjector() {}

    @SuppressWarnings("unchecked")
    public static boolean inject(Object proxyServer, Logger logger) {
        try {
            Class<?> velocityServerCls = Class.forName("com.velocitypowered.proxy.VelocityServer");
            Field cmField = velocityServerCls.getDeclaredField("cm");
            cmField.setAccessible(true);
            Object cm = cmField.get(proxyServer);

            Method getHolder = cm.getClass().getMethod("getServerChannelInitializer");
            Object holder = getHolder.invoke(cm);

            Field initField = holder.getClass().getDeclaredField("initializer");
            initField.setAccessible(true);
            ChannelInitializer<Channel> original = (ChannelInitializer<Channel>) initField.get(holder);

            ChannelInitializer<Channel> injected = new LimboChannelInitializer(original, pipeline -> {
                if (pipeline.get(LimboChannelInitializer.HANDLER_NAME) != null) {
                    return;
                }
                if (pipeline.get(MINECRAFT_DECODER) != null) {
                    pipeline.addAfter(MINECRAFT_DECODER, LimboChannelInitializer.HANDLER_NAME, new LimboInboundHandler());
                } else {
                    pipeline.addFirst(LimboChannelInitializer.HANDLER_NAME, new LimboInboundHandler());
                }
            });

            initField.set(holder, injected);
            logger.info("Injected ZenLogin fake-limbo handler into Velocity Netty pipeline.");
            return true;
        } catch (Exception e) {
            logger.warn("Failed to inject Netty fake-limbo handler (falling back to auth server): {}", e.getMessage());
            return false;
        }
    }
}
