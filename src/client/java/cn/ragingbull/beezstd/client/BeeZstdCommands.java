package cn.ragingbull.beezstd.client;

import cn.ragingbull.beezstd.BeeZstdState;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;

public final class BeeZstdCommands {
	private static final long UNIT_STEP = 1_000L;
	private static final String[] UNITS = {"B", "KB", "MB", "GB"};

	private BeeZstdCommands() {
	}

	public static void init() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> register(dispatcher));
	}

	private static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(ClientCommandManager.literal("beezstd")
			.executes(context -> beezstd$showStatus(context.getSource()))
			.then(ClientCommandManager.argument("command", StringArgumentType.greedyString())
				.suggests((context, builder) -> {
					String remaining = builder.getRemainingLowerCase();
					if ("status".startsWith(remaining)) {
						builder.suggest("status");
					}
					return builder.buildFuture();
				})
				.executes(context -> beezstd$execute(context.getSource(), StringArgumentType.getString(context, "command")))));
	}

	private static int beezstd$execute(FabricClientCommandSource source, String command) {
		String trimmedCommand = command.trim();
		if (trimmedCommand.isEmpty() || "status".equalsIgnoreCase(trimmedCommand)) {
			return beezstd$showStatus(source);
		}
		String[] parts = trimmedCommand.split("\\s+");
		if (parts.length == 2 && "setlevel".equalsIgnoreCase(parts[0])) {
			try {
				return beezstd$setLevel(source, Integer.parseInt(parts[1]));
			} catch (NumberFormatException exception) {
				for (MutableComponent line : beezstd$buildSetLevelFailureLines()) {
					source.sendError(line.copy());
				}
				return 0;
			}
		}
		if (parts.length == 2 && "setflush".equalsIgnoreCase(parts[0])) {
			try {
				return beezstd$setFlush(source, Integer.parseInt(parts[1]));
			} catch (NumberFormatException exception) {
				for (MutableComponent line : beezstd$buildSetFlushFailureLines()) {
					source.sendError(line.copy());
				}
				return 0;
			}
		}
		source.sendError(Component.literal("用法：/beezstd [status|setlevel <1-22>|setflush <毫秒>]").withStyle(ChatFormatting.RED));
		return 0;
	}

	private static int beezstd$showStatus(FabricClientCommandSource source) {
		ClientPacketListener packetListener = source.getClient().getConnection();
		Connection connection = packetListener != null ? packetListener.getConnection() : null;
		if (connection == null) {
			source.sendError(Component.literal("BeeZstd 状态不可用：当前未连接到服务器。").withStyle(ChatFormatting.RED));
			return 0;
		}
		BeeZstdState.Stats stats = BeeZstdState.getStats(connection);
		boolean active = BeeZstdState.isClientStreaming(connection);
		int compressionLevel = BeeZstdState.getCompressionLevel(connection);
		int flushIntervalMillis = BeeZstdState.getFlushIntervalMillis(connection);
		for (MutableComponent line : beezstd$buildStatusLines(stats, active, compressionLevel, flushIntervalMillis)) {
			source.sendFeedback(line.copy());
		}
		return 1;
	}

	private static int beezstd$setLevel(FabricClientCommandSource source, int level) {
		if (!BeeZstdState.isValidCompressionLevel(level)) {
			for (MutableComponent line : beezstd$buildSetLevelFailureLines()) {
				source.sendError(line.copy());
			}
			return 0;
		}
		ClientPacketListener packetListener = source.getClient().getConnection();
		if (packetListener == null) {
			source.sendError(Component.literal("BeeZstd 设置失败：当前未连接到服务器。").withStyle(ChatFormatting.RED));
			return 0;
		}
		packetListener.getConnection().send(new ServerboundChatCommandPacket("beezstd setlevel " + level));
		return 1;
	}

	private static int beezstd$setFlush(FabricClientCommandSource source, int flushIntervalMillis) {
		if (!BeeZstdState.isValidFlushIntervalMillis(flushIntervalMillis)) {
			for (MutableComponent line : beezstd$buildSetFlushFailureLines()) {
				source.sendError(line.copy());
			}
			return 0;
		}
		ClientPacketListener packetListener = source.getClient().getConnection();
		if (packetListener == null) {
			source.sendError(Component.literal("BeeZstd 设置失败：当前未连接到服务器。").withStyle(ChatFormatting.RED));
			return 0;
		}
		packetListener.getConnection().send(new ServerboundChatCommandPacket("beezstd setflush " + flushIntervalMillis));
		return 1;
	}

	static List<MutableComponent> beezstd$buildStatusLines(BeeZstdState.Stats stats, boolean active, int compressionLevel, int flushIntervalMillis) {
		return List.of(
			Component.literal("BeeZstd 状态").withStyle(ChatFormatting.GOLD),
			beezstd$labeledLine("压缩状态：", active ? "已启用" : "未启用", active ? ChatFormatting.GREEN : ChatFormatting.GRAY),
			beezstd$labeledLine("当前压缩等级：", Integer.toString(compressionLevel), ChatFormatting.AQUA),
			beezstd$labeledLine("当前 FLUSH 间隔：", flushIntervalMillis + " ms", ChatFormatting.AQUA),
			beezstd$labeledLine("代理→客户端（压缩后 / 压缩前）：", active
				? beezstd$formatBytes(stats.inboundCompressedBytes()) + " / " + beezstd$formatBytes(stats.inboundUncompressedBytes())
				: "暂无数据", active ? ChatFormatting.WHITE : ChatFormatting.GRAY),
			beezstd$labeledLine("客户端→代理（压缩后 / 压缩前）：", active
				? beezstd$formatBytes(stats.outboundCompressedBytes()) + " / " + beezstd$formatBytes(stats.outboundUncompressedBytes())
				: "暂无数据", active ? ChatFormatting.WHITE : ChatFormatting.GRAY),
			beezstd$labeledLine("代理→客户端压缩率：", active
				? beezstd$formatRatio(stats.inboundCompressedBytes(), stats.inboundUncompressedBytes())
				: "暂无数据", active && stats.inboundUncompressedBytes() > 0 ? ChatFormatting.GOLD : ChatFormatting.GRAY)
		);
	}

	static List<MutableComponent> beezstd$buildSetLevelFailureLines() {
		return List.of(Component.literal("BeeZstd 设置失败：压缩等级必须在 1 到 22 之间。").withStyle(ChatFormatting.RED));
	}

	static List<MutableComponent> beezstd$buildSetFlushFailureLines() {
		return List.of(Component.literal("BeeZstd 设置失败：FLUSH 间隔必须大于或等于 0 ms。").withStyle(ChatFormatting.RED));
	}

	static String beezstd$formatBytes(long bytes) {
		double value = bytes;
		int unitIndex = 0;
		while (value >= UNIT_STEP && unitIndex < UNITS.length - 1) {
			value /= UNIT_STEP;
			unitIndex++;
		}
		if (unitIndex == 0) {
			return bytes + " B";
		}
		return String.format(Locale.ROOT, "%.2f %s", value, UNITS[unitIndex]);
	}

	static String beezstd$formatRatio(long compressedBytes, long uncompressedBytes) {
		if (uncompressedBytes == 0) {
			return "暂无数据";
		}
		return String.format(Locale.ROOT, "%.2f%%", compressedBytes * 100.0 / uncompressedBytes);
	}

	private static MutableComponent beezstd$labeledLine(String label, String value, ChatFormatting valueColor) {
		return Component.literal(label).withStyle(ChatFormatting.YELLOW)
			.append(Component.literal(value).withStyle(valueColor));
	}
}
