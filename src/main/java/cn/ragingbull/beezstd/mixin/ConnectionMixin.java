package cn.ragingbull.beezstd.mixin;

import cn.ragingbull.beezstd.BeeZstdState;
import cn.ragingbull.beezstd.BeeZstdStreamDecoder;
import cn.ragingbull.beezstd.BeeZstdStreamEncoder;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
abstract class ConnectionMixin {
	@Shadow
	private Channel channel;

	@Inject(method = "setupCompression", at = @At("HEAD"), cancellable = true)
	private void beezstd$setupCompression(int threshold, boolean validateDecompressed, CallbackInfo ci) {
		Connection connection = (Connection) (Object) this;
		if (connection.isMemoryConnection()) {
			BeeZstdState.clearServer(connection);
			BeeZstdState.clearClient(connection);
			BeeZstdState.clearCompressionLevel(connection);
			BeeZstdState.clearFlushIntervalMillis(connection);
			BeeZstdState.clearFlushIntervalMillis(connection);
			return;
		}
		if (!BeeZstdState.isServerStreaming(connection) && !BeeZstdState.isClientStreaming(connection)) {
			return;
		}
		if (channel == null) {
			return;
		}

		ChannelPipeline pipeline = channel.pipeline();
		if (threshold >= 0) {
			beezstd$removeIfPresent(pipeline, "decompress");
			beezstd$removeIfPresent(pipeline, "compress");
			beezstd$replaceAfter(pipeline, "splitter", "beezstd_decompress", new BeeZstdStreamDecoder(connection));
			beezstd$replaceAfter(pipeline, "prepender", "beezstd_compress", new BeeZstdStreamEncoder(connection, BeeZstdState.getCompressionLevel(connection), BeeZstdState.getFlushIntervalMillis(connection)));
		} else {
			beezstd$removeIfPresent(pipeline, "beezstd_decompress");
			beezstd$removeIfPresent(pipeline, "beezstd_compress");
			BeeZstdState.clearServer(connection);
			BeeZstdState.clearClient(connection);
			BeeZstdState.clearCompressionLevel(connection);
			BeeZstdState.clearFlushIntervalMillis(connection);
		}
		ci.cancel();
	}

	@Inject(method = "channelInactive", at = @At("HEAD"))
	private void beezstd$clearFlagsOnInactive(ChannelHandlerContext context, CallbackInfo ci) {
		Connection connection = (Connection) (Object) this;
		BeeZstdState.clearServer(connection);
		BeeZstdState.clearClient(connection);
		BeeZstdState.clearCompressionLevel(connection);
	}

	@Unique
	private static void beezstd$replaceAfter(ChannelPipeline pipeline, String baseName, String handlerName, ChannelHandler handler) {
		beezstd$removeIfPresent(pipeline, handlerName);
		pipeline.addAfter(baseName, handlerName, handler);
	}

	@Unique
	private static void beezstd$removeIfPresent(ChannelPipeline pipeline, String handlerName) {
		if (pipeline.get(handlerName) != null) {
			pipeline.remove(handlerName);
		}
	}
}
