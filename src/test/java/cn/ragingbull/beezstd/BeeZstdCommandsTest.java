package cn.ragingbull.beezstd;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.MutableComponent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BeeZstdCommandsTest {
	@Test
	void beezstdFormatsByteUnitsWithTwoDecimals() {
		assertEquals("999 B", BeeZstdCommands.beezstd$formatBytes(999));
		assertEquals("24.16 KB", BeeZstdCommands.beezstd$formatBytes(24_160));
		assertEquals("12.80 MB", BeeZstdCommands.beezstd$formatBytes(12_800_000));
		assertEquals("1.50 GB", BeeZstdCommands.beezstd$formatBytes(1_500_000_000L));
	}

	@Test
	void beezstdFormatsCompressRatioFromOutboundStats() {
		assertEquals("14.02%", BeeZstdCommands.beezstd$formatRatio(12_800_000, 91_300_000));
		assertEquals("暂无数据", BeeZstdCommands.beezstd$formatRatio(0, 0));
	}

	@Test
	void beezstdBuildsFormalStatusLinesForActiveConnection() {
		BeeZstdState.Stats stats = new BeeZstdState.Stats();
		stats.addOutbound(91_300_000, 12_800_000);
		stats.addInbound(24_160, 24_290);

		List<MutableComponent> lines = BeeZstdCommands.beezstd$buildStatusLines(stats, true, 7, 3);

		assertEquals(List.of(
			"BeeZstd 状态",
			"压缩状态：已启用",
			"当前压缩等级：7",
			"当前 FLUSH 间隔：3 ms",
			"服务端→客户端（压缩后 / 压缩前）：12.80 MB / 91.30 MB",
			"客户端→服务端（压缩后 / 压缩前）：24.16 KB / 24.29 KB",
			"服务端→客户端压缩率：14.02%"
		), beezstd$lineStrings(lines));
		assertEquals(ChatFormatting.GOLD.getColor(), lines.get(0).getStyle().getColor().getValue());
		assertEquals(ChatFormatting.GREEN.getColor(), lines.get(1).getSiblings().get(0).getStyle().getColor().getValue());
		assertEquals(ChatFormatting.GOLD.getColor(), lines.get(6).getSiblings().get(0).getStyle().getColor().getValue());
	}

	@Test
	void beezstdBuildsFormalStatusLinesForInactiveConnection() {
		List<MutableComponent> lines = BeeZstdCommands.beezstd$buildStatusLines(new BeeZstdState.Stats(), false, 5, 0);

		assertEquals(List.of(
			"BeeZstd 状态",
			"压缩状态：未启用",
			"当前压缩等级：5",
			"当前 FLUSH 间隔：0 ms",
			"服务端→客户端（压缩后 / 压缩前）：暂无数据",
			"客户端→服务端（压缩后 / 压缩前）：暂无数据",
			"服务端→客户端压缩率：暂无数据"
		), beezstd$lineStrings(lines));
		assertEquals(ChatFormatting.GRAY.getColor(), lines.get(1).getSiblings().get(0).getStyle().getColor().getValue());
		assertEquals(ChatFormatting.GRAY.getColor(), lines.get(6).getSiblings().get(0).getStyle().getColor().getValue());
	}

	@Test
	void beezstdBuildsSetLevelSuccessLines() {
		List<MutableComponent> lines = BeeZstdCommands.beezstd$buildSetLevelSuccessLines(9);

		assertEquals(List.of(
			"BeeZstd 设置成功",
			"压缩等级已更新为：9",
			"说明：新等级将对后续建立的连接生效，当前连接不受影响。"
		), beezstd$lineStrings(lines));
	}

	@Test
	void beezstdBuildsSetLevelFailureLines() {
		List<MutableComponent> lines = BeeZstdCommands.beezstd$buildSetLevelFailureLines();

		assertEquals(List.of(
			"BeeZstd 设置失败：压缩等级必须在 1 到 22 之间。"
		), beezstd$lineStrings(lines));
	}

	@Test
	void beezstdBuildsSetFlushSuccessLines() {
		List<MutableComponent> lines = BeeZstdCommands.beezstd$buildSetFlushSuccessLines(5);

		assertEquals(List.of(
			"BeeZstd 设置成功",
			"FLUSH 间隔已更新为：5 ms",
			"说明：新间隔将对后续建立的连接生效，当前连接不受影响。"
		), beezstd$lineStrings(lines));
	}

	@Test
	void beezstdBuildsSetFlushFailureLines() {
		List<MutableComponent> lines = BeeZstdCommands.beezstd$buildSetFlushFailureLines();

		assertEquals(List.of(
			"BeeZstd 设置失败：FLUSH 间隔必须大于或等于 0 ms。"
		), beezstd$lineStrings(lines));
	}

	private static List<String> beezstd$lineStrings(List<MutableComponent> lines) {
		return lines.stream().map(MutableComponent::getString).toList();
	}
}
