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
