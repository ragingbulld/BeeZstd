package cn.ragingbull.beezstd.velocity;

import com.github.luben.zstd.Zstd;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.DecoderException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeeZstdVelocityStreamCodecTest {
    @Test
    void immediateFlushRoundTripsSingleFrame() {
        byte[] payload = payload(512);
        EmbeddedChannel outbound = new EmbeddedChannel(new BeeZstdVelocityStreamEncoder(9, 0));
        EmbeddedChannel inbound = new EmbeddedChannel(new BeeZstdVelocityStreamDecoder());

        assertTrue(outbound.writeOutbound(Unpooled.wrappedBuffer(payload)));
        ByteBuf compressed = collectOutbound(outbound);
        assertTrue(compressed.isReadable());
        assertTrue(inbound.writeInbound(compressed.retainedDuplicate()));

        assertDecodedFrame(inbound, payload);
        compressed.release();
        outbound.finishAndReleaseAll();
        inbound.finishAndReleaseAll();
    }

    @Test
    void delayedFlushRoundTripsTwoFramesAfterManualFlush() {
        byte[] first = payload(512);
        byte[] second = payload(768);
        EmbeddedChannel outbound = new EmbeddedChannel(new BeeZstdVelocityStreamEncoder(9, 3));
        EmbeddedChannel inbound = new EmbeddedChannel(new BeeZstdVelocityStreamDecoder());

        assertTrue(outbound.writeOutbound(Unpooled.wrappedBuffer(first)));
        assertTrue(outbound.writeOutbound(Unpooled.wrappedBuffer(second)));

        ByteBuf beforeFlush = collectOutbound(outbound);
        if (beforeFlush.isReadable()) {
            inbound.writeInbound(beforeFlush.retainedDuplicate());
        }
        assertNull(inbound.readInbound());
        beforeFlush.release();

        outbound.advanceTimeBy(3, TimeUnit.MILLISECONDS);
        outbound.runScheduledPendingTasks();
        outbound.runPendingTasks();

        ByteBuf afterFlush = collectOutbound(outbound);
        assertTrue(afterFlush.isReadable());
        assertTrue(inbound.writeInbound(afterFlush.retainedDuplicate()));
        assertDecodedFrame(inbound, first);
        assertDecodedFrame(inbound, second);
        afterFlush.release();
        outbound.finishAndReleaseAll();
        inbound.finishAndReleaseAll();
    }

    @Test
    void handlerRemovedFlushesPendingFrame() {
        byte[] payload = payload(320);
        EmbeddedChannel outbound = new EmbeddedChannel(new BeeZstdVelocityStreamEncoder(9, 3));
        EmbeddedChannel inbound = new EmbeddedChannel(new BeeZstdVelocityStreamDecoder());

        assertTrue(outbound.writeOutbound(Unpooled.wrappedBuffer(payload)));
        ByteBuf beforeFinish = collectOutbound(outbound);
        if (beforeFinish.isReadable()) {
            inbound.writeInbound(beforeFinish.retainedDuplicate());
        }
        assertNull(inbound.readInbound());
        beforeFinish.release();

        outbound.pipeline().remove(BeeZstdVelocityStreamEncoder.class);
        outbound.runPendingTasks();
        ByteBuf flushed = collectOutbound(outbound);
        assertTrue(flushed.isReadable());
        assertTrue(inbound.writeInbound(flushed.retainedDuplicate()));
        assertDecodedFrame(inbound, payload);
        flushed.release();
        inbound.finishAndReleaseAll();
    }

    @Test
    void fragmentedCompressedInputRoundTripsAfterSecondChunk() {
        byte[] payload = payload(640);
        EmbeddedChannel outbound = new EmbeddedChannel(new BeeZstdVelocityStreamEncoder(9, 0));
        EmbeddedChannel inbound = new EmbeddedChannel(new BeeZstdVelocityStreamDecoder());

        assertTrue(outbound.writeOutbound(Unpooled.wrappedBuffer(payload)));
        ByteBuf compressed = collectOutbound(outbound);
        int split = compressed.readableBytes() / 2;
        ByteBuf firstHalf = compressed.copy(0, split);
        ByteBuf secondHalf = compressed.copy(split, compressed.readableBytes() - split);

        inbound.writeInbound(firstHalf);
        assertNull(inbound.readInbound());
        assertTrue(inbound.writeInbound(secondHalf));
        assertDecodedFrame(inbound, payload);
        compressed.release();
        outbound.finishAndReleaseAll();
        inbound.finishAndReleaseAll();
    }

    @Test
    void invalidFrameLengthVarIntThrows() {
        byte[] invalidDecodedStream = new byte[]{(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, 0x01};
        byte[] compressed = Zstd.compress(invalidDecodedStream, 3);
        EmbeddedChannel inbound = new EmbeddedChannel(new BeeZstdVelocityStreamDecoder());

        DecoderException exception = assertThrows(
                DecoderException.class,
                () -> inbound.writeInbound(Unpooled.wrappedBuffer(compressed))
        );

        assertEquals("Frame length VarInt is too large", exception.getCause().getMessage());
    }

    private static ByteBuf collectOutbound(EmbeddedChannel outbound) {
        ByteBuf combined = Unpooled.buffer();
        for (ByteBuf part; (part = outbound.readOutbound()) != null; ) {
            combined.writeBytes(part);
            part.release();
        }
        return combined;
    }

    private static void assertDecodedFrame(EmbeddedChannel inbound, byte[] expected) {
        ByteBuf decoded = inbound.readInbound();
        assertNotNull(decoded);
        byte[] actual = new byte[decoded.readableBytes()];
        decoded.readBytes(actual);
        decoded.release();
        assertArrayEquals(expected, actual);
    }

    private static byte[] payload(int size) {
        byte[] payload = new byte[size];
        for (int i = 0; i < payload.length; i++) {
            payload[i] = (byte) (i * 31);
        }
        return payload;
    }
}
