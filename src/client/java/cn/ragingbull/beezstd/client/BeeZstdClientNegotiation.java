package cn.ragingbull.beezstd.client;

import cn.ragingbull.beezstd.BeeZstdConfig;
import cn.ragingbull.beezstd.BeeZstdLoginPayload;
import cn.ragingbull.beezstd.BeeZstdMod;
import cn.ragingbull.beezstd.BeeZstdNegotiation;
import cn.ragingbull.beezstd.BeeZstdState;
import cn.ragingbull.beezstd.client.mixin.ClientLoginNetworkHandlerAccessor;
import io.netty.buffer.Unpooled;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;

public final class BeeZstdClientNegotiation {
	private BeeZstdClientNegotiation() {
	}

	public static void init() {
		ClientLoginConnectionEvents.INIT.register((handler, client) -> {
			Connection connection = ((ClientLoginNetworkHandlerAccessor) handler).beezstd$getConnection();
			BeeZstdState.clearClient(connection);
			BeeZstdState.clearCompressionLevel(connection);
			BeeZstdState.clearFlushIntervalMillis(connection);
			BeeZstdState.clearStats(connection);
		});
		ClientLoginConnectionEvents.DISCONNECT.register((handler, client) -> {
			Connection connection = ((ClientLoginNetworkHandlerAccessor) handler).beezstd$getConnection();
			BeeZstdState.clearClient(connection);
			BeeZstdState.clearCompressionLevel(connection);
			BeeZstdState.clearFlushIntervalMillis(connection);
			BeeZstdState.clearStats(connection);
		});
		ClientLoginNetworking.registerGlobalReceiver(BeeZstdNegotiation.CHANNEL, BeeZstdClientNegotiation::onQuery);
	}

	private static CompletableFuture<FriendlyByteBuf> onQuery(Minecraft client, ClientHandshakePacketListenerImpl handler, FriendlyByteBuf buf, java.util.function.Consumer<net.minecraft.network.PacketSendListener> callbacksConsumer) {
		Connection connection = ((ClientLoginNetworkHandlerAccessor) handler).beezstd$getConnection();
		BeeZstdLoginPayload payload = BeeZstdLoginPayload.read(buf);
		boolean enabled = payload.protocolVersion() == BeeZstdNegotiation.PROTOCOL_VERSION && !connection.isMemoryConnection();
		BeeZstdState.markClientStreaming(connection, enabled);
		if (enabled) {
			BeeZstdState.setCompressionLevel(connection, payload.compressionLevel());
			BeeZstdState.setFlushIntervalMillis(connection, payload.flushIntervalMillis());
		} else {
			BeeZstdState.clearCompressionLevel(connection);
			BeeZstdState.clearFlushIntervalMillis(connection);
		}
		FriendlyByteBuf response = new FriendlyByteBuf(Unpooled.buffer());
		response.writeVarInt(payload.protocolVersion());
		response.writeBoolean(enabled);
		BeeZstdMod.LOGGER.info(
			"BeeZstd client negotiation for {} -> {} with level {} and flushIntervalMillis {}",
			connection.getRemoteAddress(),
			enabled,
			enabled ? BeeZstdState.getCompressionLevel(connection) : BeeZstdConfig.getCompressionLevel(),
			enabled ? BeeZstdState.getFlushIntervalMillis(connection) : BeeZstdConfig.getFlushIntervalMillis()
		);
		return CompletableFuture.completedFuture(response);
	}
}
