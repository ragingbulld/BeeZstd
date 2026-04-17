package cn.ragingbull.beezstd.velocity;

import io.netty.channel.ChannelHandlerAdapter;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class BeeZstdVelocityCompressionSwitcherTest {

    @Test
    void installsBeeZstdHandlersWhenCompressionEnabledEventArrives() {
        Object connection = new Object();
        BeeZstdVelocityState.enable(connection, 7, 5);
        EmbeddedChannel channel = new EmbeddedChannel();
        ChannelHandlerAdapter frameEncoder = new ChannelHandlerAdapter() {
        };
        channel.pipeline().addLast("frame-encoder", frameEncoder);
        channel.pipeline().addLast("minecraft-decoder", new ChannelInboundHandlerAdapter());
        channel.pipeline().addLast("compression-decoder", new ChannelInboundHandlerAdapter());
        channel.pipeline().addLast("minecraft-encoder", new ChannelHandlerAdapter() {
        });
        channel.pipeline().addLast("compression-encoder", new ChannelHandlerAdapter() {
        });

        BeeZstdVelocityCompressionSwitcher.installIfNeeded(channel.pipeline(), connection);
        assertNotNull(channel.pipeline().get("beezstd-switcher"));

        channel.pipeline().fireUserEventTriggered("COMPRESSION_ENABLED");

        assertNull(channel.pipeline().get("compression-decoder"));
        assertNull(channel.pipeline().get("compression-encoder"));
        assertSame(frameEncoder, channel.pipeline().get("frame-encoder"));
        assertInstanceOf(BeeZstdVelocityStreamDecoder.class, channel.pipeline().get("beezstd-compression-decoder"));
        assertInstanceOf(BeeZstdVelocityStreamEncoder.class, channel.pipeline().get("beezstd-compression-encoder"));

        channel.finishAndReleaseAll();
    }
}
