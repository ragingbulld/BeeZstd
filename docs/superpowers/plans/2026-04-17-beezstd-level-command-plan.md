# BeeZstd 状态与压缩等级命令 实现计划

> **面向 AI 代理的工作者：** 必需子技能：使用 superpowers:subagent-driven-development（推荐）或 superpowers:executing-plans 逐任务实现此计划。步骤使用复选框（`- [ ]`）语法来跟踪进度。

**目标：** 为 BeeZstd 增加可持久化的压缩等级配置和 `/beezstd setlevel <1-22>` 命令，并把 `/beezstd` / `/beezstd status` 改成正式、无歧义、能显示当前连接压缩等级的中文状态输出。

**架构：** 新增一个配置类负责读写 `config/beezstd.properties`，并在 `BeeZstdState` 中增加连接级压缩等级映射，使旧连接继续保持协商时的等级、新连接使用新的配置值。登录协商 payload 扩展为包含压缩等级，客户端与服务端都把协商得到的等级写入连接状态，`ConnectionMixin` 在安装 `BeeZstdStreamEncoder` 时读取连接级等级，命令层只负责展示状态和更新全局配置。

**技术栈：** Java 21、Fabric 1.21.1、Brigadier、Minecraft `Component` / `MutableComponent`、JUnit 5、Fabric Loader 配置目录 API

---

## 文件结构

- 创建：`src/main/java/cn/ragingbull/beezstd/BeeZstdConfig.java`
  - 职责：读写 `config/beezstd.properties`，维护当前全局压缩等级。
- 创建：`src/main/java/cn/ragingbull/beezstd/BeeZstdLoginPayload.java`
  - 职责：封装登录协商里需要同步的 `protocolVersion`、`streamThreshold`、`compressionLevel`。
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdMod.java:7-16`
  - 职责：在命令和协商初始化前加载配置。
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdState.java:8-106`
  - 职责：增加压缩等级常量、范围校验、连接级压缩等级映射和清理逻辑。
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdNegotiation.java:16-67`
  - 职责：服务端在登录协商中发送压缩等级，并在成功时保留连接级等级。
- 修改：`src/client/java/cn/ragingbull/beezstd/client/BeeZstdClientNegotiation.java:15-44`
  - 职责：客户端读取协商等级并写入当前连接状态。
- 修改：`src/main/java/cn/ragingbull/beezstd/mixin/ConnectionMixin.java:23-58`
  - 职责：安装编码器时使用连接级压缩等级，清理连接时移除等级状态。
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java:15-83`
  - 职责：新增 `setlevel` 子命令，调整状态输出文案并显示当前连接压缩等级。
- 创建：`src/test/java/cn/ragingbull/beezstd/BeeZstdConfigTest.java`
  - 职责：验证配置文件默认值、合法读取、非法回退和持久化写回。
- 创建：`src/test/java/cn/ragingbull/beezstd/BeeZstdLoginPayloadTest.java`
  - 职责：验证登录协商 payload 会携带压缩等级，并拒绝非法等级。
- 修改：`src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java:1-62`
  - 职责：验证正式中文状态输出、当前连接压缩等级展示、成功/失败提示文案。
- 回归验证：`src/test/java/cn/ragingbull/beezstd/BeeZstdPipelineTest.java:15-95`
  - 职责：确认展示层和配置层改动未破坏现有 Zstd 管线。

## 实现约束

- `setlevel` 的范围固定为 `1-22`，非法输入返回中文错误提示，不做静默修正。
- 新等级只影响后续新连接，不热切换当前在线连接。
- 状态命令里显示的是“当前连接实际使用的压缩等级”；如果当前连接未启用 BeeZstd，则显示当前配置值。
- 协商 payload 必须显式同步压缩等级，否则客户端→服务端与服务端→客户端会使用不同等级。
- 本目录当前不是 git 仓库；计划中的 commit 步骤仅在后续目录被纳入 git 时执行。

### 任务 1：先建立配置文件与压缩等级状态

**文件：**
- 创建：`src/test/java/cn/ragingbull/beezstd/BeeZstdConfigTest.java`
- 创建：`src/main/java/cn/ragingbull/beezstd/BeeZstdConfig.java`
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdState.java:8-106`
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdMod.java:11-15`

- [ ] **步骤 1：先写失败的配置测试**

```java
package cn.ragingbull.beezstd;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BeeZstdConfigTest {
	@TempDir
	Path tempDir;

	@Test
	void beezstdLoadsConfiguredCompressionLevel() throws Exception {
		Path file = tempDir.resolve("beezstd.properties");
		Files.writeString(file, "compressionLevel=7\n");

		assertEquals(7, BeeZstdConfig.beezstd$loadCompressionLevel(file));
	}

	@Test
	void beezstdFallsBackToDefaultForMissingAndInvalidValues() throws Exception {
		Path invalid = tempDir.resolve("invalid.properties");
		Files.writeString(invalid, "compressionLevel=30\n");

		assertEquals(BeeZstdState.DEFAULT_COMPRESSION_LEVEL, BeeZstdConfig.beezstd$loadCompressionLevel(tempDir.resolve("missing.properties")));
		assertEquals(BeeZstdState.DEFAULT_COMPRESSION_LEVEL, BeeZstdConfig.beezstd$loadCompressionLevel(invalid));
	}

	@Test
	void beezstdPersistsCompressionLevelToPropertiesFile() throws Exception {
		Path file = tempDir.resolve("beezstd.properties");
		BeeZstdConfig.beezstd$saveCompressionLevel(file, 11);

		assertEquals("compressionLevel=11", Files.readString(file).trim());
	}
}
```

- [ ] **步骤 2：运行测试确认当前实现尚未提供配置类**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdConfigTest
```

预期：编译失败，报出 `BeeZstdConfig` 不存在，以及 `BeeZstdState.DEFAULT_COMPRESSION_LEVEL` 未定义。

- [ ] **步骤 3：实现配置类并补上压缩等级状态**

创建 `src/main/java/cn/ragingbull/beezstd/BeeZstdConfig.java`：

```java
package cn.ragingbull.beezstd;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

public final class BeeZstdConfig {
	private static final String FILE_NAME = "beezstd.properties";
	private static final String KEY = "compressionLevel";
	private static final Path FILE_PATH = FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);

	private static volatile int compressionLevel = BeeZstdState.DEFAULT_COMPRESSION_LEVEL;

	private BeeZstdConfig() {
	}

	public static void init() {
		compressionLevel = beezstd$loadCompressionLevel(FILE_PATH);
		beezstd$saveCompressionLevel(FILE_PATH, compressionLevel);
	}

	public static int getCompressionLevel() {
		return compressionLevel;
	}

	public static void setCompressionLevel(int level) {
		compressionLevel = level;
		beezstd$saveCompressionLevel(FILE_PATH, level);
	}

	static int beezstd$loadCompressionLevel(Path filePath) {
		if (!Files.exists(filePath)) {
			return BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
		}
		Properties properties = new Properties();
		try (Reader reader = Files.newBufferedReader(filePath, StandardCharsets.UTF_8)) {
			properties.load(reader);
		} catch (IOException ignored) {
			return BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
		}
		String configuredLevel = properties.getProperty(KEY);
		if (configuredLevel == null) {
			return BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
		}
		try {
			int level = Integer.parseInt(configuredLevel.trim());
			return BeeZstdState.isValidCompressionLevel(level) ? level : BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
		} catch (NumberFormatException ignored) {
			return BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
		}
	}

	static void beezstd$saveCompressionLevel(Path filePath, int level) {
		try {
			Files.createDirectories(filePath.getParent());
			Files.writeString(filePath, KEY + "=" + level + System.lineSeparator(), StandardCharsets.UTF_8);
		} catch (IOException exception) {
			throw new IllegalStateException("Failed to save BeeZstd config", exception);
		}
	}
}
```

在 `src/main/java/cn/ragingbull/beezstd/BeeZstdState.java` 中加入压缩等级常量和连接级状态：

```java
public static final int DEFAULT_COMPRESSION_LEVEL = 3;
public static final int MIN_COMPRESSION_LEVEL = 1;
public static final int MAX_COMPRESSION_LEVEL = 22;

private static final Map<Connection, Integer> COMPRESSION_LEVELS = new ConcurrentHashMap<>();

public static boolean isValidCompressionLevel(int level) {
	return level >= MIN_COMPRESSION_LEVEL && level <= MAX_COMPRESSION_LEVEL;
}

public static void setCompressionLevel(Connection connection, int level) {
	if (connection != null) {
		COMPRESSION_LEVELS.put(connection, level);
	}
}

public static int getCompressionLevel(Connection connection) {
	if (connection != null) {
		Integer level = COMPRESSION_LEVELS.get(connection);
		if (level != null) {
			return level;
		}
	}
	return BeeZstdConfig.getCompressionLevel();
}

public static void clearCompressionLevel(Connection connection) {
	if (connection != null) {
		COMPRESSION_LEVELS.remove(connection);
	}
}
```

在 `src/main/java/cn/ragingbull/beezstd/BeeZstdMod.java` 里先初始化配置：

```java
@Override
public void onInitialize() {
	BeeZstdConfig.init();
	BeeZstdNegotiation.init();
	BeeZstdCommands.init();
	LOGGER.info("BeeZstd initialized");
}
```

- [ ] **步骤 4：重新运行配置测试，确认配置与默认值逻辑通过**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdConfigTest
```

预期：`BeeZstdConfigTest` 全部通过，输出包含 `BUILD SUCCESSFUL`。

- [ ] **步骤 5：如果目录已纳入 git，提交配置层检查点**

```bash
git add src/main/java/cn/ragingbull/beezstd/BeeZstdConfig.java src/main/java/cn/ragingbull/beezstd/BeeZstdState.java src/main/java/cn/ragingbull/beezstd/BeeZstdMod.java src/test/java/cn/ragingbull/beezstd/BeeZstdConfigTest.java
git commit -m "feat: add BeeZstd compression level config"
```

### 任务 2：在登录协商里同步压缩等级，并让连接使用自己的等级

**文件：**
- 创建：`src/test/java/cn/ragingbull/beezstd/BeeZstdLoginPayloadTest.java`
- 创建：`src/main/java/cn/ragingbull/beezstd/BeeZstdLoginPayload.java`
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdNegotiation.java:33-66`
- 修改：`src/client/java/cn/ragingbull/beezstd/client/BeeZstdClientNegotiation.java:33-44`
- 修改：`src/main/java/cn/ragingbull/beezstd/mixin/ConnectionMixin.java:23-58`

- [ ] **步骤 1：先写失败的协商 payload 测试**

```java
package cn.ragingbull.beezstd;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BeeZstdLoginPayloadTest {
	@Test
	void beezstdRoundTripsThresholdAndCompressionLevel() {
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
		new BeeZstdLoginPayload(BeeZstdNegotiation.PROTOCOL_VERSION, BeeZstdState.STREAM_THRESHOLD, 9).write(buf);

		BeeZstdLoginPayload payload = BeeZstdLoginPayload.read(buf);
		assertEquals(BeeZstdNegotiation.PROTOCOL_VERSION, payload.protocolVersion());
		assertEquals(BeeZstdState.STREAM_THRESHOLD, payload.streamThreshold());
		assertEquals(9, payload.compressionLevel());
	}

	@Test
	void beezstdRejectsInvalidCompressionLevels() {
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
		buf.writeVarInt(BeeZstdNegotiation.PROTOCOL_VERSION);
		buf.writeVarInt(BeeZstdState.STREAM_THRESHOLD);
		buf.writeVarInt(23);

		assertThrows(IllegalArgumentException.class, () -> BeeZstdLoginPayload.read(buf));
	}
}
```

- [ ] **步骤 2：运行测试确认当前实现还没有协商 payload 类型**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdLoginPayloadTest
```

预期：编译失败，报出 `BeeZstdLoginPayload` 不存在。

- [ ] **步骤 3：实现 payload，并在协商和连接安装阶段使用连接级等级**

创建 `src/main/java/cn/ragingbull/beezstd/BeeZstdLoginPayload.java`：

```java
package cn.ragingbull.beezstd;

import net.minecraft.network.FriendlyByteBuf;

public record BeeZstdLoginPayload(int protocolVersion, int streamThreshold, int compressionLevel) {
	public BeeZstdLoginPayload {
		if (!BeeZstdState.isValidCompressionLevel(compressionLevel)) {
			throw new IllegalArgumentException("Invalid BeeZstd compression level: " + compressionLevel);
		}
	}

	public void write(FriendlyByteBuf buf) {
		buf.writeVarInt(protocolVersion);
		buf.writeVarInt(streamThreshold);
		buf.writeVarInt(compressionLevel);
	}

	public static BeeZstdLoginPayload read(FriendlyByteBuf buf) {
		return new BeeZstdLoginPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
	}
}
```

在 `src/main/java/cn/ragingbull/beezstd/BeeZstdNegotiation.java` 中，把 query start / response 改成：

```java
private static void onQueryStart(ServerLoginPacketListenerImpl handler, MinecraftServer server, net.fabricmc.fabric.api.networking.v1.LoginPacketSender sender, ServerLoginNetworking.LoginSynchronizer synchronizer) {
	Connection connection = ((ServerLoginPacketListenerImplAccessor) handler).beezstd$getConnection();
	BeeZstdState.clearServer(connection);
	BeeZstdState.clearCompressionLevel(connection);
	if (connection.isMemoryConnection()) {
		return;
	}
	int compressionLevel = BeeZstdConfig.getCompressionLevel();
	BeeZstdState.setCompressionLevel(connection, compressionLevel);
	BeeZstdLoginPayload loginPayload = new BeeZstdLoginPayload(PROTOCOL_VERSION, BeeZstdState.STREAM_THRESHOLD, compressionLevel);
	FriendlyByteBuf payload = new FriendlyByteBuf(Unpooled.buffer());
	loginPayload.write(payload);
	sender.sendPacket(CHANNEL, payload);
}

private static void onQueryResponse(MinecraftServer server, ServerLoginPacketListenerImpl handler, boolean understood, FriendlyByteBuf buf, ServerLoginNetworking.LoginSynchronizer synchronizer, net.fabricmc.fabric.api.networking.v1.PacketSender responseSender) {
	Connection connection = ((ServerLoginPacketListenerImplAccessor) handler).beezstd$getConnection();
	if (connection.isMemoryConnection() || !understood || buf == null || !buf.isReadable()) {
		BeeZstdState.clearServer(connection);
		BeeZstdState.clearCompressionLevel(connection);
		return;
	}

	int version = buf.readVarInt();
	boolean enabled = buf.readBoolean();
	if (version != PROTOCOL_VERSION || !enabled) {
		BeeZstdState.clearServer(connection);
		BeeZstdState.clearCompressionLevel(connection);
		return;
	}

	BeeZstdState.markServerStreaming(connection, true);
	CompletableFuture<Void> compressionReady = new CompletableFuture<>();
	synchronizer.waitFor(compressionReady);
	connection.send(new ClientboundLoginCompressionPacket(BeeZstdState.STREAM_THRESHOLD), PacketSendListener.thenRun(() -> {
		connection.setupCompression(BeeZstdState.STREAM_THRESHOLD, true);
		compressionReady.complete(null);
	}));
	BeeZstdMod.LOGGER.info("BeeZstd negotiated streaming compression for {} at level {}", connection.getRemoteAddress(), BeeZstdState.getCompressionLevel(connection));
}
```

在 `src/client/java/cn/ragingbull/beezstd/client/BeeZstdClientNegotiation.java` 中，把 query handler 改成：

```java
private static CompletableFuture<FriendlyByteBuf> onQuery(Minecraft client, ClientHandshakePacketListenerImpl handler, FriendlyByteBuf buf, java.util.function.Consumer<net.minecraft.network.PacketSendListener> callbacksConsumer) {
	Connection connection = ((ClientLoginNetworkHandlerAccessor) handler).beezstd$getConnection();
	BeeZstdState.clearCompressionLevel(connection);
	BeeZstdLoginPayload payload;
	try {
		payload = BeeZstdLoginPayload.read(buf);
	} catch (IllegalArgumentException exception) {
		BeeZstdState.clearClient(connection);
		return CompletableFuture.completedFuture(null);
	}
	boolean enabled = payload.protocolVersion() == cn.ragingbull.beezstd.BeeZstdNegotiation.PROTOCOL_VERSION && !connection.isMemoryConnection();
	if (enabled) {
		BeeZstdState.markClientStreaming(connection, true);
		BeeZstdState.setCompressionLevel(connection, payload.compressionLevel());
	} else {
		BeeZstdState.clearClient(connection);
		BeeZstdState.clearCompressionLevel(connection);
	}
	FriendlyByteBuf response = new FriendlyByteBuf(Unpooled.buffer());
	response.writeVarInt(payload.protocolVersion());
	response.writeBoolean(enabled);
	BeeZstdMod.LOGGER.info("BeeZstd client negotiation for {} -> {} level={}", connection.getRemoteAddress(), enabled, enabled ? payload.compressionLevel() : -1);
	return CompletableFuture.completedFuture(response);
}
```

在 `src/main/java/cn/ragingbull/beezstd/mixin/ConnectionMixin.java` 中，把安装编码器和清理逻辑改成：

```java
if (connection.isMemoryConnection()) {
	BeeZstdState.clearServer(connection);
	BeeZstdState.clearClient(connection);
	BeeZstdState.clearCompressionLevel(connection);
	return;
}
...
if (threshold >= 0) {
	beezstd$removeIfPresent(pipeline, "decompress");
	beezstd$removeIfPresent(pipeline, "compress");
	beezstd$replaceAfter(pipeline, "splitter", "beezstd_decompress", new BeeZstdStreamDecoder(connection));
	beezstd$replaceAfter(pipeline, "prepender", "beezstd_compress", new BeeZstdStreamEncoder(connection, BeeZstdState.getCompressionLevel(connection)));
} else {
	beezstd$removeIfPresent(pipeline, "beezstd_decompress");
	beezstd$removeIfPresent(pipeline, "beezstd_compress");
	BeeZstdState.clearServer(connection);
	BeeZstdState.clearClient(connection);
	BeeZstdState.clearCompressionLevel(connection);
}
...
BeeZstdState.clearServer(connection);
BeeZstdState.clearClient(connection);
BeeZstdState.clearCompressionLevel(connection);
```

同时在 `BeeZstdNegotiation` 的 disconnect 回调和 `BeeZstdClientNegotiation` 的 INIT / DISCONNECT 回调里都补上 `BeeZstdState.clearCompressionLevel(connection);`。

- [ ] **步骤 4：重新运行协商 payload 测试，确认等级会被编码和解码**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdLoginPayloadTest
```

预期：`BeeZstdLoginPayloadTest` 通过，输出包含 `BUILD SUCCESSFUL`。

- [ ] **步骤 5：如果目录已纳入 git，提交协商层检查点**

```bash
git add src/main/java/cn/ragingbull/beezstd/BeeZstdLoginPayload.java src/main/java/cn/ragingbull/beezstd/BeeZstdNegotiation.java src/client/java/cn/ragingbull/beezstd/client/BeeZstdClientNegotiation.java src/main/java/cn/ragingbull/beezstd/mixin/ConnectionMixin.java src/test/java/cn/ragingbull/beezstd/BeeZstdLoginPayloadTest.java
git commit -m "feat: sync BeeZstd compression level in login payload"
```

### 任务 3：重写状态输出并增加 `/beezstd setlevel <1-22>`

**文件：**
- 修改：`src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java:1-62`
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java:15-83`

- [ ] **步骤 1：先写失败的命令层测试**

把 `src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java` 改成下面这份完整内容：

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
	void beezstdFormatsCompressRatioFromServerToClientStats() {
		assertEquals("14.02%", BeeZstdCommands.beezstd$formatRatio(12_800_000, 91_300_000));
		assertEquals("暂无数据", BeeZstdCommands.beezstd$formatRatio(0, 0));
	}

	@Test
	void beezstdBuildsFormalStatusLinesForActiveConnection() {
		BeeZstdState.Stats stats = new BeeZstdState.Stats();
		stats.addOutbound(91_300_000, 12_800_000);
		stats.addInbound(24_160, 24_290);

		List<MutableComponent> lines = BeeZstdCommands.beezstd$buildStatusLines(stats, true, 7);

		assertEquals(List.of(
			"BeeZstd 状态",
			"压缩状态：已启用",
			"当前压缩等级：7",
			"服务端→客户端（压缩后 / 压缩前）：12.80 MB / 91.30 MB",
			"客户端→服务端（压缩后 / 压缩前）：24.16 KB / 24.29 KB",
			"服务端→客户端压缩率：14.02%"
		), beezstd$lineStrings(lines));
		assertEquals(ChatFormatting.GOLD.getColor(), lines.get(0).getStyle().getColor().getValue());
	}

	@Test
	void beezstdBuildsFormalStatusLinesForInactiveConnection() {
		List<MutableComponent> lines = BeeZstdCommands.beezstd$buildStatusLines(new BeeZstdState.Stats(), false, 5);

		assertEquals(List.of(
			"BeeZstd 状态",
			"压缩状态：未启用",
			"当前压缩等级：5",
			"服务端→客户端（压缩后 / 压缩前）：暂无数据",
			"客户端→服务端（压缩后 / 压缩前）：暂无数据",
			"服务端→客户端压缩率：暂无数据"
		), beezstd$lineStrings(lines));
		assertEquals(ChatFormatting.GRAY.getColor(), lines.get(1).getSiblings().get(0).getStyle().getColor().getValue());
	}

	@Test
	void beezstdBuildsSetLevelSuccessLines() {
		assertEquals(List.of(
			"BeeZstd 设置成功",
			"压缩等级已更新为：9",
			"说明：新等级将对后续建立的连接生效，当前连接不受影响。"
		), beezstd$lineStrings(BeeZstdCommands.beezstd$buildSetLevelSuccessLines(9)));
	}

	@Test
	void beezstdBuildsSetLevelFailureLine() {
		assertEquals("BeeZstd 设置失败：压缩等级必须在 1 到 22 之间。", BeeZstdCommands.beezstd$buildSetLevelFailureLine().getString());
	}

	private static List<String> beezstd$lineStrings(List<MutableComponent> lines) {
		return lines.stream().map(MutableComponent::getString).toList();
	}
}
```

- [ ] **步骤 2：运行测试确认命令类还没有这些新方法和新文案**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdCommandsTest
```

预期：编译失败，报出 `beezstd$buildStatusLines(..., int)`、`beezstd$buildSetLevelSuccessLines(int)` 或 `beezstd$buildSetLevelFailureLine()` 尚未定义。

- [ ] **步骤 3：实现正式状态输出和 `setlevel` 命令**

把 `src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java` 更新为下面这个版本：

```java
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
				.then(Commands.argument("level", IntegerArgumentType.integer())
					.executes(context -> beezstd$setLevel(context.getSource(), IntegerArgumentType.getInteger(context, "level"))))));
	}

	private static int beezstd$showStatus(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		Connection connection = ((ServerCommonPacketListenerImplAccessor) source.getPlayerOrException().connection).beezstd$getConnection();
		BeeZstdState.Stats stats = BeeZstdState.getStats(connection);
		boolean active = BeeZstdState.isServerStreaming(connection) || BeeZstdState.isClientStreaming(connection);
		int compressionLevel = BeeZstdState.getCompressionLevel(connection);
		for (MutableComponent line : beezstd$buildStatusLines(stats, active, compressionLevel)) {
			source.sendSuccess(() -> line.copy(), false);
		}
		return 1;
	}

	private static int beezstd$setLevel(CommandSourceStack source, int level) {
		if (!BeeZstdState.isValidCompressionLevel(level)) {
			source.sendFailure(beezstd$buildSetLevelFailureLine());
			return 0;
		}
		BeeZstdConfig.setCompressionLevel(level);
		for (MutableComponent line : beezstd$buildSetLevelSuccessLines(level)) {
			source.sendSuccess(() -> line.copy(), false);
		}
		return 1;
	}

	static List<MutableComponent> beezstd$buildStatusLines(BeeZstdState.Stats stats, boolean active, int compressionLevel) {
		return List.of(
			Component.literal("BeeZstd 状态").withStyle(ChatFormatting.GOLD),
			beezstd$labeledLine("压缩状态：", active ? "已启用" : "未启用", active ? ChatFormatting.GOLD : ChatFormatting.GRAY),
			beezstd$labeledLine("当前压缩等级：", Integer.toString(compressionLevel), ChatFormatting.WHITE),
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
			Component.literal("压缩等级已更新为：" + level).withStyle(ChatFormatting.WHITE),
			Component.literal("说明：新等级将对后续建立的连接生效，当前连接不受影响。").withStyle(ChatFormatting.GRAY)
		);
	}

	static MutableComponent beezstd$buildSetLevelFailureLine() {
		return Component.literal("BeeZstd 设置失败：压缩等级必须在 1 到 22 之间。").withStyle(ChatFormatting.RED);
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

- [ ] **步骤 4：重新运行命令层测试，确认状态文案和设置命令文案都正确**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdCommandsTest
```

预期：`BeeZstdCommandsTest` 全部通过，输出包含 `BUILD SUCCESSFUL`。

- [ ] **步骤 5：如果目录已纳入 git，提交命令层检查点**

```bash
git add src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java
git commit -m "feat: add BeeZstd setlevel command"
```

### 任务 4：做回归验证，确认旧连接不热切换而新连接使用新等级

**文件：**
- 验证：`src/main/java/cn/ragingbull/beezstd/BeeZstdConfig.java`
- 验证：`src/main/java/cn/ragingbull/beezstd/BeeZstdNegotiation.java`
- 回归：`src/test/java/cn/ragingbull/beezstd/BeeZstdPipelineTest.java:15-95`
- 回归：`src/test/java/cn/ragingbull/beezstd/BeeZstdConfigTest.java`
- 回归：`src/test/java/cn/ragingbull/beezstd/BeeZstdLoginPayloadTest.java`
- 回归：`src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java`

- [ ] **步骤 1：运行现有 Zstd 管线测试，确认编码器改为连接级等级后没有破坏管线**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdPipelineTest
```

预期：`BeeZstdPipelineTest` 继续通过，输出包含 `BUILD SUCCESSFUL`。

- [ ] **步骤 2：运行新增的三个定向测试类**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdConfigTest --tests cn.ragingbull.beezstd.BeeZstdLoginPayloadTest --tests cn.ragingbull.beezstd.BeeZstdCommandsTest
```

预期：三个测试类全部通过，输出包含 `BUILD SUCCESSFUL`。

- [ ] **步骤 3：运行完整测试集和完整构建**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test && ./gradlew build
```

预期：所有测试通过，并产出新的 `build/libs/BeeZstd-1.0.0.jar`。

- [ ] **步骤 4：人工冒烟验证命令、配置文件和连接级等级语义**

部署新 jar 后，按下面顺序验证：

```text
1. 启动服务端，确认生成 config/beezstd.properties，默认内容为 compressionLevel=3
2. 客户端进入服务器，执行 /beezstd status
3. 确认输出里包含“当前压缩等级：3”
4. 执行 /beezstd setlevel 9
5. 不重连，立刻再次执行 /beezstd status
6. 确认当前连接仍显示旧等级（例如 3），说明没有热切换当前连接
7. 断开并重新连接服务器
8. 重新执行 /beezstd status
9. 确认当前连接显示“当前压缩等级：9”
10. 检查 config/beezstd.properties 已更新为 compressionLevel=9
```

预期：
- 当前连接不会因为 `setlevel` 被热切换
- 新连接会使用新等级
- 状态命令中的方向文案与 `压缩后 / 压缩前` 顺序正确

- [ ] **步骤 5：如果目录已纳入 git，提交最终回归检查点**

```bash
git add src/main/java/cn/ragingbull/beezstd/BeeZstdConfig.java src/main/java/cn/ragingbull/beezstd/BeeZstdLoginPayload.java src/main/java/cn/ragingbull/beezstd/BeeZstdState.java src/main/java/cn/ragingbull/beezstd/BeeZstdNegotiation.java src/client/java/cn/ragingbull/beezstd/client/BeeZstdClientNegotiation.java src/main/java/cn/ragingbull/beezstd/mixin/ConnectionMixin.java src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java src/main/java/cn/ragingbull/beezstd/BeeZstdMod.java src/test/java/cn/ragingbull/beezstd/BeeZstdConfigTest.java src/test/java/cn/ragingbull/beezstd/BeeZstdLoginPayloadTest.java src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java docs/superpowers/specs/2026-04-17-beezstd-level-command-design.md docs/superpowers/plans/2026-04-17-beezstd-level-command-plan.md
git commit -m "feat: add configurable BeeZstd compression levels"
```