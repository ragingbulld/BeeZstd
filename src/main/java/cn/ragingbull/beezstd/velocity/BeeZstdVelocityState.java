package cn.ragingbull.beezstd.velocity;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class BeeZstdVelocityState {

    public static final int PROTOCOL_VERSION = 1;
    public static final int STREAM_THRESHOLD = 1_048_576;
    public static final int DEFAULT_COMPRESSION_LEVEL = 9;
    public static final int DEFAULT_FLUSH_INTERVAL_MILLIS = 3;

    private static final Map<Object, Entry> ENTRIES = new ConcurrentHashMap<>();
    private static final Map<String, String> REQUIRED_CLIENT_MOD_DENIALS = new ConcurrentHashMap<>();

    private BeeZstdVelocityState() {
    }

    public static void enable(Object connection, int compressionLevel, int flushIntervalMillis) {
        if (compressionLevel < 1 || compressionLevel > 22) {
            throw new IllegalArgumentException("Invalid compression level: " + compressionLevel);
        }
        if (flushIntervalMillis < 0) {
            throw new IllegalArgumentException("Invalid flush interval millis: " + flushIntervalMillis);
        }
        ENTRIES.put(connection, new Entry(true, compressionLevel, flushIntervalMillis, null));
    }

    public static void disable(Object connection, String fallbackReason) {
        ENTRIES.put(connection, new Entry(false, DEFAULT_COMPRESSION_LEVEL, DEFAULT_FLUSH_INTERVAL_MILLIS, fallbackReason));
    }

    public static boolean isEnabled(Object connection) {
        return ENTRIES.getOrDefault(connection, Entry.disabled()).enabled();
    }

    public static int getCompressionLevel(Object connection) {
        return ENTRIES.getOrDefault(connection, Entry.disabled()).compressionLevel();
    }

    public static int getFlushIntervalMillis(Object connection) {
        return ENTRIES.getOrDefault(connection, Entry.disabled()).flushIntervalMillis();
    }

    public static String getFallbackReason(Object connection) {
        return ENTRIES.getOrDefault(connection, Entry.disabled()).fallbackReason();
    }

    public static void clear(Object connection) {
        ENTRIES.remove(connection);
    }

    public static void markRequiredClientModDenied(String username, String message) {
        REQUIRED_CLIENT_MOD_DENIALS.put(username.toLowerCase(Locale.ROOT), message);
    }

    public static String consumeRequiredClientModDenied(String username) {
        return REQUIRED_CLIENT_MOD_DENIALS.remove(username.toLowerCase(Locale.ROOT));
    }

    public static boolean hasRequiredClientModDenied(String username) {
        return REQUIRED_CLIENT_MOD_DENIALS.containsKey(username.toLowerCase(Locale.ROOT));
    }

    private record Entry(boolean enabled, int compressionLevel, int flushIntervalMillis, String fallbackReason) {
        private static Entry disabled() {
            return new Entry(false, DEFAULT_COMPRESSION_LEVEL, DEFAULT_FLUSH_INTERVAL_MILLIS, null);
        }
    }
}
