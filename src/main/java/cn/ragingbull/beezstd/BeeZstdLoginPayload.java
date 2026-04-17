package cn.ragingbull.beezstd;

import net.minecraft.network.FriendlyByteBuf;

public record BeeZstdLoginPayload(int protocolVersion, int streamThreshold, int compressionLevel, int flushIntervalMillis) {
	public BeeZstdLoginPayload {
		if (!BeeZstdState.isValidCompressionLevel(compressionLevel)) {
			throw new IllegalArgumentException("Invalid compression level: " + compressionLevel);
		}
		if (!BeeZstdState.isValidFlushIntervalMillis(flushIntervalMillis)) {
			throw new IllegalArgumentException("Invalid flush interval millis: " + flushIntervalMillis);
		}
	}

	public void write(FriendlyByteBuf buf) {
		buf.writeVarInt(protocolVersion);
		buf.writeVarInt(streamThreshold);
		buf.writeVarInt(compressionLevel);
		buf.writeVarInt(flushIntervalMillis);
	}

	public static BeeZstdLoginPayload read(FriendlyByteBuf buf) {
		return new BeeZstdLoginPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
	}
}
