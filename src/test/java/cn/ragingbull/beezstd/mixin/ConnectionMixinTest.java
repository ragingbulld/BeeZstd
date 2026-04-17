package cn.ragingbull.beezstd.mixin;

import cn.ragingbull.beezstd.BeeZstdConfig;
import cn.ragingbull.beezstd.BeeZstdState;
import io.netty.channel.ChannelHandlerContext;
import java.lang.reflect.Method;
import net.minecraft.network.Connection;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ConnectionMixinTest {
	@Test
	void channelInactiveHookRemainsBoundToCleanupMethod() throws NoSuchMethodException {
		Method method = ConnectionMixin.class.getDeclaredMethod(
			"beezstd$clearFlagsOnInactive",
			ChannelHandlerContext.class,
			CallbackInfo.class
		);
		Inject inject = method.getAnnotation(Inject.class);
		assertNotNull(inject);
		assertEquals("channelInactive", inject.method()[0]);
	}

	@Test
	void clearStateRemovesStreamingFlagsAndFlushIntervalOverride() throws ReflectiveOperationException {
		Connection connection = new Connection(null);
		BeeZstdState.markClientStreaming(connection, true);
		BeeZstdState.setCompressionLevel(connection, 15);
		BeeZstdState.setFlushIntervalMillis(connection, 2);

		BeeZstdState.clearAll(connection);

		assertFalse(BeeZstdState.isClientStreaming(connection));
		assertEquals(BeeZstdConfig.getCompressionLevel(), BeeZstdState.getCompressionLevel(connection));
		assertEquals(BeeZstdConfig.getFlushIntervalMillis(), BeeZstdState.getFlushIntervalMillis(connection));
	}
}
