package cn.ragingbull.beezstd;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

public final class BeeZstdConfig {
	private static final String FILE_NAME = "beezstd.properties";
	private static final String COMPRESSION_LEVEL_KEY = "compressionLevel";
	private static final String FLUSH_INTERVAL_KEY = "flushIntervalMillis";
	private static final String FORCE_CLIENT_MOD_KEY = "forceClientMod";

	private static Path configFile;
	private static int compressionLevel = BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
	private static int flushIntervalMillis = BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS;
	private static boolean forceClientMod;

	private BeeZstdConfig() {
	}

	public static void init() {
		init(FabricLoader.getInstance().getConfigDir());
	}

	static void init(Path configDir) {
		configFile = configDir.resolve(FILE_NAME);
		compressionLevel = BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
		flushIntervalMillis = BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS;
		forceClientMod = false;
		if (Files.exists(configFile)) {
			Properties properties = new Properties();
			try (InputStream inputStream = Files.newInputStream(configFile)) {
				properties.load(inputStream);
				compressionLevel = parseCompressionLevel(properties.getProperty(COMPRESSION_LEVEL_KEY));
				flushIntervalMillis = parseFlushIntervalMillis(properties.getProperty(FLUSH_INTERVAL_KEY));
				forceClientMod = parseForceClientMod(properties.getProperty(FORCE_CLIENT_MOD_KEY));
			} catch (IOException ignored) {
				compressionLevel = BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
				flushIntervalMillis = BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS;
				forceClientMod = false;
			}
		}
		save();
	}

	public static int getCompressionLevel() {
		return compressionLevel;
	}

	public static int getFlushIntervalMillis() {
		return flushIntervalMillis;
	}

	public static boolean isForceClientMod() {
		return forceClientMod;
	}

	public static void setCompressionLevel(int compressionLevel) {
		BeeZstdConfig.compressionLevel = BeeZstdState.isValidCompressionLevel(compressionLevel)
			? compressionLevel
			: BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
		save();
	}

	public static void setFlushIntervalMillis(int flushIntervalMillis) {
		BeeZstdConfig.flushIntervalMillis = BeeZstdState.isValidFlushIntervalMillis(flushIntervalMillis)
			? flushIntervalMillis
			: BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS;
		save();
	}

	public static void save() {
		if (configFile == null) {
			return;
		}
		try {
			Files.createDirectories(configFile.getParent());
			Files.writeString(
				configFile,
				COMPRESSION_LEVEL_KEY + "=" + compressionLevel + System.lineSeparator()
					+ FLUSH_INTERVAL_KEY + "=" + flushIntervalMillis + System.lineSeparator()
					+ FORCE_CLIENT_MOD_KEY + "=" + forceClientMod + System.lineSeparator()
			);
		} catch (IOException exception) {
			BeeZstdMod.LOGGER.warn("Failed to save BeeZstd config", exception);
		}
	}

	private static int parseCompressionLevel(String value) {
		if (value == null) {
			return BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
		}
		try {
			int parsed = Integer.parseInt(value.trim());
			return BeeZstdState.isValidCompressionLevel(parsed)
				? parsed
				: BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
		} catch (NumberFormatException ignored) {
			return BeeZstdState.DEFAULT_COMPRESSION_LEVEL;
		}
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

	private static boolean parseForceClientMod(String value) {
		return value != null && Boolean.parseBoolean(value.trim());
	}
}
