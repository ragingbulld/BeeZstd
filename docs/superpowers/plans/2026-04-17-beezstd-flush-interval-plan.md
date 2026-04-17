# BeeZstd FLUSH 间隔与连接参数同步 实现计划

> **面向 AI 代理的工作者：** 必需子技能：使用 superpowers:subagent-driven-development（推荐）或 superpowers:executing-plans 逐任务实现此计划。步骤使用复选框（`- [ ]`）语法来跟踪进度。

**目标：** 为 BeeZstd 增加可持久化的 `flushIntervalMillis` 配置，并让状态命令、登录协商、连接级状态和流式编码器都使用同一组协商后的压缩参数。

**架构：** 在 `BeeZstdConfig` 中同时维护 `compressionLevel` 与 `flushIntervalMillis`，`BeeZstdState` 为每条连接保存这两个实际生效的参数。登录协商 payload 扩展为同时下发压缩等级和 FLUSH 间隔，`ConnectionMixin` 安装编码器时读取连接级参数；`BeeZstdStreamEncoder` 在 `flushIntervalMillis=0` 时保持“每条消息立即 Zstd FLUSH”，在 `flushIntervalMillis>0` 时改为 `CONTINUE + 定时 FLUSH`，从而在时间窗内保留连接级流式上下文。

**技术栈：** Java 21、Fabric 1.21.1、Netty、Brigadier、Minecraft `Component`、JUnit 5、EmbeddedChannel

---

## 文件结构

- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdConfig.java`
  - 职责：读写 `config/beezstd.properties`，维护 `compressionLevel` 与 `flushIntervalMillis` 的默认值、合法性校验和持久化。
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdState.java`
  - 职责：增加 FLUSH 间隔常量、合法性校验、连接级 `flushIntervalMillis` 映射及清理逻辑。
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdLoginPayload.java`
  - 职责：把登录协商 payload 扩展为 `protocolVersion + streamThreshold + compressionLevel + flushIntervalMillis`。
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdNegotiation.java`
  - 职责：服务端在登录查询时下发当前压缩参数，并在连接协商成功/失败/断开时同步维护连接状态。
- 修改：`src/client/java/cn/ragingbull/beezstd/client/BeeZstdClientNegotiation.java`
  - 职责：客户端读取 payload 中的压缩等级与 FLUSH 间隔，并写入当前连接状态。
- 修改：`src/main/java/cn/ragingbull/beezstd/mixin/ConnectionMixin.java`
  - 职责：安装编码器时传入当前连接协商后的压缩等级和 FLUSH 间隔，并在清理时移除连接参数。
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdStreamEncoder.java`
  - 职责：实现 `0ms=每条消息立即 FLUSH` 与 `>0ms=CONTINUE + 定时 FLUSH` 的连接级流式压缩行为。
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java`
  - 职责：让 `/beezstd` 与 `/beezstd status` 显示“当前 FLUSH 间隔”，并继续显示当前连接实际参数。
- 修改：`src/test/java/cn/ragingbull/beezstd/BeeZstdConfigTest.java`
  - 职责：验证默认配置生成、合法读取、非法回退、`flushIntervalMillis=0` 合法以及持久化写回。
- 修改：`src/test/java/cn/ragingbull/beezstd/BeeZstdLoginPayloadTest.java`
  - 职责：验证 payload round-trip 会携带 `flushIntervalMillis`，并拒绝非法值。
- 修改：`src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java`
  - 职责：验证状态命令固定输出 7 行，并正确显示当前压缩等级与当前 FLUSH 间隔。
- 创建：`src/test/java/cn/ragingbull/beezstd/BeeZstdStreamEncoderTest.java`
  - 职责：验证 `flushIntervalMillis=0` 与 `flushIntervalMillis>0` 两条编码路径都能产出可解码的流式数据。
- 修改：`src/test/java/cn/ragingbull/beezstd/BeeZstdPipelineTest.java`
  - 职责：继续回归验证现有 Zstd 管线没有被新的编码器签名与定时 FLUSH 逻辑破坏。

## 实现约束

- `flushIntervalMillis` 最小值固定为 `0`；非法值统一回退到默认值 `3`。
- `/beezstd setlevel` 仍只修改压缩等级，不新增热修改 FLUSH 间隔命令。
- 状态命令显示的是“当前连接实际协商并使用的参数”；未启用时显示当前配置值和 `暂无数据`。
- `flushIntervalMillis>0` 只改变 Zstd stream 的 FLUSH 时机，不改成每包独立压缩。
- 当前目录如果尚未纳入 git，计划中的 commit 步骤跳过即可，不要为了执行计划去初始化仓库。

### 任务 1：补齐配置文件与连接级 FLUSH 间隔状态

**文件：**
- 修改：`src/test/java/cn/ragingbull/beezstd/BeeZstdConfigTest.java`
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdConfig.java`
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdState.java`

- [ ] **步骤 1：先把配置层测试改成覆盖两个配置项**

把 `src/test/java/cn/ragingbull/beezstd/BeeZstdConfigTest.java` 更新为下面这份完整内容：

```java
package cn.ragingbull.beezstd;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.network.Connection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeeZstdConfigTest {
	@TempDir
	Path tempDir;

	@Test
	void initReadsValidCompressionLevelAndFlushIntervalFromProperties() throws IOException {
		Path configDir = Files.createDirectories(tempDir.resolve("config"));
		Files.writeString(configDir.resolve("beezstd.properties"), "compressionLevel=7\nflushIntervalMillis=9\n");

		BeeZstdConfig.init(configDir);

		assertEquals(7, BeeZstdConfig.getCompressionLevel());
		assertEquals(9, BeeZstdConfig.getFlushIntervalMillis());
	}

	@Test
	void initFallsBackToDefaultsWhenValuesAreMissingOrInvalid() throws IOException {
		Path missingConfigDir = Files.createDirectories(tempDir.resolve("missing-config"));
		BeeZstdConfig.init(missingConfigDir);
		assertEquals(BeeZstdState.DEFAULT_COMPRESSION_LEVEL, BeeZstdConfig.getCompressionLevel());
		assertEquals(BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS, BeeZstdConfig.getFlushIntervalMillis());
		assertTrue(Files.exists(missingConfigDir.resolve("beezstd.properties")));

		Path invalidConfigDir = Files.createDirectories(tempDir.resolve("invalid-config"));
		Files.writeString(invalidConfigDir.resolve("beezstd.properties"), "compressionLevel=0\nflushIntervalMillis=-1\n");
		BeeZstdConfig.init(invalidConfigDir);

		assertEquals(BeeZstdState.DEFAULT_COMPRESSION_LEVEL, BeeZstdConfig.getCompressionLevel());
		assertEquals(BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS, BeeZstdConfig.getFlushIntervalMillis());
		assertTrue(Files.readString(invalidConfigDir.resolve("beezstd.properties")).contains("compressionLevel=3"));
		assertTrue(Files.readString(invalidConfigDir.resolve("beezstd.properties")).contains("flushIntervalMillis=3"));
	}

	@Test
	void saveWritesCompressionLevelAndFlushIntervalToPropertiesFile() throws IOException {
		Path configDir = Files.createDirectories(tempDir.resolve("save-config"));
		BeeZstdConfig.init(configDir);
		BeeZstdConfig.setCompressionLevel(11);
		BeeZstdConfig.setFlushIntervalMillis(0);
		BeeZstdConfig.save();

		assertEquals("""
			compressionLevel=11
			flushIntervalMillis=0
			""".trim(), Files.readString(configDir.resolve("beezstd.properties")).trim());
	}

	@Test
	void stateFallsBackToConfigAndSupportsConnectionOverrides() throws IOException {
		Path configDir = Files.createDirectories(tempDir.resolve("state-config"));
		BeeZstdConfig.init(configDir);
		BeeZstdConfig.setCompressionLevel(9);
		BeeZstdConfig.setFlushIntervalMillis(6);
		BeeZstdConfig.save();

		assertEquals(9, BeeZstdState.getCompressionLevel(null));
		assertEquals(6, BeeZstdState.getFlushIntervalMillis(null));
		assertTrue(BeeZstdState.isValidFlushIntervalMillis(0));
		assertTrue(BeeZstdState.isValidFlushIntervalMillis(15));
		assertFalse(BeeZstdState.isValidFlushIntervalMillis(-1));

		Connection connection = new Connection(null);
		BeeZstdState.clearCompressionLevel(connection);
		BeeZstdState.clearFlushIntervalMillis(connection);
		BeeZstdState.setCompressionLevel(connection, 15);
		BeeZstdState.setFlushIntervalMillis(connection, 2);
		assertEquals(15, BeeZstdState.getCompressionLevel(connection));
		assertEquals(2, BeeZstdState.getFlushIntervalMillis(connection));
		BeeZstdState.clearCompressionLevel(connection);
		BeeZstdState.clearFlushIntervalMillis(connection);
		assertEquals(9, BeeZstdState.getCompressionLevel(connection));
		assertEquals(6, BeeZstdState.getFlushIntervalMillis(connection));
	}
}
```

- [ ] **步骤 2：运行测试，先看到 `flushIntervalMillis` 相关编译失败**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdConfigTest
```

预期：编译失败，报出 `getFlushIntervalMillis`、`setFlushIntervalMillis`、`DEFAULT_FLUSH_INTERVAL_MILLIS` 或 `isValidFlushIntervalMillis` 尚未定义。

- [ ] **步骤 3：在配置类和状态类里补齐 FLUSH 间隔逻辑**

在 `src/main/java/cn/ragingbull/beezstd/BeeZstdState.java` 里加入常量、Map 和方法：

```java
public static final int DEFAULT_FLUSH_INTERVAL_MILLIS = 3;
public static final int MIN_FLUSH_INTERVAL_MILLIS = 0;

private static final Map<Connection, Integer> FLUSH_INTERVALS = new ConcurrentHashMap<>();

public static boolean isValidFlushIntervalMillis(int flushIntervalMillis) {
	return flushIntervalMillis >= MIN_FLUSH_INTERVAL_MILLIS;
}

public static void setFlushIntervalMillis(Connection connection, int flushIntervalMillis) {
	if (connection == null) {
		return;
	}
	if (isValidFlushIntervalMillis(flushIntervalMillis)) {
		FLUSH_INTERVALS.put(connection, flushIntervalMillis);
	} else {
		FLUSH_INTERVALS.remove(connection);
	}
}

public static int getFlushIntervalMillis(Connection connection) {
	if (connection == null) {
		return BeeZstdConfig.getFlushIntervalMillis();
	}
	return FLUSH_INTERVALS.getOrDefault(connection, BeeZstdConfig.getFlushIntervalMillis());
}

public static void clearFlushIntervalMillis(Connection connection) {
	if (connection != null) {
		FLUSH_INTERVALS.remove(connection);
	}
}
```

同时把 `clearAll` 扩成：

```java
public static void clearAll(Connection connection) {
	if (connection != null) {
		SERVER_STREAMING.remove(connection);
		CLIENT_STREAMING.remove(connection);
		COMPRESSION_LEVELS.remove(connection);
		FLUSH_INTERVALS.remove(connection);
		STATS.remove(connection);
	}
}
```

在 `src/main/java/cn/ragingbull/beezstd/BeeZstdConfig.java` 中加入第二个键和值：

```java
private static final String FLUSH_INTERVAL_KEY = "flushIntervalMillis";

private static int flushIntervalMillis = BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS;
```

把 `init(Path configDir)` 改成同时读取两个配置项：

```java
static void init(Path configDir) {
	configFile = configDir.resolve(FILE_NAME);
	compressionLevel = BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
	flushIntervalMillis = BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS;
	if (Files.exists(configFile)) {
		Properties properties = new Properties();
		try (InputStream inputStream = Files.newInputStream(configFile)) {
			properties.load(inputStream);
			compressionLevel = parseCompressionLevel(properties.getProperty(COMPRESSION_LEVEL_KEY));
			flushIntervalMillis = parseFlushIntervalMillis(properties.getProperty(FLUSH_INTERVAL_KEY));
		} catch (IOException ignored) {
			compressionLevel = BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
			flushIntervalMillis = BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS;
		}
	}
	save();
}
```

新增 getter / setter / parser：

```java
public static int getFlushIntervalMillis() {
	return flushIntervalMillis;
}

public static void setFlushIntervalMillis(int flushIntervalMillis) {
	BeeZstdConfig.flushIntervalMillis = BeeZstdState.isValidFlushIntervalMillis(flushIntervalMillis)
		? flushIntervalMillis
		: BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS;
}

private static int parseFlushIntervalMillis(String value) {
	if (value == null) {
		return BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS;
	}
	try {
		int parsed = Integer.parseInt(value.trim());
		return BeeZstdState.isValidFlushIntervalMillis(parsed)
			? parsed
			: BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS;
	} catch (NumberFormatException ignored) {
		return BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS;
	}
}
```

把 `save()` 改成固定写两行：

```java
Files.writeString(
	configFile,
	COMPRESSION_LEVEL_KEY + "=" + compressionLevel + System.lineSeparator()
		+ FLUSH_INTERVAL_KEY + "=" + flushIntervalMillis + System.lineSeparator()
);
```

- [ ] **步骤 4：重新运行配置测试，确认默认值、回退和持久化都通过**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdConfigTest
```

预期：`BeeZstdConfigTest` 全部通过，输出包含 `BUILD SUCCESSFUL`。

- [ ] **步骤 5：如果目录已纳入 git，提交配置层检查点**

```bash
git add src/main/java/cn/ragingbull/beezstd/BeeZstdConfig.java src/main/java/cn/ragingbull/beezstd/BeeZstdState.java src/test/java/cn/ragingbull/beezstd/BeeZstdConfigTest.java
git commit -m "feat: add BeeZstd flush interval config"
```

### 任务 2：扩展登录协商 payload，并同步连接级压缩参数

**文件：**
- 修改：`src/test/java/cn/ragingbull/beezstd/BeeZstdLoginPayloadTest.java`
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdLoginPayload.java`
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdNegotiation.java`
- 修改：`src/client/java/cn/ragingbull/beezstd/client/BeeZstdClientNegotiation.java`

- [ ] **步骤 1：先把 payload 测试扩成 4 个字段的 round-trip**

把 `src/test/java/cn/ragingbull/beezstd/BeeZstdLoginPayloadTest.java` 改成下面这份完整内容：

```java
package cn.ragingbull.beezstd;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BeeZstdLoginPayloadTest {
	@Test
	void roundtripReadsAndWritesProtocolVersionStreamThresholdCompressionLevelAndFlushInterval() {
		BeeZstdLoginPayload payload = new BeeZstdLoginPayload(1, 1_048_576, 7, 5);
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());

		payload.write(buffer);
		BeeZstdLoginPayload decoded = BeeZstdLoginPayload.read(buffer);

		assertEquals(1, decoded.protocolVersion());
		assertEquals(1_048_576, decoded.streamThreshold());
		assertEquals(7, decoded.compressionLevel());
		assertEquals(5, decoded.flushIntervalMillis());
	}

	@Test
	void readRejectsInvalidFlushInterval() {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		buffer.writeVarInt(1);
		buffer.writeVarInt(1_048_576);
		buffer.writeVarInt(7);
		buffer.writeVarInt(-1);

		assertThrows(IllegalArgumentException.class, () -> BeeZstdLoginPayload.read(buffer));
	}
}
```

- [ ] **步骤 2：运行测试，先得到 payload 构造器签名不匹配的失败**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdLoginPayloadTest
```

预期：编译失败，提示 `BeeZstdLoginPayload` 仍然只接收 3 个参数，或 `flushIntervalMillis()` 不存在。

- [ ] **步骤 3：把 payload 与协商逻辑扩成同时同步两个参数**

把 `src/main/java/cn/ragingbull/beezstd/BeeZstdLoginPayload.java` 更新为：

```java
package cn.ragingbull.beezstd;

import net.minecraft.network.FriendlyByteBuf;

public record BeeZstdLoginPayload(int protocolVersion, int streamThreshold, int compressionLevel, int flushIntervalMillis) {
	public BeeZstdLoginPayload {
		if (!BeeZstdState.isValidCompressionLevel(compressionLevel)) {
			throw new IllegalArgumentException("Invalid compression level: " + compressionLevel);
		}
		if (!BeeZstdState.isValidFlushIntervalMillis(flushIntervalMillis)) {
			throw new IllegalArgumentException("Invalid flush interval millis: " + flushIntervalMillis);
		}
	}

	public void write(FriendlyByteBuf buf) {
		buf.writeVarInt(protocolVersion);
		buf.writeVarInt(streamThreshold);
		buf.writeVarInt(compressionLevel);
		buf.writeVarInt(flushIntervalMillis);
	}

	public static BeeZstdLoginPayload read(FriendlyByteBuf buf) {
		return new BeeZstdLoginPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
	}
}
```

把 `src/main/java/cn/ragingbull/beezstd/BeeZstdNegotiation.java` 的 query start / response 和 disconnect 清理改成：

```java
ServerLoginConnectionEvents.DISCONNECT.register((handler, server) -> {
	Connection connection = ((ServerLoginPacketListenerImplAccessor) handler).beezstd$getConnection();
	BeeZstdState.clearServer(connection);
	BeeZstdState.clearCompressionLevel(connection);
	BeeZstdState.clearFlushIntervalMillis(connection);
	BeeZstdState.clearStats(connection);
});
```

```java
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
```

```java
private static void onQueryResponse(MinecraftServer server, ServerLoginPacketListenerImpl handler, boolean understood, FriendlyByteBuf buf, ServerLoginNetworking.LoginSynchronizer synchronizer, net.fabricmc.fabric.api.networking.v1.PacketSender responseSender) {
	Connection connection = ((ServerLoginPacketListenerImplAccessor) handler).beezstd$getConnection();
	if (connection.isMemoryConnection() || !understood || buf == null || !buf.isReadable()) {
		BeeZstdState.clearServer(connection);
		BeeZstdState.clearCompressionLevel(connection);
		BeeZstdState.clearFlushIntervalMillis(connection);
		return;
	}

	int version = buf.readVarInt();
	boolean enabled = buf.readBoolean();
	if (version != PROTOCOL_VERSION || !enabled) {
		BeeZstdState.clearServer(connection);
		BeeZstdState.clearCompressionLevel(connection);
		BeeZstdState.clearFlushIntervalMillis(connection);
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
```

把 `src/client/java/cn/ragingbull/beezstd/client/BeeZstdClientNegotiation.java` 中的 INIT / DISCONNECT / query handler 改成：

```java
ClientLoginConnectionEvents.INIT.register((handler, client) -> {
	Connection connection = ((ClientLoginNetworkHandlerAccessor) handler).beezstd$getConnection();
	BeeZstdState.clearClient(connection);
	BeeZstdState.clearCompressionLevel(connection);
	BeeZstdState.clearFlushIntervalMillis(connection);
	BeeZstdState.clearStats(connection);
});
```

```java
ClientLoginConnectionEvents.DISCONNECT.register((handler, client) -> {
	Connection connection = ((ClientLoginNetworkHandlerAccessor) handler).beezstd$getConnection();
	BeeZstdState.clearClient(connection);
	BeeZstdState.clearCompressionLevel(connection);
	BeeZstdState.clearFlushIntervalMillis(connection);
	BeeZstdState.clearStats(connection);
});
```

```java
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
```

- [ ] **步骤 4：重新运行 payload 测试，确认协商数据会被正确编码和解码**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdLoginPayloadTest
```

预期：`BeeZstdLoginPayloadTest` 全部通过，输出包含 `BUILD SUCCESSFUL`。

- [ ] **步骤 5：如果目录已纳入 git，提交协商层检查点**

```bash
git add src/main/java/cn/ragingbull/beezstd/BeeZstdLoginPayload.java src/main/java/cn/ragingbull/beezstd/BeeZstdNegotiation.java src/client/java/cn/ragingbull/beezstd/client/BeeZstdClientNegotiation.java src/test/java/cn/ragingbull/beezstd/BeeZstdLoginPayloadTest.java
git commit -m "feat: sync BeeZstd flush interval in login payload"
```

### 任务 3：让编码器支持 `0ms` 立即 FLUSH 和 `>0ms` 定时 FLUSH

**文件：**
- 创建：`src/test/java/cn/ragingbull/beezstd/BeeZstdStreamEncoderTest.java`
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdStreamEncoder.java`
- 修改：`src/main/java/cn/ragingbull/beezstd/mixin/ConnectionMixin.java`
- 修改：`src/test/java/cn/ragingbull/beezstd/BeeZstdPipelineTest.java`

- [ ] **步骤 1：先增加覆盖两条 FLUSH 路径的编码器测试**

创建 `src/test/java/cn/ragingbull/beezstd/BeeZstdStreamEncoderTest.java`：

```java
package cn.ragingbull.beezstd;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.Varint21FrameDecoder;
import net.minecraft.network.Varint21LengthFieldPrepender;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeeZstdStreamEncoderTest {
	@Test
	void immediateFlushModeRoundTripsSingleFrame() {
		byte[] payload = beezstd$payload(512);
		ByteBuf compressed = beezstd$encodeSingleFrame(payload, 0);
		byte[] decoded = beezstd$decodeSingleFrame(compressed);
		assertArrayEquals(payload, decoded);
	}

	@Test
	void delayedFlushModeRoundTripsFramesAfterScheduledFlush() {
		byte[] first = beezstd$payload(700);
		byte[] second = beezstd$payload(900);
		EmbeddedChannel outbound = new EmbeddedChannel(
			new Varint21LengthFieldPrepender(),
			new BeeZstdStreamEncoder(null, 3, 3)
		);

		outbound.writeOutbound(Unpooled.wrappedBuffer(first));
		outbound.writeOutbound(Unpooled.wrappedBuffer(second));
		outbound.advanceTimeBy(3, TimeUnit.MILLISECONDS);
		outbound.runScheduledPendingTasks();

		ByteBuf combined = Unpooled.buffer();
		for (ByteBuf part; (part = outbound.readOutbound()) != null; ) {
			combined.writeBytes(part);
			part.release();
		}

		EmbeddedChannel inbound = new EmbeddedChannel(new Varint21FrameDecoder(null), new BeeZstdStreamDecoder());
		assertTrue(inbound.writeInbound(combined.retainedDuplicate()));
		beezstd$assertFrame(inbound, first);
		beezstd$assertFrame(inbound, second);
		combined.release();
		outbound.finishAndReleaseAll();
		inbound.finishAndReleaseAll();
	}

	private static ByteBuf beezstd$encodeSingleFrame(byte[] payload, int flushIntervalMillis) {
		EmbeddedChannel outbound = new EmbeddedChannel(
			new Varint21LengthFieldPrepender(),
			new BeeZstdStreamEncoder(null, 3, flushIntervalMillis)
		);
		outbound.writeOutbound(Unpooled.wrappedBuffer(payload));
		if (flushIntervalMillis > 0) {
			outbound.advanceTimeBy(flushIntervalMillis, TimeUnit.MILLISECONDS);
			outbound.runScheduledPendingTasks();
		}
		ByteBuf combined = Unpooled.buffer();
		for (ByteBuf part; (part = outbound.readOutbound()) != null; ) {
			combined.writeBytes(part);
			part.release();
		}
		outbound.finishAndReleaseAll();
		return combined;
	}

	private static byte[] beezstd$decodeSingleFrame(ByteBuf compressed) {
		EmbeddedChannel inbound = new EmbeddedChannel(new Varint21FrameDecoder(null), new BeeZstdStreamDecoder());
		assertTrue(inbound.writeInbound(compressed.retainedDuplicate()));
		ByteBuf decoded = inbound.readInbound();
		assertNotNull(decoded);
		byte[] payload = new byte[decoded.readableBytes()];
		decoded.readBytes(payload);
		decoded.release();
		inbound.finishAndReleaseAll();
		compressed.release();
		return payload;
	}

	private static byte[] beezstd$payload(int size) {
		byte[] payload = new byte[size];
		for (int i = 0; i < payload.length; i++) {
			payload[i] = (byte) (i * 17);
		}
		return payload;
	}

	private static void beezstd$assertFrame(EmbeddedChannel inbound, byte[] expected) {
		ByteBuf decoded = inbound.readInbound();
		assertNotNull(decoded);
		byte[] actual = new byte[decoded.readableBytes()];
		decoded.readBytes(actual);
		decoded.release();
		assertArrayEquals(expected, actual);
	}
}
```

- [ ] **步骤 2：运行测试，先得到编码器构造器签名不匹配的失败**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdStreamEncoderTest
```

预期：编译失败，提示 `BeeZstdStreamEncoder` 还没有 `(Connection, int, int)` 构造器。

- [ ] **步骤 3：在编码器里实现定时 FLUSH，并让连接安装阶段读取协商参数**

把 `src/main/java/cn/ragingbull/beezstd/BeeZstdStreamEncoder.java` 的字段和构造器扩成：

```java
private final int flushIntervalMillis;
private io.netty.util.concurrent.ScheduledFuture<?> scheduledFlush;

public BeeZstdStreamEncoder(int level) {
	this(null, level, 0);
}

public BeeZstdStreamEncoder(Connection connection, int level) {
	this(connection, level, 0);
}

public BeeZstdStreamEncoder(Connection connection, int level, int flushIntervalMillis) {
	this.connection = connection;
	this.flushIntervalMillis = flushIntervalMillis;
	this.compressCtx = new ZstdCompressCtx()
		.setLevel(level)
		.setChecksum(false)
		.setContentSize(false)
		.setDictID(false);
}
```

把 `encode` 改成根据 `flushIntervalMillis` 选择 `FLUSH` 或 `CONTINUE`：

```java
@Override
protected void encode(ChannelHandlerContext context, ByteBuf message, ByteBuf out) {
	BeeZstdState.Stats stats = BeeZstdState.getStats(connection);
	ByteBuffer input = toInputBuffer(message);
	int uncompressedBytes = input.remaining();
	int compressedBefore = out.writerIndex();
	beezstd$compressInto(out, input, flushIntervalMillis == 0 ? EndDirective.FLUSH : EndDirective.CONTINUE);
	int compressedBytes = out.writerIndex() - compressedBefore;
	stats.addOutbound(uncompressedBytes, compressedBytes);
	if (flushIntervalMillis > 0) {
		beezstd$scheduleFlush(context, stats);
	}
}
```

新增压缩与定时 FLUSH 辅助方法：

```java
private void beezstd$compressInto(ByteBuf out, ByteBuffer input, EndDirective directive) {
	boolean finished = false;
	while (!finished) {
		outputBuffer.clear();
		int beforeInput = input.position();
		finished = compressCtx.compressDirectByteBufferStream(outputBuffer, input, directive);
		int produced = outputBuffer.position();
		outputBuffer.flip();
		if (produced > 0) {
			out.writeBytes(outputBuffer);
		}
		if (input.position() == beforeInput && produced == 0) {
			break;
		}
	}
}

private void beezstd$scheduleFlush(ChannelHandlerContext context, BeeZstdState.Stats stats) {
	if (scheduledFlush != null && !scheduledFlush.isDone()) {
		return;
	}
	scheduledFlush = context.executor().schedule(() -> beezstd$flushPending(context, stats), flushIntervalMillis, java.util.concurrent.TimeUnit.MILLISECONDS);
}

private void beezstd$flushPending(ChannelHandlerContext context, BeeZstdState.Stats stats) {
	scheduledFlush = null;
	ByteBuf flushed = context.alloc().buffer();
	try {
		beezstd$compressInto(flushed, ByteBuffer.allocateDirect(0), EndDirective.FLUSH);
		if (flushed.isReadable()) {
			stats.addOutbound(0, flushed.readableBytes());
			context.writeAndFlush(flushed);
			flushed = null;
		} else {
			context.flush();
		}
	} finally {
		if (flushed != null) {
			flushed.release();
		}
	}
}
```

把 `handlerRemoved` 改成在移除 handler 时取消定时任务、补做一次最终 FLUSH，然后再关闭上下文：

```java
@Override
public void handlerRemoved(ChannelHandlerContext context) {
	if (scheduledFlush != null) {
		scheduledFlush.cancel(false);
		scheduledFlush = null;
	}
	ByteBuf flushed = context.alloc().buffer();
	try {
		beezstd$compressInto(flushed, ByteBuffer.allocateDirect(0), EndDirective.FLUSH);
		if (flushed.isReadable()) {
			context.write(flushed);
			context.flush();
			flushed = null;
		}
	} finally {
		if (flushed != null) {
			flushed.release();
		}
		compressCtx.close();
	}
}
```

把 `src/main/java/cn/ragingbull/beezstd/mixin/ConnectionMixin.java` 的安装和清理逻辑改成：

```java
if (connection.isMemoryConnection()) {
	BeeZstdState.clearServer(connection);
	BeeZstdState.clearClient(connection);
	BeeZstdState.clearCompressionLevel(connection);
	BeeZstdState.clearFlushIntervalMillis(connection);
	return;
}
```

```java
beezstd$replaceAfter(
	pipeline,
	"prepender",
	"beezstd_compress",
	new BeeZstdStreamEncoder(
		connection,
		BeeZstdState.getCompressionLevel(connection),
		BeeZstdState.getFlushIntervalMillis(connection)
	)
);
```

```java
BeeZstdState.clearServer(connection);
BeeZstdState.clearClient(connection);
BeeZstdState.clearCompressionLevel(connection);
BeeZstdState.clearFlushIntervalMillis(connection);
```

把 `src/test/java/cn/ragingbull/beezstd/BeeZstdPipelineTest.java` 中所有编码器构造器替换成新的三参形式，避免默认值绕过这次改动：

```java
new BeeZstdStreamEncoder(null, BeeZstdState.COMPRESSION_LEVEL, 0)
```

- [ ] **步骤 4：运行编码器和管线测试，确认两条编码路径都能正常解码**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdStreamEncoderTest --tests cn.ragingbull.beezstd.BeeZstdPipelineTest
```

预期：两个测试类都通过，输出包含 `BUILD SUCCESSFUL`。

- [ ] **步骤 5：如果目录已纳入 git，提交编码器检查点**

```bash
git add src/main/java/cn/ragingbull/beezstd/BeeZstdStreamEncoder.java src/main/java/cn/ragingbull/beezstd/mixin/ConnectionMixin.java src/test/java/cn/ragingbull/beezstd/BeeZstdStreamEncoderTest.java src/test/java/cn/ragingbull/beezstd/BeeZstdPipelineTest.java
git commit -m "feat: add scheduled BeeZstd stream flush"
```

### 任务 4：更新状态命令输出，并完成整体验证

**文件：**
- 修改：`src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java`
- 修改：`src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java`
- 回归：`src/test/java/cn/ragingbull/beezstd/BeeZstdConfigTest.java`
- 回归：`src/test/java/cn/ragingbull/beezstd/BeeZstdLoginPayloadTest.java`
- 回归：`src/test/java/cn/ragingbull/beezstd/BeeZstdStreamEncoderTest.java`
- 回归：`src/test/java/cn/ragingbull/beezstd/BeeZstdPipelineTest.java`

- [ ] **步骤 1：先把命令层测试改成固定 7 行输出**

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
		assertEquals(List.of("BeeZstd 设置失败：压缩等级必须在 1 到 22 之间。"), beezstd$lineStrings(lines));
	}

	private static List<String> beezstd$lineStrings(List<MutableComponent> lines) {
		return lines.stream().map(MutableComponent::getString).toList();
	}
}
```

- [ ] **步骤 2：运行测试，确认当前命令签名还缺少 FLUSH 间隔参数**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdCommandsTest
```

预期：编译失败，提示 `beezstd$buildStatusLines` 仍只接收 3 个参数。

- [ ] **步骤 3：在命令层显示当前连接 FLUSH 间隔**

把 `src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java` 的状态查询逻辑改成：

```java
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
```

把 `beezstd$buildStatusLines` 改成 7 行：

```java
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
```

- [ ] **步骤 4：重新跑命令层、配置层、payload 与编码器测试，再跑完整构建**

运行：

```bash
cd "/home/ragingbull/BeeZstd" && ./gradlew test --tests cn.ragingbull.beezstd.BeeZstdCommandsTest --tests cn.ragingbull.beezstd.BeeZstdConfigTest --tests cn.ragingbull.beezstd.BeeZstdLoginPayloadTest --tests cn.ragingbull.beezstd.BeeZstdStreamEncoderTest --tests cn.ragingbull.beezstd.BeeZstdPipelineTest && ./gradlew test && ./gradlew build
```

预期：定向测试和完整测试都通过，并产出新的 `build/libs/BeeZstd-1.0.0.jar`。

- [ ] **步骤 5：人工冒烟验证状态命令、配置文件和新连接参数语义**

按下面顺序验证：

```text
1. 启动服务端，确认自动生成 config/beezstd.properties，默认内容为：
   compressionLevel=3
   flushIntervalMillis=3
2. 客户端进入服务器，执行 /beezstd 与 /beezstd status，确认两者输出完全一致。
3. 确认状态里显示：
   当前压缩等级：3
   当前 FLUSH 间隔：3 ms
4. 执行 /beezstd setlevel 9。
5. 不重连，立刻再次执行 /beezstd status，确认当前连接仍显示旧等级，证明没有热切换现有连接。
6. 退出客户端，修改 config/beezstd.properties 为：
   compressionLevel=9
   flushIntervalMillis=0
7. 重启服务端并重新连接。
8. 再次执行 /beezstd status，确认显示：
   当前压缩等级：9
   当前 FLUSH 间隔：0 ms
9. 检查配置文件未被回滚，仍保留 compressionLevel=9 和 flushIntervalMillis=0。
10. 再把 flushIntervalMillis 改回 3，重启并重连，确认新连接显示 3 ms。
```

预期：
- `/beezstd` 与 `/beezstd status` 输出一致。
- 未启用时统计项显示 `暂无数据`。
- 新连接会使用更新后的压缩等级与 FLUSH 间隔。
- 旧连接不会因 `/beezstd setlevel` 被热切换。
- 客户端与服务端在同一连接上使用相同的协商参数。

- [ ] **步骤 6：如果目录已纳入 git，提交最终检查点**

```bash
git add src/main/java/cn/ragingbull/beezstd/BeeZstdConfig.java src/main/java/cn/ragingbull/beezstd/BeeZstdState.java src/main/java/cn/ragingbull/beezstd/BeeZstdLoginPayload.java src/main/java/cn/ragingbull/beezstd/BeeZstdNegotiation.java src/client/java/cn/ragingbull/beezstd/client/BeeZstdClientNegotiation.java src/main/java/cn/ragingbull/beezstd/mixin/ConnectionMixin.java src/main/java/cn/ragingbull/beezstd/BeeZstdStreamEncoder.java src/main/java/cn/ragingbull/beezstd/BeeZstdCommands.java src/test/java/cn/ragingbull/beezstd/BeeZstdConfigTest.java src/test/java/cn/ragingbull/beezstd/BeeZstdLoginPayloadTest.java src/test/java/cn/ragingbull/beezstd/BeeZstdStreamEncoderTest.java src/test/java/cn/ragingbull/beezstd/BeeZstdCommandsTest.java src/test/java/cn/ragingbull/beezstd/BeeZstdPipelineTest.java docs/superpowers/specs/2026-04-17-beezstd-level-command-design.md docs/superpowers/plans/2026-04-17-beezstd-flush-interval-plan.md
git commit -m "feat: add BeeZstd flush interval negotiation"
```