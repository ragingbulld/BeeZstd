package cn.ragingbull.beezstd.velocity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BeeZstdVelocityLoginPayloadTest {

    @Test
    void encodeAndDecodeShouldRoundTrip() {
        BeeZstdVelocityLoginPayload payload = new BeeZstdVelocityLoginPayload(1, 1_048_576, 9, 3);

        byte[] encoded = payload.encode();
        BeeZstdVelocityLoginPayload decoded = BeeZstdVelocityLoginPayload.decode(encoded);

        assertArrayEquals(encoded, decoded.encode());
        assertEquals(payload, decoded);
    }

    @Test
    void constructorShouldRejectCompressionLevelBelowMinimum() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new BeeZstdVelocityLoginPayload(1, 1_048_576, 0, 3)
        );

        assertEquals("compressionLevel must be between 1 and 22", exception.getMessage());
    }

    @Test
    void constructorShouldRejectCompressionLevelAboveMaximum() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new BeeZstdVelocityLoginPayload(1, 1_048_576, 23, 3)
        );

        assertEquals("compressionLevel must be between 1 and 22", exception.getMessage());
    }

    @Test
    void constructorShouldRejectNegativeFlushIntervalMillis() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new BeeZstdVelocityLoginPayload(1, 1_048_576, 9, -1)
        );

        assertEquals("flushIntervalMillis must be greater than or equal to 0", exception.getMessage());
    }

    @Test
    void decodeShouldRejectTooLargeVarInt() {
        byte[] invalid = new byte[]{
                (byte) 0x80,
                (byte) 0x80,
                (byte) 0x80,
                (byte) 0x80,
                (byte) 0x80,
                0x01
        };

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> BeeZstdVelocityLoginPayload.decode(invalid)
        );

        assertEquals("VarInt is too large", exception.getMessage());
    }
}
