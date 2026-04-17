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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeeZstdStreamEncoderTest {
	@Test
	void immediateFlushModeProducesOutputImmediately() {
		byte[] payload = beezstd$payload(512);
		EmbeddedChannel outbound = new EmbeddedChannel(
			new Varint21LengthFieldPrepender(),
			new BeeZstdStreamEncoder(null, 3, 0)
		);

		assertTrue(outbound.writeOutbound(Unpooled.wrappedBuffer(payload)));
		ByteBuf compressed = outbound.readOutbound();
		assertNotNull(compressed);
		byte[] decoded = beezstd$decodeSingleFrame(compressed.retainedDuplicate());
		assertArrayEquals(payload, decoded);
		compressed.release();
		outbound.finishAndReleaseAll();
	}

	@Test
	void delayedFlushModeRoundTripsMultipleFramesAfterScheduledFlush() {
		byte[] first = beezstd$payload(700);
		byte[] second = beezstd$payload(900);
		EmbeddedChannel outbound = new EmbeddedChannel(
			new Varint21LengthFieldPrepender(),
			new BeeZstdStreamEncoder(null, 3, 3)
		);

		outbound.writeOutbound(Unpooled.wrappedBuffer(first));
		outbound.writeOutbound(Unpooled.wrappedBuffer(second));
		ByteBuf beforeFlush = beezstd$collectOutbound(outbound);
		EmbeddedChannel inbound = new EmbeddedChannel(new Varint21FrameDecoder(null), new BeeZstdStreamDecoder());
		if (beforeFlush.isReadable()) {
			inbound.writeInbound(beforeFlush.retainedDuplicate());
		}
		assertNull(inbound.readInbound());
		beforeFlush.release();

		outbound.advanceTimeBy(3, TimeUnit.MILLISECONDS);
		outbound.runScheduledPendingTasks();
		outbound.runPendingTasks();

		ByteBuf afterFlush = beezstd$collectOutbound(outbound);
		assertTrue(afterFlush.isReadable());
		assertTrue(inbound.writeInbound(afterFlush.retainedDuplicate()));
		beezstd$assertDecodedFrame(inbound, first);
		beezstd$assertDecodedFrame(inbound, second);
		afterFlush.release();
		outbound.finishAndReleaseAll();
		inbound.finishAndReleaseAll();
	}

	private static ByteBuf beezstd$collectOutbound(EmbeddedChannel outbound) {
		ByteBuf combined = Unpooled.buffer();
		for (ByteBuf part; (part = outbound.readOutbound()) != null; ) {
			combined.writeBytes(part);
			part.release();
		}
		return combined;
	}

	private static byte[] beezstd$decodeSingleFrame(ByteBuf compressed) {
		EmbeddedChannel inbound = new EmbeddedChannel(new Varint21FrameDecoder(null), new BeeZstdStreamDecoder());
		assertTrue(inbound.writeInbound(compressed));
		ByteBuf decoded = inbound.readInbound();
		assertNotNull(decoded);
		byte[] payload = new byte[decoded.readableBytes()];
		decoded.readBytes(payload);
		decoded.release();
		inbound.finishAndReleaseAll();
		return payload;
	}

	private static void beezstd$assertDecodedFrame(EmbeddedChannel inbound, byte[] expected) {
		ByteBuf decoded = inbound.readInbound();
		assertNotNull(decoded);
		byte[] actual = new byte[decoded.readableBytes()];
		decoded.readBytes(actual);
		decoded.release();
		assertArrayEquals(expected, actual);
	}

	private static byte[] beezstd$payload(int size) {
		byte[] payload = new byte[size];
		for (int i = 0; i < payload.length; i++) {
			payload[i] = (byte) (i * 17);
		}
		return payload;
	}
}
