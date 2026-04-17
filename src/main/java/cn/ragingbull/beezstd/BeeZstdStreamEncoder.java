package cn.ragingbull.beezstd;

import com.github.luben.zstd.EndDirective;
import com.github.luben.zstd.ZstdCompressCtx;
import com.github.luben.zstd.ZstdDirectBufferCompressingStream;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import io.netty.util.concurrent.ScheduledFuture;
import java.nio.ByteBuffer;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.Connection;

public final class BeeZstdStreamEncoder extends MessageToByteEncoder<ByteBuf> {
	private static final int OUTPUT_BUFFER_SIZE = ZstdDirectBufferCompressingStream.recommendedOutputBufferSize();

	private final Connection connection;
	private final int flushIntervalMillis;
	private final ZstdCompressCtx compressCtx;
	private final ByteBuffer outputBuffer = ByteBuffer.allocateDirect(OUTPUT_BUFFER_SIZE);
	private ScheduledFuture<?> scheduledFlush;

	public BeeZstdStreamEncoder(int level) {
		this(null, level, 0);
	}

	public BeeZstdStreamEncoder(Connection connection, int level) {
		this(connection, level, 0);
	}

	public BeeZstdStreamEncoder(Connection connection, int level, int flushIntervalMillis) {
		this.connection = connection;
		this.flushIntervalMillis = flushIntervalMillis;
		this.compressCtx = new ZstdCompressCtx()
			.setLevel(level)
			.setChecksum(false)
			.setContentSize(false)
			.setDictID(false);
	}

	@Override
	protected void encode(ChannelHandlerContext context, ByteBuf message, ByteBuf out) {
		BeeZstdState.Stats stats = BeeZstdState.getStats(connection);
		int uncompressedBytes = message.readableBytes();
		ByteBuffer input = beezstd$toFramedInputBuffer(message);
		int compressedBefore = out.writerIndex();
		beezstd$compressInto(out, input, flushIntervalMillis == 0 ? EndDirective.FLUSH : EndDirective.CONTINUE);
		stats.addOutbound(uncompressedBytes, out.writerIndex() - compressedBefore);
		if (flushIntervalMillis > 0) {
			beezstd$scheduleFlush(context, stats);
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
			beezstd$compressInto(flushed, ByteBuffer.allocateDirect(0), EndDirective.FLUSH);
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

	private void beezstd$compressInto(ByteBuf out, ByteBuffer input, EndDirective directive) {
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

	private void beezstd$scheduleFlush(ChannelHandlerContext context, BeeZstdState.Stats stats) {
		if (scheduledFlush != null && !scheduledFlush.isDone()) {
			return;
		}
		scheduledFlush = context.executor().schedule(() -> beezstd$flushPending(context, stats), flushIntervalMillis, TimeUnit.MILLISECONDS);
	}

	private void beezstd$flushPending(ChannelHandlerContext context, BeeZstdState.Stats stats) {
		scheduledFlush = null;
		ByteBuf flushed = context.alloc().buffer();
		try {
			beezstd$compressInto(flushed, ByteBuffer.allocateDirect(0), EndDirective.FLUSH);
			if (flushed.isReadable()) {
				stats.addOutbound(0, flushed.readableBytes());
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

	private static ByteBuffer beezstd$toFramedInputBuffer(ByteBuf message) {
		int payloadLength = message.readableBytes();
		int headerLength = beezstd$varIntSize(payloadLength);
		ByteBuffer framed = ByteBuffer.allocateDirect(headerLength + payloadLength);
		beezstd$writeVarInt(framed, payloadLength);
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

	private static int beezstd$varIntSize(int value) {
		int size = 1;
		while ((value & ~0x7F) != 0) {
			value >>>= 7;
			size++;
		}
		return size;
	}

	private static void beezstd$writeVarInt(ByteBuffer buffer, int value) {
		while ((value & ~0x7F) != 0) {
			buffer.put((byte) ((value & 0x7F) | 0x80));
			value >>>= 7;
		}
		buffer.put((byte) value);
	}
}
