package cn.ragingbull.beezstd;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.network.Connection;

public final class BeeZstdState {
	public static final int STREAM_THRESHOLD = 1_048_576;
	public static final int MIN_COMPRESSION_LEVEL = 1;
	public static final int MAX_COMPRESSION_LEVEL = 22;
	public static final int DEFAULT_COMPRESSION_LEVEL = 9;
	public static final int DEFAULT_FLUSH_INTERVAL_MILLIS = 3;
	public static final int MIN_FLUSH_INTERVAL_MILLIS = 0;
	public static final int COMPRESSION_LEVEL = DEFAULT_COMPRESSION_LEVEL;

	private static final Map<Connection, Boolean> SERVER_STREAMING = new ConcurrentHashMap<>();
	private static final Map<Connection, Boolean> CLIENT_STREAMING = new ConcurrentHashMap<>();
	private static final Map<Connection, Integer> COMPRESSION_LEVELS = new ConcurrentHashMap<>();
	private static final Map<Connection, Integer> FLUSH_INTERVALS = new ConcurrentHashMap<>();
	private static final Map<Connection, BeeZstdState.Stats> STATS = new ConcurrentHashMap<>();

	private BeeZstdState() {
	}

	public static void markServerStreaming(Connection connection, boolean enabled) {
		if (connection == null) {
			return;
		}
		if (enabled) {
			SERVER_STREAMING.put(connection, Boolean.TRUE);
		} else {
			SERVER_STREAMING.remove(connection);
		}
	}

	public static boolean isServerStreaming(Connection connection) {
		return connection != null && SERVER_STREAMING.containsKey(connection);
	}

	public static void clearServer(Connection connection) {
		if (connection != null) {
			SERVER_STREAMING.remove(connection);
		}
	}

	public static void markClientStreaming(Connection connection, boolean enabled) {
		if (connection == null) {
			return;
		}
		if (enabled) {
			CLIENT_STREAMING.put(connection, Boolean.TRUE);
		} else {
			CLIENT_STREAMING.remove(connection);
		}
	}

	public static boolean isClientStreaming(Connection connection) {
		return connection != null && CLIENT_STREAMING.containsKey(connection);
	}

	public static void clearClient(Connection connection) {
		if (connection != null) {
			CLIENT_STREAMING.remove(connection);
		}
	}

	public static boolean isValidCompressionLevel(int compressionLevel) {
		return compressionLevel >= MIN_COMPRESSION_LEVEL && compressionLevel <= MAX_COMPRESSION_LEVEL;
	}

	public static void setCompressionLevel(Connection connection, int compressionLevel) {
		if (connection == null) {
			return;
		}
		if (isValidCompressionLevel(compressionLevel)) {
			COMPRESSION_LEVELS.put(connection, compressionLevel);
		} else {
			COMPRESSION_LEVELS.remove(connection);
		}
	}

	public static int getCompressionLevel(Connection connection) {
		if (connection == null) {
			return BeeZstdConfig.getCompressionLevel();
		}
		return COMPRESSION_LEVELS.getOrDefault(connection, BeeZstdConfig.getCompressionLevel());
	}

	public static void clearCompressionLevel(Connection connection) {
		if (connection != null) {
			COMPRESSION_LEVELS.remove(connection);
		}
	}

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

	public static Stats getStats(Connection connection) {
		if (connection == null) {
			return new Stats();
		}
		return STATS.computeIfAbsent(connection, ignored -> new Stats());
	}

	public static void clearStats(Connection connection) {
		if (connection != null) {
			STATS.remove(connection);
		}
	}

	public static void clearAll(Connection connection) {
		if (connection != null) {
			SERVER_STREAMING.remove(connection);
			CLIENT_STREAMING.remove(connection);
			COMPRESSION_LEVELS.remove(connection);
			FLUSH_INTERVALS.remove(connection);
			STATS.remove(connection);
		}
	}

	public static final class Stats {
		private final LongAdder outboundCompressedBytes = new LongAdder();
		private final LongAdder outboundUncompressedBytes = new LongAdder();
		private final LongAdder inboundCompressedBytes = new LongAdder();
		private final LongAdder inboundUncompressedBytes = new LongAdder();

		public void addOutbound(int uncompressedBytes, int compressedBytes) {
			outboundUncompressedBytes.add(uncompressedBytes);
			outboundCompressedBytes.add(compressedBytes);
		}

		public void addInbound(int compressedBytes, int uncompressedBytes) {
			inboundCompressedBytes.add(compressedBytes);
			inboundUncompressedBytes.add(uncompressedBytes);
		}

		public long outboundCompressedBytes() {
			return outboundCompressedBytes.sum();
		}

		public long outboundUncompressedBytes() {
			return outboundUncompressedBytes.sum();
		}

		public long inboundCompressedBytes() {
			return inboundCompressedBytes.sum();
		}

		public long inboundUncompressedBytes() {
			return inboundUncompressedBytes.sum();
		}
	}
}
