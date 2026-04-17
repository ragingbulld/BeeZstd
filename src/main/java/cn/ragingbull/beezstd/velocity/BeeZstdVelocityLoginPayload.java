package cn.ragingbull.beezstd.velocity;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public record BeeZstdVelocityLoginPayload(
        int protocolVersion,
        int streamThreshold,
        int compressionLevel,
        int flushIntervalMillis
) {

    public BeeZstdVelocityLoginPayload {
        if (compressionLevel < 1 || compressionLevel > 22) {
            throw new IllegalArgumentException("compressionLevel must be between 1 and 22");
        }
        if (flushIntervalMillis < 0) {
            throw new IllegalArgumentException("flushIntervalMillis must be greater than or equal to 0");
        }
    }

    public byte[] encode() {
        ByteBuf buffer = Unpooled.buffer();
        try {
            writeVarInt(buffer, protocolVersion);
            writeVarInt(buffer, streamThreshold);
            writeVarInt(buffer, compressionLevel);
            writeVarInt(buffer, flushIntervalMillis);

            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.getBytes(0, bytes);
            return bytes;
        } finally {
            buffer.release();
        }
    }

    public static BeeZstdVelocityLoginPayload decode(byte[] bytes) {
        ByteBuf buffer = Unpooled.wrappedBuffer(bytes);
        try {
            return new BeeZstdVelocityLoginPayload(
                    readVarInt(buffer),
                    readVarInt(buffer),
                    readVarInt(buffer),
                    readVarInt(buffer)
            );
        } finally {
            buffer.release();
        }
    }

    private static void writeVarInt(ByteBuf buffer, int value) {
        while ((value & ~0x7F) != 0) {
            buffer.writeByte((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        buffer.writeByte(value);
    }

    private static int readVarInt(ByteBuf buffer) {
        int value = 0;
        int position = 0;

        while (true) {
            if (position >= 5) {
                throw new IllegalArgumentException("VarInt is too large");
            }

            int currentByte = buffer.readByte();
            value |= (currentByte & 0x7F) << (position * 7);

            if ((currentByte & 0x80) == 0) {
                return value;
            }

            position++;
        }
    }
}
