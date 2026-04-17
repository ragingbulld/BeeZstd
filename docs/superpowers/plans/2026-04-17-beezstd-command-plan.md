# BeeZstd 中文蜂巢状态命令 实现计划

> **面向 AI 代理的工作者：** 必需子技能：使用 superpowers:subagent-driven-development（推荐）或 superpowers:executing-plans 逐任务实现此计划。步骤使用复选框（`- [ ]`）语法来跟踪进度。

**目标：** 将 `/beezstd` 与 `/beezstd status` 的状态输出改成中文、多行、蜜蜂风格的状态面板，同时保持现有统计逻辑与命令入口不变。

**架构：** 直接在 `BeeZstdCommands` 中增加包级可测试的格式化与状态行组装方法，把 `BeeZstdState.Stats` 转成 5 行中文 `MutableComponent`。命令入口仍然只负责读取当前连接的统计数据并发送结果；通过 JUnit 覆盖单位换算、压缩率、已激活/未激活文案和颜色分配，确保展示层改动不影响压缩逻辑。

**技术栈：** Java 21、Fabric 1.21.1、Minecraft `Component` / `MutableComponent` / `ChatFormatting`、JUnit 5

---

## 文件结构

- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java`
  - 职责：保留命令注册与数据读取逻辑，新增字节格式化、压缩率格式化、状态行构建和蜜蜂风格着色。
- 创建：`src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java`
  - 职责：验证中文文案、B/KB/MB/GB 单位换算、压缩率格式、已激活/未激活输出和关键颜色。
- 回归验证：`src/test/java/cn/ragingbull/beezstd/BeeZstdPipelineTest.java`
  - 职责：确认命令输出改动没有影响现有 Zstd 编解码测试。

## 实现约束

- 只改展示层，不改 `BeeZstdState` 的统计口径。
- 保留 `/beezstd` 与 `/beezstd status` 两个入口，两个入口继续指向同一个 `beezstd$showStatus` 方法。
- 单位换算使用十进制阈值 `1000`，这样才能与规格中的 `12.80 MB / 91.30 MB` 示例一致。
- `B` 单位不带小数；`KB`、`MB`、`GB` 统一保留两位小数。
- `压缩率` 使用 `出站压缩后 / 出站原始 × 100%`，当出站原始为 `0` 时显示 `暂无数据`。

### 任务 1：先用测试锁定格式化规则

**文件：**
- 创建：`src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java`
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java:1-35`
- 测试：`src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java`

- [ ] **步骤 1：编写失败的格式化测试**

```java
package cn.ragingbull.beezstd;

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
}
```

- [ ] **步骤 2：运行测试确认当前实现不满足规格**

运行：

```bash
./gradlew test --tests cn.ragingbull.beezstd.BeeZstdCommandsTest
```

预期：编译失败，报出 `BeeZstdCommands` 中不存在 `beezstd$formatBytes(long)` 和 `beezstd$formatRatio(long, long)`。

- [ ] **步骤 3：在命令类中补上最小格式化实现**

将 `src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java` 改成下面这样（先只加格式化方法，保持现有单行输出不动）：

```java
package cn.ragingbull.beezstd;

import cn.ragingbull.beezstd.mixin.ServerCommonPacketListenerImplAccessor;
import com.mojang.brigadier.CommandDispatcher;
import java.util.Locale;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;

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
				.executes(context -> beezstd$showStatus(context.getSource()))));
	}

	private static int beezstd$showStatus(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		Connection connection = ((ServerCommonPacketListenerImplAccessor) source.getPlayerOrException().connection).beezstd$getConnection();
		BeeZstdState.Stats stats = BeeZstdState.getStats(connection);
		boolean active = BeeZstdState.isServerStreaming(connection) || BeeZstdState.isClientStreaming(connection);
		source.sendSuccess(() -> Component.literal("BeeZstd active=" + active
			+ ", outbound=" + stats.outboundCompressedBytes() + "/" + stats.outboundUncompressedBytes()
			+ ", inbound=" + stats.inboundCompressedBytes() + "/" + stats.inboundUncompressedBytes()), false);
		return 1;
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
}
```

- [ ] **步骤 4：重新运行格式化测试确认通过**

运行：

```bash
./gradlew test --tests cn.ragingbull.beezstd.BeeZstdCommandsTest
```

预期：`BeeZstdCommandsTest` 通过，输出包含 `BUILD SUCCESSFUL`。

- [ ] **步骤 5：如果当前目录已纳入 git，记录格式化检查点**

```bash
git add src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java
git commit -m "test: lock BeeZstd status formatting rules"
```

### 任务 2：把单行输出替换成中文蜂巢面板

**文件：**
- 修改：`src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java:1-19`
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java:4-54`
- 测试：`src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java`

- [ ] **步骤 1：补充已激活/未激活面板测试**

将 `src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java` 扩展成下面的完整内容：

```java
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
	void beezstdBuildsChineseHiveReportForActiveConnection() {
		BeeZstdState.Stats stats = new BeeZstdState.Stats();
		stats.addOutbound(91_300_000, 12_800_000);
		stats.addInbound(24_160, 24_290);

		List<MutableComponent> lines = BeeZstdCommands.beezstd$buildStatusLines(stats, true);

		assertEquals(List.of(
			"BeeZstd 蜂巢报告",
			"蜂巢状态：已激活",
			"花蜜输出：12.80 MB / 91.30 MB",
			"花蜜输入：24.16 KB / 24.29 KB",
			"压缩率：14.02%"
		), beezstd$lineStrings(lines));
		assertEquals(ChatFormatting.GOLD.getColor(), lines.get(0).getStyle().getColor().getValue());
		assertEquals(ChatFormatting.GOLD.getColor(), lines.get(4).getSiblings().get(0).getStyle().getColor().getValue());
	}

	@Test
	void beezstdBuildsChineseHiveReportForInactiveConnection() {
		List<MutableComponent> lines = BeeZstdCommands.beezstd$buildStatusLines(new BeeZstdState.Stats(), false);

		assertEquals(List.of(
			"BeeZstd 蜂巢报告",
			"蜂巢状态：未激活",
			"花蜜输出：暂无数据",
			"花蜜输入：暂无数据",
			"压缩率：暂无数据"
		), beezstd$lineStrings(lines));
		assertEquals(ChatFormatting.GRAY.getColor(), lines.get(1).getSiblings().get(0).getStyle().getColor().getValue());
		assertEquals(ChatFormatting.GRAY.getColor(), lines.get(4).getSiblings().get(0).getStyle().getColor().getValue());
	}

	private static List<String> beezstd$lineStrings(List<MutableComponent> lines) {
		return lines.stream().map(MutableComponent::getString).toList();
	}
}
```

- [ ] **步骤 2：运行测试确认面板构建方法尚未实现**

运行：

```bash
./gradlew test --tests cn.ragingbull.beezstd.BeeZstdCommandsTest
```

预期：编译失败，报出 `BeeZstdCommands` 中不存在 `beezstd$buildStatusLines(BeeZstdState.Stats, boolean)`。

- [ ] **步骤 3：实现中文蜂巢面板与颜色分配**

将 `src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java` 更新为下面这个最终版本：

```java
package cn.ragingbull.beezstd;

import cn.ragingbull.beezstd.mixin.ServerCommonPacketListenerImplAccessor;
import com.mojang.brigadier.CommandDispatcher;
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
				.executes(context -> beezstd$showStatus(context.getSource()))));
	}

	private static int beezstd$showStatus(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		Connection connection = ((ServerCommonPacketListenerImplAccessor) source.getPlayerOrException().connection).beezstd$getConnection();
		BeeZstdState.Stats stats = BeeZstdState.getStats(connection);
		boolean active = BeeZstdState.isServerStreaming(connection) || BeeZstdState.isClientStreaming(connection);
		for (MutableComponent line : beezstd$buildStatusLines(stats, active)) {
			source.sendSuccess(() -> line.copy(), false);
		}
		return 1;
	}

	static List<MutableComponent> beezstd$buildStatusLines(BeeZstdState.Stats stats, boolean active) {
		return List.of(
			Component.literal("BeeZstd 蜂巢报告").withStyle(ChatFormatting.GOLD),
			beezstd$labeledLine("蜂巢状态：", active ? "已激活" : "未激活", active ? ChatFormatting.GOLD : ChatFormatting.GRAY),
			beezstd$labeledLine("花蜜输出：", active
				? beezstd$formatBytes(stats.outboundCompressedBytes()) + " / " + beezstd$formatBytes(stats.outboundUncompressedBytes())
				: "暂无数据", active ? ChatFormatting.WHITE : ChatFormatting.GRAY),
			beezstd$labeledLine("花蜜输入：", active
				? beezstd$formatBytes(stats.inboundCompressedBytes()) + " / " + beezstd$formatBytes(stats.inboundUncompressedBytes())
				: "暂无数据", active ? ChatFormatting.WHITE : ChatFormatting.GRAY),
			beezstd$labeledLine("压缩率：", active
				? beezstd$formatRatio(stats.outboundCompressedBytes(), stats.outboundUncompressedBytes())
				: "暂无数据", active && stats.outboundUncompressedBytes() > 0 ? ChatFormatting.GOLD : ChatFormatting.GRAY)
		);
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
```

- [ ] **步骤 4：重新运行状态面板测试确认通过**

运行：

```bash
./gradlew test --tests cn.ragingbull.beezstd.BeeZstdCommandsTest
```

预期：4 个测试全部通过，输出包含 `BUILD SUCCESSFUL`。

- [ ] **步骤 5：如果当前目录已纳入 git，记录蜂巢面板检查点**

```bash
git add src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java
git commit -m "feat: add BeeZstd hive-style status output"
```

### 任务 3：做回归验证并确认两个命令入口表现一致

**文件：**
- 验证：`src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java`
- 验证：`src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java`
- 回归：`src/test/java/cn/ragingbull/beezstd/BeeZstdPipelineTest.java`

- [ ] **步骤 1：运行现有 Zstd 管线测试，确认展示层改动没有影响压缩逻辑**

运行：

```bash
./gradlew test --tests cn.ragingbull.beezstd.BeeZstdPipelineTest
```

预期：`BeeZstdPipelineTest` 全部通过，输出包含 `BUILD SUCCESSFUL`。

- [ ] **步骤 2：运行完整测试集**

运行：

```bash
./gradlew test
```

预期：`BeeZstdCommandsTest` 与 `BeeZstdPipelineTest` 都通过，输出包含 `BUILD SUCCESSFUL`。

- [ ] **步骤 3：运行完整构建，确保交付物可重新打包**

运行：

```bash
./gradlew build
```

预期：构建成功，产出新的 `build/libs/BeeZstd-1.0.0.jar`。

- [ ] **步骤 4：人工冒烟验证两个命令入口输出一致**

在服务端和客户端都替换最新 jar 后，登录服务器并依次执行：

```text
/beezstd
/beezstd status
```

预期：
- 两个命令都输出完全一致的 5 行中文面板
- 已协商压缩时显示 `蜂巢状态：已激活`
- 未协商时显示 `蜂巢状态：未激活`
- 出站原始值大于 0 时，`压缩率` 显示百分比；否则显示 `暂无数据`

- [ ] **步骤 5：如果当前目录已纳入 git，记录最终回归检查点**

```bash
git add src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java docs/superpowers/specs/2026-04-17-beezstd-command-design.md docs/superpowers/plans/2026-04-17-beezstd-command-plan.md
git commit -m "feat: polish BeeZstd status command output"
```
