package cn.ragingbull.beezstd.velocity;

import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;

public final class BeeZstdVelocityCompressionSwitcher extends ChannelInboundHandlerAdapter {

    private final Object connection;

    public BeeZstdVelocityCompressionSwitcher(Object connection) {
        this.connection = connection;
    }

    public static void installIfNeeded(ChannelPipeline pipeline, Object connection) {
        if (pipeline.get("beezstd-switcher") == null) {
            try {
                pipeline.addLast("beezstd-switcher", new BeeZstdVelocityCompressionSwitcher(connection));
            } catch (Exception exception) {
                BeeZstdVelocityState.disable(connection, "pipeline install failure");
                throw exception;
            }
        }
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext context, Object event) throws Exception {
        String eventName = String.valueOf(event);
        if (eventName.contains("COMPRESSION_ENABLED") && BeeZstdVelocityState.isEnabled(connection)) {
            cleanup(context.pipeline());
            ensureFrameEncoder(context.pipeline());
            replaceBefore(context.pipeline(), "minecraft-decoder", "beezstd-compression-decoder", new BeeZstdVelocityStreamDecoder());
            replaceBefore(
                    context.pipeline(),
                    "minecraft-encoder",
                    "beezstd-compression-encoder",
                    new BeeZstdVelocityStreamEncoder(
                            BeeZstdVelocityState.getCompressionLevel(connection),
                            BeeZstdVelocityState.getFlushIntervalMillis(connection)
                    )
            );
        }
        if (eventName.contains("COMPRESSION_DISABLED")) {
            cleanup(context.pipeline());
            BeeZstdVelocityState.clear(connection);
        }
        super.userEventTriggered(context, event);
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext context) {
        cleanup(context.pipeline());
        BeeZstdVelocityState.clear(connection);
    }

    private static void cleanup(ChannelPipeline pipeline) {
        removeIfPresent(pipeline, "compression-decoder");
        removeIfPresent(pipeline, "compression-encoder");
        removeIfPresent(pipeline, "beezstd-compression-decoder");
        removeIfPresent(pipeline, "beezstd-compression-encoder");
    }

    private static void ensureFrameEncoder(ChannelPipeline pipeline) {
        if (pipeline.get("frame-encoder") == null) {
            try {
                Class<?> encoderClass = Class.forName("com.velocitypowered.proxy.protocol.netty.MinecraftVarintLengthEncoder");
                ChannelHandler encoder = (ChannelHandler) encoderClass.getField("INSTANCE").get(null);
                pipeline.addBefore("minecraft-decoder", "frame-encoder", encoder);
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Unable to restore Velocity frame encoder", exception);
            }
        }
    }

    private static void removeIfPresent(ChannelPipeline pipeline, String name) {
        if (pipeline.get(name) != null) {
            pipeline.remove(name);
        }
    }

    private static void replaceBefore(ChannelPipeline pipeline, String baseName, String name, ChannelHandler handler) {
        removeIfPresent(pipeline, name);
        pipeline.addBefore(baseName, name, handler);
    }
}
