package cn.ragingbull.beezstd;

import io.netty.buffer.Unpooled;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.login.ClientboundLoginCompressionPacket;
import net.minecraft.resources.ResourceLocation;
import cn.ragingbull.beezstd.mixin.ServerLoginPacketListenerImplAccessor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;

public final class BeeZstdNegotiation {
	public static final ResourceLocation CHANNEL = ResourceLocation.fromNamespaceAndPath(BeeZstdMod.MOD_ID, "login_query");
	public static final int PROTOCOL_VERSION = 1;

	private BeeZstdNegotiation() {
	}

	public static void init() {
		ServerLoginConnectionEvents.QUERY_START.register(BeeZstdNegotiation::onQueryStart);
		ServerLoginNetworking.registerGlobalReceiver(CHANNEL, BeeZstdNegotiation::onQueryResponse);
		ServerLoginConnectionEvents.DISCONNECT.register((handler, server) -> {
			Connection connection = ((ServerLoginPacketListenerImplAccessor) handler).beezstd$getConnection();
			BeeZstdState.clearServer(connection);
			BeeZstdState.clearCompressionLevel(connection);
			BeeZstdState.clearFlushIntervalMillis(connection);
			BeeZstdState.clearStats(connection);
		});
	}

	private static void onQueryStart(ServerLoginPacketListenerImpl handler, MinecraftServer server, net.fabricmc.fabric.api.networking.v1.LoginPacketSender sender, ServerLoginNetworking.LoginSynchronizer synchronizer) {
		Connection connection = ((ServerLoginPacketListenerImplAccessor) handler).beezstd$getConnection();
		BeeZstdState.clearServer(connection);
		BeeZstdState.clearCompressionLevel(connection);
		BeeZstdState.clearFlushIntervalMillis(connection);
		if (connection.isMemoryConnection()) {
			return;
		}
		FriendlyByteBuf payload = new FriendlyByteBuf(Unpooled.buffer());
		new BeeZstdLoginPayload(
			PROTOCOL_VERSION,
			BeeZstdState.STREAM_THRESHOLD,
			BeeZstdConfig.getCompressionLevel(),
			BeeZstdConfig.getFlushIntervalMillis()
		).write(payload);
		sender.sendPacket(CHANNEL, payload);
	}

	private static void onQueryResponse(MinecraftServer server, ServerLoginPacketListenerImpl handler, boolean understood, FriendlyByteBuf buf, ServerLoginNetworking.LoginSynchronizer synchronizer, net.fabricmc.fabric.api.networking.v1.PacketSender responseSender) {
		Connection connection = ((ServerLoginPacketListenerImplAccessor) handler).beezstd$getConnection();
		if (connection.isMemoryConnection() || !understood || buf == null || !buf.isReadable()) {
			BeeZstdState.clearServer(connection);
			BeeZstdState.clearCompressionLevel(connection);
			BeeZstdState.clearFlushIntervalMillis(connection);
			if (BeeZstdConfig.isForceClientMod()) {
				handler.disconnect(Component.literal("该服务器要求安装 BeeZstd 客户端模组。"));
			}
			return;
		}

		int version = buf.readVarInt();
		boolean enabled = buf.readBoolean();
		if (version != PROTOCOL_VERSION || !enabled) {
			BeeZstdState.clearServer(connection);
			BeeZstdState.clearCompressionLevel(connection);
			BeeZstdState.clearFlushIntervalMillis(connection);
			if (BeeZstdConfig.isForceClientMod()) {
				handler.disconnect(Component.literal("该服务器要求安装 BeeZstd 客户端模组。"));
			}
			return;
		}

		BeeZstdState.markServerStreaming(connection, true);
		BeeZstdState.setCompressionLevel(connection, BeeZstdConfig.getCompressionLevel());
		BeeZstdState.setFlushIntervalMillis(connection, BeeZstdConfig.getFlushIntervalMillis());
		CompletableFuture<Void> compressionReady = new CompletableFuture<>();
		synchronizer.waitFor(compressionReady);
		connection.send(new ClientboundLoginCompressionPacket(BeeZstdState.STREAM_THRESHOLD), PacketSendListener.thenRun(() -> {
			connection.setupCompression(BeeZstdState.STREAM_THRESHOLD, true);
			compressionReady.complete(null);
		}));
		BeeZstdMod.LOGGER.info(
			"BeeZstd negotiated streaming compression for {} with level {} and flushIntervalMillis {}",
			connection.getRemoteAddress(),
			BeeZstdState.getCompressionLevel(connection),
			BeeZstdState.getFlushIntervalMillis(connection)
		);
	}
}
