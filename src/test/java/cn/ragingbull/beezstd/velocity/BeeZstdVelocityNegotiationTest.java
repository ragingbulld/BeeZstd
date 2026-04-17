package cn.ragingbull.beezstd.velocity;

import com.velocitypowered.api.event.connection.PreLoginEvent;
import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.LoginPhaseConnection;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeeZstdVelocityNegotiationTest {

    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger(BeeZstdVelocityNegotiationTest.class);

    private interface FrontendAware {
        Object getConnection();
    }

    private interface ChannelAware {
        EmbeddedChannel getChannel();
    }

    @Test
    void enablesWhenClientConfirmsMatchingProtocol() {
        Object connection = new Object();
        BeeZstdVelocityState.disable(connection, "stale");

        BeeZstdVelocityNegotiation.handleResponse(new PreLoginEvent(inboundConnection(), "player"), connection, BeeZstdVelocityState.PROTOCOL_VERSION, true, LOGGER);

        assertTrue(BeeZstdVelocityState.isEnabled(connection));
        assertEquals(BeeZstdVelocityConfig.getCompressionLevel(), BeeZstdVelocityState.getCompressionLevel(connection));
        assertEquals(BeeZstdVelocityConfig.getFlushIntervalMillis(), BeeZstdVelocityState.getFlushIntervalMillis(connection));
        assertNull(BeeZstdVelocityState.getFallbackReason(connection));
    }

    @Test
    void fallsBackWhenProtocolMismatches() {
        Object connection = new Object();
        BeeZstdVelocityState.clear(connection);

        BeeZstdVelocityNegotiation.handleResponse(new PreLoginEvent(inboundConnection(), "player"), connection, BeeZstdVelocityState.PROTOCOL_VERSION + 1, true, LOGGER);

        assertFalse(BeeZstdVelocityState.isEnabled(connection));
        assertEquals("protocol mismatch", BeeZstdVelocityState.getFallbackReason(connection));
        assertEquals(BeeZstdVelocityState.DEFAULT_COMPRESSION_LEVEL, BeeZstdVelocityState.getCompressionLevel(connection));
        assertEquals(BeeZstdVelocityState.DEFAULT_FLUSH_INTERVAL_MILLIS, BeeZstdVelocityState.getFlushIntervalMillis(connection));
    }

    @Test
    void beginFallsBackWhenLoginPhaseUnavailable() {
        InboundConnection connection = inboundConnection();
        PreLoginEvent event = new PreLoginEvent(connection, "player");

        BeeZstdVelocityNegotiation.begin(event, LoggerFactory.getLogger(BeeZstdVelocityNegotiationTest.class));

        assertFalse(BeeZstdVelocityState.isEnabled(connection));
        assertEquals("login phase unavailable", BeeZstdVelocityState.getFallbackReason(connection));
    }

    @Test
    void beginFallsBackOnEmptyResponse() throws Exception {
        LoginPhaseConnection connection = loginPhaseConnection((channel, payload, consumer) -> consumer.getClass().getMethod("onMessageResponse", byte[].class).invoke(consumer, new byte[0]));
        PreLoginEvent event = new PreLoginEvent(connection, "player");

        BeeZstdVelocityNegotiation.begin(event, LoggerFactory.getLogger(BeeZstdVelocityNegotiationTest.class));

        assertFalse(BeeZstdVelocityState.isEnabled(connection));
        assertEquals("empty response", BeeZstdVelocityState.getFallbackReason(connection));
    }

    @Test
    void beginFallsBackOnInvalidVarIntResponse() throws Exception {
        byte[] invalid = new byte[]{(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, 0x01};
        LoginPhaseConnection connection = loginPhaseConnection((channel, payload, consumer) -> consumer.getClass().getMethod("onMessageResponse", byte[].class).invoke(consumer, invalid));
        PreLoginEvent event = new PreLoginEvent(connection, "player");

        BeeZstdVelocityNegotiation.begin(event, LoggerFactory.getLogger(BeeZstdVelocityNegotiationTest.class));

        assertFalse(BeeZstdVelocityState.isEnabled(connection));
        assertEquals("negotiation exception", BeeZstdVelocityState.getFallbackReason(connection));
    }

    @Test
    void handleResponseDeniesLoginWhenClientModIsRequired() throws Exception {
        java.lang.reflect.Field field = BeeZstdVelocityConfig.class.getDeclaredField("forceClientMod");
        field.setAccessible(true);
        boolean original = field.getBoolean(null);
        try {
            field.setBoolean(null, true);
            PreLoginEvent event = new PreLoginEvent(inboundConnection(), "player");

            BeeZstdVelocityNegotiation.handleResponse(event, new Object(), BeeZstdVelocityState.PROTOCOL_VERSION, false, LOGGER);

            assertFalse(event.getResult().isAllowed());
            assertTrue(event.getResult().getReasonComponent().isPresent());
        } finally {
            field.setBoolean(null, original);
        }
    }

    @Test
    void beginDeniesLoginWhenClientModIsRequiredAndClientDoesNotRespond() throws Exception {
        java.lang.reflect.Field field = BeeZstdVelocityConfig.class.getDeclaredField("forceClientMod");
        field.setAccessible(true);
        boolean original = field.getBoolean(null);
        try {
            field.setBoolean(null, true);
            LoginPhaseConnection connection = loginPhaseConnection((channel, payload, consumer) -> consumer.getClass().getMethod("onMessageResponse", byte[].class).invoke(consumer, new byte[0]));
            PreLoginEvent event = new PreLoginEvent(connection, "player");

            BeeZstdVelocityNegotiation.begin(event, LOGGER);

            assertFalse(event.getResult().isAllowed());
            assertTrue(event.getResult().getReasonComponent().isPresent());
            assertEquals("empty response", BeeZstdVelocityState.getFallbackReason(connection));
        } finally {
            field.setBoolean(null, original);
        }
    }

    private static InboundConnection inboundConnection() {
        return (InboundConnection) Proxy.newProxyInstance(
                InboundConnection.class.getClassLoader(),
                new Class[]{InboundConnection.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getRemoteAddress")) {
                        return new InetSocketAddress("127.0.0.1", 25565);
                    }
                    if (method.getName().equals("getVirtualHost") || method.getName().equals("getRawVirtualHost")) {
                        return Optional.empty();
                    }
                    return defaultValue(method.getReturnType());
                }
        );
    }

    private static LoginPhaseConnection loginPhaseConnection(LoginPluginMessageHandler handler) {
        EmbeddedChannel channel = new EmbeddedChannel();
        channel.pipeline().addLast("minecraft-decoder", new io.netty.channel.ChannelInboundHandlerAdapter());
        channel.pipeline().addLast("minecraft-encoder", new io.netty.channel.ChannelOutboundHandlerAdapter());
        ChannelAware frontendConnection = (ChannelAware) Proxy.newProxyInstance(
                ChannelAware.class.getClassLoader(),
                new Class[]{ChannelAware.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getChannel")) {
                        return channel;
                    }
                    return defaultValue(method.getReturnType());
                }
        );
        return (LoginPhaseConnection) Proxy.newProxyInstance(
                LoginPhaseConnection.class.getClassLoader(),
                new Class[]{LoginPhaseConnection.class, FrontendAware.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("sendLoginPluginMessage")) {
                        handler.handle(args[0], (byte[]) args[1], args[2]);
                        return null;
                    }
                    if (method.getName().equals("getConnection")) {
                        return frontendConnection;
                    }
                    if (method.getName().equals("getRemoteAddress")) {
                        return new InetSocketAddress("127.0.0.1", 25565);
                    }
                    if (method.getName().equals("getVirtualHost") || method.getName().equals("getRawVirtualHost")) {
                        return Optional.empty();
                    }
                    return defaultValue(method.getReturnType());
                }
        );
    }

    @FunctionalInterface
    private interface LoginPluginMessageHandler {
        void handle(Object channel, byte[] payload, Object consumer) throws Exception;
    }

    private static Object defaultValue(Class<?> returnType) {
        if (returnType == boolean.class) {
            return false;
        }
        if (returnType == byte.class) {
            return (byte) 0;
        }
        if (returnType == short.class) {
            return (short) 0;
        }
        if (returnType == int.class) {
            return 0;
        }
        if (returnType == long.class) {
            return 0L;
        }
        if (returnType == float.class) {
            return 0F;
        }
        if (returnType == double.class) {
            return 0D;
        }
        if (returnType == char.class) {
            return '\0';
        }
        return null;
    }
}
