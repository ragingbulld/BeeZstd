package cn.ragingbull.beezstd.velocity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeeZstdVelocityStateTest {

    @Test
    void clearShouldRestoreDefaultDisabledValues() {
        Object connection = new Object();
        BeeZstdVelocityState.enable(connection, 15, 8);
        BeeZstdVelocityState.clear(connection);

        assertFalse(BeeZstdVelocityState.isEnabled(connection));
        assertEquals(BeeZstdVelocityState.DEFAULT_COMPRESSION_LEVEL, BeeZstdVelocityState.getCompressionLevel(connection));
        assertEquals(BeeZstdVelocityState.DEFAULT_FLUSH_INTERVAL_MILLIS, BeeZstdVelocityState.getFlushIntervalMillis(connection));
        assertNull(BeeZstdVelocityState.getFallbackReason(connection));
    }

    @Test
    void enableShouldExposeConfiguredValues() {
        Object connection = new Object();
        BeeZstdVelocityState.clear(connection);
        BeeZstdVelocityState.enable(connection, 12, 7);

        assertTrue(BeeZstdVelocityState.isEnabled(connection));
        assertEquals(12, BeeZstdVelocityState.getCompressionLevel(connection));
        assertEquals(7, BeeZstdVelocityState.getFlushIntervalMillis(connection));
        assertNull(BeeZstdVelocityState.getFallbackReason(connection));
    }

    @Test
    void disableShouldStoreFallbackReason() {
        Object connection = new Object();
        BeeZstdVelocityState.clear(connection);
        BeeZstdVelocityState.disable(connection, "unsupported-client");

        assertFalse(BeeZstdVelocityState.isEnabled(connection));
        assertEquals(BeeZstdVelocityState.DEFAULT_COMPRESSION_LEVEL, BeeZstdVelocityState.getCompressionLevel(connection));
        assertEquals(BeeZstdVelocityState.DEFAULT_FLUSH_INTERVAL_MILLIS, BeeZstdVelocityState.getFlushIntervalMillis(connection));
        assertEquals("unsupported-client", BeeZstdVelocityState.getFallbackReason(connection));
    }

    @Test
    void clearShouldRemoveDisabledFallbackState() {
        Object connection = new Object();
        BeeZstdVelocityState.disable(connection, "protocol mismatch");

        BeeZstdVelocityState.clear(connection);

        assertFalse(BeeZstdVelocityState.isEnabled(connection));
        assertNull(BeeZstdVelocityState.getFallbackReason(connection));
    }

    @Test
    void enableShouldRejectInvalidCompressionLevel() {
        Object connection = new Object();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> BeeZstdVelocityState.enable(connection, 0, 3)
        );

        assertEquals("Invalid compression level: 0", exception.getMessage());
    }

    @Test
    void enableShouldRejectNegativeFlushIntervalMillis() {
        Object connection = new Object();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> BeeZstdVelocityState.enable(connection, 9, -1)
        );

        assertEquals("Invalid flush interval millis: -1", exception.getMessage());
    }
}
