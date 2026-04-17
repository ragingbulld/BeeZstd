package cn.ragingbull.beezstd;

import cn.ragingbull.beezstd.mixin.ServerCommonPacketListenerImplAccessor;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public final class BeeZstdCommands {
	private static final long UNIT_STEP = 1_000L;
	private static final String[] UNITS = {"B", "KB", "MB", "GB"};

	private BeeZstdCommands() {
	}

	public static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
	}

	private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("beezstd")
			.executes(context -> beezstd$showStatus(context.getSource()))
			.then(Commands.literal("status")
				.executes(context -> beezstd$showStatus(context.getSource())))
			.then(Commands.literal("setlevel")
				.requires(source -> source.hasPermission(2))
				.then(Commands.argument("level", IntegerArgumentType.integer())
					.executes(context -> beezstd$setLevel(context.getSource(), IntegerArgumentType.getInteger(context, "level")))))
			.then(Commands.literal("setflush")
				.requires(source -> source.hasPermission(2))
				.then(Commands.argument("millis", IntegerArgumentType.integer())
					.executes(context -> beezstd$setFlush(context.getSource(), IntegerArgumentType.getInteger(context, "millis"))))));
	}

	private static int beezstd$showStatus(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		Connection connection = ((ServerCommonPacketListenerImplAccessor) source.getPlayerOrException().connection).beezstd$getConnection();
		BeeZstdState.Stats stats = BeeZstdState.getStats(connection);
		boolean active = BeeZstdState.isServerStreaming(connection) || BeeZstdState.isClientStreaming(connection);
		int compressionLevel = BeeZstdState.getCompressionLevel(connection);
		int flushIntervalMillis = BeeZstdState.getFlushIntervalMillis(connection);
		for (MutableComponent line : beezstd$buildStatusLines(stats, active, compressionLevel, flushIntervalMillis)) {
			source.sendSuccess(() -> line.copy(), false);
		}
		return 1;
	}

	private static int beezstd$setLevel(CommandSourceStack source, int level) {
		if (!BeeZstdState.isValidCompressionLevel(level)) {
			for (MutableComponent line : beezstd$buildSetLevelFailureLines()) {
				source.sendFailure(line.copy());
			}
			return 0;
		}
		BeeZstdConfig.setCompressionLevel(level);
		for (MutableComponent line : beezstd$buildSetLevelSuccessLines(level)) {
			source.sendSuccess(() -> line.copy(), false);
		}
		return 1;
	}

	private static int beezstd$setFlush(CommandSourceStack source, int flushIntervalMillis) {
		if (!BeeZstdState.isValidFlushIntervalMillis(flushIntervalMillis)) {
			for (MutableComponent line : beezstd$buildSetFlushFailureLines()) {
				source.sendFailure(line.copy());
			}
			return 0;
		}
		BeeZstdConfig.setFlushIntervalMillis(flushIntervalMillis);
		for (MutableComponent line : beezstd$buildSetFlushSuccessLines(flushIntervalMillis)) {
			source.sendSuccess(() -> line.copy(), false);
		}
		return 1;
	}

	static List<MutableComponent> beezstd$buildStatusLines(BeeZstdState.Stats stats, boolean active, int compressionLevel, int flushIntervalMillis) {
		return List.of(
			Component.literal("BeeZstd 状态").withStyle(ChatFormatting.GOLD),
			beezstd$labeledLine("压缩状态：", active ? "已启用" : "未启用", active ? ChatFormatting.GREEN : ChatFormatting.GRAY),
			beezstd$labeledLine("当前压缩等级：", Integer.toString(compressionLevel), ChatFormatting.AQUA),
			beezstd$labeledLine("当前 FLUSH 间隔：", flushIntervalMillis + " ms", ChatFormatting.AQUA),
			beezstd$labeledLine("服务端→客户端（压缩后 / 压缩前）：", active
				? beezstd$formatBytes(stats.outboundCompressedBytes()) + " / " + beezstd$formatBytes(stats.outboundUncompressedBytes())
				: "暂无数据", active ? ChatFormatting.WHITE : ChatFormatting.GRAY),
			beezstd$labeledLine("客户端→服务端（压缩后 / 压缩前）：", active
				? beezstd$formatBytes(stats.inboundCompressedBytes()) + " / " + beezstd$formatBytes(stats.inboundUncompressedBytes())
				: "暂无数据", active ? ChatFormatting.WHITE : ChatFormatting.GRAY),
			beezstd$labeledLine("服务端→客户端压缩率：", active
				? beezstd$formatRatio(stats.outboundCompressedBytes(), stats.outboundUncompressedBytes())
				: "暂无数据", active && stats.outboundUncompressedBytes() > 0 ? ChatFormatting.GOLD : ChatFormatting.GRAY)
		);
	}

	static List<MutableComponent> beezstd$buildSetLevelSuccessLines(int level) {
		return List.of(
			Component.literal("BeeZstd 设置成功").withStyle(ChatFormatting.GOLD),
			beezstd$labeledLine("压缩等级已更新为：", Integer.toString(level), ChatFormatting.AQUA),
			beezstd$labeledLine("说明：", "新等级将对后续建立的连接生效，当前连接不受影响。", ChatFormatting.GRAY)
		);
	}

	static List<MutableComponent> beezstd$buildSetLevelFailureLines() {
		return List.of(Component.literal("BeeZstd 设置失败：压缩等级必须在 1 到 22 之间。").withStyle(ChatFormatting.RED));
	}

	static List<MutableComponent> beezstd$buildSetFlushSuccessLines(int flushIntervalMillis) {
		return List.of(
			Component.literal("BeeZstd 设置成功").withStyle(ChatFormatting.GOLD),
			beezstd$labeledLine("FLUSH 间隔已更新为：", flushIntervalMillis + " ms", ChatFormatting.AQUA),
			beezstd$labeledLine("说明：", "新间隔将对后续建立的连接生效，当前连接不受影响。", ChatFormatting.GRAY)
		);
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
