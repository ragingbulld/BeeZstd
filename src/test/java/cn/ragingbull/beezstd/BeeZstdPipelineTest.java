package cn.ragingbull.beezstd;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Varint21FrameDecoder;
import net.minecraft.network.Varint21LengthFieldPrepender;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeeZstdPipelineTest {
	@Test
	void beezstdRoundTripsMinecraftFrames() {
		byte[] payload = beezstd$payload();
		ByteBuf framedCompressed = beezstd$encode(payload);
		EmbeddedChannel inbound = new EmbeddedChannel(
			new Varint21FrameDecoder(null),
			new BeeZstdStreamDecoder()
		);
		assertTrue(inbound.writeInbound(framedCompressed.retainedDuplicate()));
		beezstd$assertDecodedPayload(inbound, payload);
		framedCompressed.release();
		inbound.finishAndReleaseAll();
	}

	@Test
	void beezstdDecodesFragmentedInput() {
		byte[] payload = beezstd$payload();
		ByteBuf framedCompressed = beezstd$encode(payload);
		EmbeddedChannel inbound = new EmbeddedChannel(
			new Varint21FrameDecoder(null),
			new BeeZstdStreamDecoder()
		);
		while (framedCompressed.isReadable()) {
			int chunkSize = Math.min(17, framedCompressed.readableBytes());
			ByteBuf chunk = framedCompressed.readRetainedSlice(chunkSize);
			inbound.writeInbound(chunk);
		}
		beezstd$assertDecodedPayload(inbound, payload);
		framedCompressed.release();
		inbound.finishAndReleaseAll();
	}

	@Test
	void beezstdInstallsAndRemovesHandlersCleanly() {
		EmbeddedChannel channel = new EmbeddedChannel(
			new Varint21FrameDecoder(null),
			new BeeZstdStreamDecoder(),
			new Varint21LengthFieldPrepender(),
			new BeeZstdStreamEncoder(null, BeeZstdState.COMPRESSION_LEVEL, 0)
		);
		assertNotNull(channel.pipeline().get(BeeZstdStreamDecoder.class));
		assertNotNull(channel.pipeline().get(BeeZstdStreamEncoder.class));
		channel.pipeline().replace(BeeZstdStreamDecoder.class, "splitter", new Varint21FrameDecoder(null));
		channel.pipeline().replace(BeeZstdStreamEncoder.class, "prepender", new Varint21LengthFieldPrepender());
		assertNull(channel.pipeline().get(BeeZstdStreamDecoder.class));
		assertNull(channel.pipeline().get(BeeZstdStreamEncoder.class));
		channel.finishAndReleaseAll();
	}

	private static byte[] beezstd$payload() {
		byte[] payload = new byte[4096];
		for (int i = 0; i < payload.length; i++) {
			payload[i] = (byte) (i * 31);
		}
		return payload;
	}

	private static ByteBuf beezstd$encode(byte[] payload) {
		EmbeddedChannel outbound = new EmbeddedChannel(
			new Varint21LengthFieldPrepender(),
			new BeeZstdStreamEncoder(null, BeeZstdState.COMPRESSION_LEVEL, 0)
		);
		ByteBuf source = Unpooled.wrappedBuffer(payload);
		assertTrue(outbound.writeOutbound(source.retainedDuplicate()));
		ByteBuf framedCompressed = outbound.readOutbound();
		assertNotNull(framedCompressed);
		outbound.finishAndReleaseAll();
		source.release();
		return framedCompressed;
	}

	private static void beezstd$assertDecodedPayload(EmbeddedChannel inbound, byte[] expected) {
		ByteBuf decoded = inbound.readInbound();
		assertNotNull(decoded);
		byte[] actual = new byte[decoded.readableBytes()];
		decoded.readBytes(actual);
		decoded.release();
		assertArrayEquals(expected, actual);
	}
}
