package cn.ragingbull.beezstd.velocity;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.slf4j.Logger;

public final class BeeZstdVelocityConfig {

    private static final String FILE_NAME = "beezstdvelocity.properties";
    private static final String COMPRESSION_LEVEL_KEY = "compressionLevel";
    private static final String FLUSH_INTERVAL_KEY = "flushIntervalMillis";
    private static final String FORCE_CLIENT_MOD_KEY = "forceClientMod";

    private static Path configFile;
    private static int compressionLevel = BeeZstdVelocityState.DEFAULT_COMPRESSION_LEVEL;
    private static int flushIntervalMillis = BeeZstdVelocityState.DEFAULT_FLUSH_INTERVAL_MILLIS;
    private static boolean forceClientMod;

    private BeeZstdVelocityConfig() {
    }

    public static void init(Path dataDirectory, Logger logger) {
        configFile = dataDirectory.resolve(FILE_NAME);
        compressionLevel = BeeZstdVelocityState.DEFAULT_COMPRESSION_LEVEL;
        flushIntervalMillis = BeeZstdVelocityState.DEFAULT_FLUSH_INTERVAL_MILLIS;
        forceClientMod = false;
        if (Files.exists(configFile)) {
            Properties properties = new Properties();
            try (InputStream inputStream = Files.newInputStream(configFile)) {
                properties.load(inputStream);
                compressionLevel = parseCompressionLevel(properties.getProperty(COMPRESSION_LEVEL_KEY));
                flushIntervalMillis = parseFlushIntervalMillis(properties.getProperty(FLUSH_INTERVAL_KEY));
                forceClientMod = parseForceClientMod(properties.getProperty(FORCE_CLIENT_MOD_KEY));
            } catch (IOException ignored) {
                compressionLevel = BeeZstdVelocityState.DEFAULT_COMPRESSION_LEVEL;
                flushIntervalMillis = BeeZstdVelocityState.DEFAULT_FLUSH_INTERVAL_MILLIS;
                forceClientMod = false;
            }
        }
        save(logger);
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

    public static boolean setCompressionLevel(int value, Logger logger) {
        if (value < 1 || value > 22) {
            return false;
        }
        compressionLevel = value;
        save(logger);
        return true;
    }

    public static boolean setFlushIntervalMillis(int value, Logger logger) {
        if (value < 0) {
            return false;
        }
        flushIntervalMillis = value;
        save(logger);
        return true;
    }

    private static void save(Logger logger) {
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
            logger.warn("Failed to save BeeZstdVelocity config", exception);
        }
    }

    private static int parseCompressionLevel(String value) {
        if (value == null) {
            return BeeZstdVelocityState.DEFAULT_COMPRESSION_LEVEL;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return parsed >= 1 && parsed <= 22 ? parsed : BeeZstdVelocityState.DEFAULT_COMPRESSION_LEVEL;
        } catch (NumberFormatException ignored) {
            return BeeZstdVelocityState.DEFAULT_COMPRESSION_LEVEL;
        }
    }

    private static int parseFlushIntervalMillis(String value) {
        if (value == null) {
            return BeeZstdVelocityState.DEFAULT_FLUSH_INTERVAL_MILLIS;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return parsed >= 0 ? parsed : BeeZstdVelocityState.DEFAULT_FLUSH_INTERVAL_MILLIS;
        } catch (NumberFormatException ignored) {
            return BeeZstdVelocityState.DEFAULT_FLUSH_INTERVAL_MILLIS;
        }
    }

    private static boolean parseForceClientMod(String value) {
        return value != null && Boolean.parseBoolean(value.trim());
    }
}
