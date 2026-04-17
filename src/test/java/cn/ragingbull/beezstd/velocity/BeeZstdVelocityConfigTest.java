package cn.ragingbull.beezstd.velocity;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeeZstdVelocityConfigTest {

    @TempDir
    Path tempDir;

    private final Logger logger = org.slf4j.LoggerFactory.getLogger(BeeZstdVelocityConfigTest.class);

    @Test
    void initCreatesDefaultConfigFile() throws Exception {
        BeeZstdVelocityConfig.init(tempDir, logger);

        assertEquals(9, BeeZstdVelocityConfig.getCompressionLevel());
        assertEquals(3, BeeZstdVelocityConfig.getFlushIntervalMillis());
        assertFalse(BeeZstdVelocityConfig.isForceClientMod());
        assertTrue(Files.exists(tempDir.resolve("beezstdvelocity.properties")));
    }

    @Test
    void initReadsExistingValues() throws Exception {
        Files.writeString(tempDir.resolve("beezstdvelocity.properties"), "compressionLevel=7\nflushIntervalMillis=5\nforceClientMod=true\n");

        BeeZstdVelocityConfig.init(tempDir, logger);

        assertEquals(7, BeeZstdVelocityConfig.getCompressionLevel());
        assertEquals(5, BeeZstdVelocityConfig.getFlushIntervalMillis());
        assertTrue(BeeZstdVelocityConfig.isForceClientMod());
    }

    @Test
    void settersValidateAndPersistValues() throws Exception {
        BeeZstdVelocityConfig.init(tempDir, logger);

        assertTrue(BeeZstdVelocityConfig.setCompressionLevel(11, logger));
        assertTrue(BeeZstdVelocityConfig.setFlushIntervalMillis(0, logger));
        assertFalse(BeeZstdVelocityConfig.setCompressionLevel(23, logger));
        assertFalse(BeeZstdVelocityConfig.setFlushIntervalMillis(-1, logger));

        assertEquals("""
                compressionLevel=11
                flushIntervalMillis=0
                forceClientMod=false
                """.trim(), Files.readString(tempDir.resolve("beezstdvelocity.properties")).trim());
    }
}
