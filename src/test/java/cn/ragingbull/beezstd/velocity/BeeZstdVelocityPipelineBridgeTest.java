package cn.ragingbull.beezstd.velocity;

import com.velocitypowered.api.proxy.InboundConnection;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertSame;

class BeeZstdVelocityPipelineBridgeTest {

    private interface DelegatedConnectionAware {
        Object delegatedConnection();
    }

    private interface ChannelAware {
        EmbeddedChannel getChannel();
    }

    @Test
    void getPipelineSupportsDelegatedConnectionFallback() {
        EmbeddedChannel channel = new EmbeddedChannel();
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
        InboundConnection connection = (InboundConnection) Proxy.newProxyInstance(
                InboundConnection.class.getClassLoader(),
                new Class[]{InboundConnection.class, DelegatedConnectionAware.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("delegatedConnection")) {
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

        assertSame(channel.pipeline(), BeeZstdVelocityPipelineBridge.getPipeline(connection));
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
