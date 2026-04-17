package cn.ragingbull.beezstd.mixin;

import cn.ragingbull.beezstd.BeeZstdState;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerLoginPacketListenerImpl.class)
abstract class ServerLoginPacketListenerImplMixin {
	@Redirect(method = "verifyLoginAndFinishConnectionSetup", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;getCompressionThreshold()I"))
	private int beezstd$overrideCompressionThreshold(MinecraftServer server) {
		Connection connection = ((ServerLoginPacketListenerImplAccessor) this).beezstd$getConnection();
		if (BeeZstdState.isServerStreaming(connection) && !connection.isMemoryConnection()) {
			return BeeZstdState.STREAM_THRESHOLD;
		}
		return server.getCompressionThreshold();
	}
}
