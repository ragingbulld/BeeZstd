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
		Files.writeString(configDir.resolve("beezstd.properties"), "compressionLevel=7\nflushIntervalMillis=9\nforceClientMod=true\n");

		BeeZstdConfig.init(configDir);

		assertEquals(7, BeeZstdConfig.getCompressionLevel());
		assertEquals(9, BeeZstdConfig.getFlushIntervalMillis());
		assertTrue(BeeZstdConfig.isForceClientMod());
	}

	@Test
	void initFallsBackToDefaultsWhenValuesAreMissingOrInvalid() throws IOException {
		Path missingConfigDir = Files.createDirectories(tempDir.resolve("missing-config"));

		BeeZstdConfig.init(missingConfigDir);

		assertEquals(BeeZstdState.DEFAULT_COMPRESSION_LEVEL, BeeZstdConfig.getCompressionLevel());
		assertEquals(BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS, BeeZstdConfig.getFlushIntervalMillis());
		assertFalse(BeeZstdConfig.isForceClientMod());
		assertTrue(Files.exists(missingConfigDir.resolve("beezstd.properties")));

		Path invalidConfigDir = Files.createDirectories(tempDir.resolve("invalid-config"));
		Files.writeString(invalidConfigDir.resolve("beezstd.properties"), "compressionLevel=0\nflushIntervalMillis=-1\n");

		BeeZstdConfig.init(invalidConfigDir);

		assertEquals(BeeZstdState.DEFAULT_COMPRESSION_LEVEL, BeeZstdConfig.getCompressionLevel());
		assertEquals(BeeZstdState.DEFAULT_FLUSH_INTERVAL_MILLIS, BeeZstdConfig.getFlushIntervalMillis());
		assertFalse(BeeZstdConfig.isForceClientMod());
		assertTrue(Files.readString(invalidConfigDir.resolve("beezstd.properties")).contains("compressionLevel=9"));
		assertTrue(Files.readString(invalidConfigDir.resolve("beezstd.properties")).contains("flushIntervalMillis=3"));
		assertTrue(Files.readString(invalidConfigDir.resolve("beezstd.properties")).contains("forceClientMod=false"));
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
			forceClientMod=false
			""".trim(), Files.readString(configDir.resolve("beezstd.properties")).trim());
	}

	@Test
	void saveWritesForceClientModToPropertiesFile() throws IOException {
		Path configDir = Files.createDirectories(tempDir.resolve("force-client-config"));
		Files.writeString(configDir.resolve("beezstd.properties"), "forceClientMod=true\n");

		BeeZstdConfig.init(configDir);
		assertTrue(BeeZstdConfig.isForceClientMod());
		assertTrue(Files.readString(configDir.resolve("beezstd.properties")).contains("forceClientMod=true"));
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
