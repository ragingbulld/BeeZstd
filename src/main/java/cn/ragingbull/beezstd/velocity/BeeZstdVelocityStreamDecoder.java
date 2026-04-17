package cn.ragingbull.beezstd.velocity;

import com.github.luben.zstd.ZstdDecompressCtx;
import com.github.luben.zstd.ZstdDirectBufferDecompressingStream;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageDecoder;

import java.nio.ByteBuffer;
import java.util.List;

public final class BeeZstdVelocityStreamDecoder extends ByteToMessageDecoder {
    private static final int OUTPUT_BUFFER_SIZE = ZstdDirectBufferDecompressingStream.recommendedTargetBufferSize();

    private final ZstdDecompressCtx decompressCtx = new ZstdDecompressCtx();
    private final ByteBuffer outputBuffer = ByteBuffer.allocateDirect(OUTPUT_BUFFER_SIZE);
    private ByteBuf pendingDecompressed;

    @Override
    protected void decode(ChannelHandlerContext context, ByteBuf in, List<Object> out) {
        if (!in.isReadable()) {
            return;
        }

        ByteBuffer input = toInputBuffer(in);
        int consumedTotal = 0;
        ByteBuf decodedStream = pendingDecompressed;
        if (decodedStream == null) {
            decodedStream = context.alloc().buffer();
        }

        while (input.hasRemaining()) {
            outputBuffer.clear();
            int beforeInput = input.position();
            boolean finished = decompressCtx.decompressDirectByteBufferStream(outputBuffer, input);
            int consumed = input.position() - beforeInput;
            consumedTotal += consumed;
            int produced = outputBuffer.position();
            outputBuffer.flip();
            if (produced > 0) {
                decodedStream.writeBytes(outputBuffer);
            }
            if (consumed == 0 && produced == 0) {
                break;
            }
            if (finished && !input.hasRemaining()) {
                break;
            }
        }

        drainFrames(context, decodedStream, out);
        if (decodedStream.isReadable()) {
            pendingDecompressed = decodedStream;
        } else {
            pendingDecompressed = null;
            decodedStream.release();
        }

        if (consumedTotal > 0) {
            in.skipBytes(consumedTotal);
        }
    }

    @Override
    protected void handlerRemoved0(ChannelHandlerContext context) {
        if (pendingDecompressed != null) {
            pendingDecompressed.release();
            pendingDecompressed = null;
        }
        decompressCtx.close();
    }

    private static void drainFrames(ChannelHandlerContext context, ByteBuf decodedStream, List<Object> out) {
        while (decodedStream.isReadable()) {
            decodedStream.markReaderIndex();
            int frameLength = readVarInt(decodedStream);
            if (frameLength == -1) {
                decodedStream.resetReaderIndex();
                return;
            }
            if (decodedStream.readableBytes() < frameLength) {
                decodedStream.resetReaderIndex();
                return;
            }
            ByteBuf frame = context.alloc().buffer(frameLength);
            frame.writeBytes(decodedStream, frameLength);
            out.add(frame);
        }
    }

    private static int readVarInt(ByteBuf buf) {
        int value = 0;
        int position = 0;
        while (position < 5) {
            if (!buf.isReadable()) {
                return -1;
            }
            byte current = buf.readByte();
            value |= (current & 0x7F) << (position * 7);
            if ((current & 0x80) == 0) {
                return value;
            }
            position++;
        }
        throw new IllegalStateException("Frame length VarInt is too large");
    }

    private static ByteBuffer toInputBuffer(ByteBuf in) {
        if (in.nioBufferCount() == 1) {
            ByteBuffer buffer = in.nioBuffer(in.readerIndex(), in.readableBytes());
            if (buffer.isDirect()) {
                return buffer;
            }
        }
        ByteBuffer copy = ByteBuffer.allocateDirect(in.readableBytes());
        in.getBytes(in.readerIndex(), copy);
        copy.flip();
        return copy;
    }
}
