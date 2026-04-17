package cn.ragingbull.beezstd.velocity;

import com.velocitypowered.api.proxy.InboundConnection;
import io.netty.channel.Channel;
import io.netty.channel.ChannelPipeline;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public final class BeeZstdVelocityPipelineBridge {

    private BeeZstdVelocityPipelineBridge() {
    }

    public static ChannelPipeline getPipeline(InboundConnection connection) {
        try {
            Object frontendConnection = beezstd$invoke(connection, "getConnection");
            if (frontendConnection == null) {
                frontendConnection = beezstd$invoke(connection, "delegatedConnection");
            }
            if (frontendConnection == null) {
                throw new NoSuchMethodException("Missing getConnection/delegatedConnection on " + connection.getClass().getName());
            }
            Object channel = beezstd$invoke(frontendConnection, "getChannel");
            return ((Channel) channel).pipeline();
        } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException | ClassCastException exception) {
            throw new IllegalStateException("Unable to access Velocity frontend pipeline", exception);
        }
    }

    private static Object beezstd$invoke(Object target, String methodName) throws IllegalAccessException, InvocationTargetException {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Method method = type.getDeclaredMethod(methodName);
                method.setAccessible(true);
                return method.invoke(target);
            } catch (NoSuchMethodException ignored) {
                type = type.getSuperclass();
            }
        }
        return null;
    }
}
