package cn.ragingbull.beezstd.velocity;

import com.github.luben.zstd.EndDirective;
import com.github.luben.zstd.ZstdCompressCtx;
import com.github.luben.zstd.ZstdDirectBufferCompressingStream;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import io.netty.util.concurrent.ScheduledFuture;

import java.nio.ByteBuffer;
import java.util.concurrent.TimeUnit;

public final class BeeZstdVelocityStreamEncoder extends MessageToByteEncoder<ByteBuf> {
    private static final int OUTPUT_BUFFER_SIZE = ZstdDirectBufferCompressingStream.recommendedOutputBufferSize();
    private static final ByteBuffer EMPTY_BUFFER = ByteBuffer.allocateDirect(0);

    private final int flushIntervalMillis;
    private final ZstdCompressCtx compressCtx;
    private final ByteBuffer outputBuffer = ByteBuffer.allocateDirect(OUTPUT_BUFFER_SIZE);
    private ScheduledFuture<?> scheduledFlush;

    public BeeZstdVelocityStreamEncoder(int level, int flushIntervalMillis) {
        this.flushIntervalMillis = flushIntervalMillis;
        this.compressCtx = new ZstdCompressCtx()
            .setLevel(level)
            .setChecksum(false)
            .setContentSize(false)
            .setDictID(false);
    }

    @Override
    protected void encode(ChannelHandlerContext context, ByteBuf message, ByteBuf out) {
        ByteBuffer input = toFramedInputBuffer(message);
        compressInto(out, input, flushIntervalMillis == 0 ? EndDirective.FLUSH : EndDirective.CONTINUE);
        if (flushIntervalMillis > 0) {
            scheduleFlush(context);
        }
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext context) {
        if (scheduledFlush != null) {
            scheduledFlush.cancel(false);
            scheduledFlush = null;
        }
        ByteBuf flushed = context.alloc().buffer();
        try {
            compressInto(flushed, EMPTY_BUFFER.duplicate(), EndDirective.FLUSH);
            if (flushed.isReadable()) {
                context.write(flushed);
                context.flush();
                flushed = null;
            }
        } finally {
            if (flushed != null) {
                flushed.release();
            }
            compressCtx.close();
        }
    }

    private void compressInto(ByteBuf out, ByteBuffer input, EndDirective directive) {
        boolean finished = false;
        while (!finished) {
            outputBuffer.clear();
            int beforeInput = input.position();
            finished = compressCtx.compressDirectByteBufferStream(outputBuffer, input, directive);
            int produced = outputBuffer.position();
            outputBuffer.flip();
            if (produced > 0) {
                out.writeBytes(outputBuffer);
            }
            if (input.position() == beforeInput && produced == 0) {
                break;
            }
        }
    }

    private void scheduleFlush(ChannelHandlerContext context) {
        if (scheduledFlush != null && !scheduledFlush.isDone()) {
            return;
        }
        scheduledFlush = context.executor().schedule(() -> flushPending(context), flushIntervalMillis, TimeUnit.MILLISECONDS);
    }

    private void flushPending(ChannelHandlerContext context) {
        scheduledFlush = null;
        ByteBuf flushed = context.alloc().buffer();
        try {
            compressInto(flushed, EMPTY_BUFFER.duplicate(), EndDirective.FLUSH);
            if (flushed.isReadable()) {
                context.writeAndFlush(flushed);
                flushed = null;
            } else {
                context.flush();
            }
        } finally {
            if (flushed != null) {
                flushed.release();
            }
        }
    }

    private static ByteBuffer toFramedInputBuffer(ByteBuf message) {
        int payloadLength = message.readableBytes();
        int headerLength = varIntSize(payloadLength);
        ByteBuffer framed = ByteBuffer.allocateDirect(headerLength + payloadLength);
        writeVarInt(framed, payloadLength);
        if (message.nioBufferCount() == 1) {
            ByteBuffer buffer = message.nioBuffer(message.readerIndex(), payloadLength);
            framed.put(buffer.duplicate());
        } else {
            byte[] bytes = new byte[payloadLength];
            message.getBytes(message.readerIndex(), bytes);
            framed.put(bytes);
        }
        framed.flip();
        return framed;
    }

    private static int varIntSize(int value) {
        int size = 1;
        while ((value & ~0x7F) != 0) {
            value >>>= 7;
            size++;
        }
        return size;
    }

    private static void writeVarInt(ByteBuffer buffer, int value) {
        while ((value & ~0x7F) != 0) {
            buffer.put((byte) ((value & 0x7F) | 0x80));
            value >>>= 7;
        }
        buffer.put((byte) value);
    }
}
