package cn.ragingbull.beezstd.velocity;

import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.event.ResultedEvent;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.connection.PreLoginEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.LoginPhaseConnection;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.messages.ChannelIdentifier;
import com.velocitypowered.api.proxy.messages.ChannelRegistrar;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeeZstdVelocityPluginTest {

    private interface FrontendAware {
        Object getConnection();
    }

    private interface ChannelAware {
        EmbeddedChannel getChannel();
    }

    @Test
    void pluginAnnotationIdShouldBeBeezstdvelocity() {
        Plugin plugin = BeeZstdVelocityPlugin.class.getAnnotation(Plugin.class);

        assertNotNull(plugin);
        assertEquals("beezstdvelocity", plugin.id());
    }

    @Test
    void commandPermissionShouldBeBeezstdAdmin() {
        assertEquals("beezstd.admin", BeeZstdVelocityCommand.PERMISSION);
    }

    @Test
    void constructorShouldStoreProxyServerAndReturnSameInstance() {
        ProxyServer proxyServer = (ProxyServer) Proxy.newProxyInstance(
                ProxyServer.class.getClassLoader(),
                new Class[]{ProxyServer.class},
                (proxy, method, args) -> defaultValue(method.getReturnType())
        );
        Logger logger = (Logger) Proxy.newProxyInstance(
                Logger.class.getClassLoader(),
                new Class[]{Logger.class},
                (proxy, method, args) -> defaultValue(method.getReturnType())
        );

        BeeZstdVelocityPlugin plugin = new BeeZstdVelocityPlugin(proxyServer, logger, java.nio.file.Path.of("."));

        assertSame(proxyServer, plugin.getProxyServer());
    }

    @Test
    void onProxyInitializeShouldRegisterChannelAndLogInitializationOnce() throws Exception {
        List<ChannelIdentifier> registeredChannels = new ArrayList<>();
        ChannelRegistrar channelRegistrar = (ChannelRegistrar) Proxy.newProxyInstance(
                ChannelRegistrar.class.getClassLoader(),
                new Class[]{ChannelRegistrar.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("register") && args != null && args.length == 1 && args[0] instanceof ChannelIdentifier[] identifiers) {
                        registeredChannels.addAll(List.of(identifiers));
                    }
                    return defaultValue(method.getReturnType());
                }
        );
        List<String> registeredCommandAliases = new ArrayList<>();
        CommandManager commandManager = (CommandManager) Proxy.newProxyInstance(
                CommandManager.class.getClassLoader(),
                new Class[]{CommandManager.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("metaBuilder")) {
                        registeredCommandAliases.add((String) args[0]);
                        return Proxy.newProxyInstance(
                                CommandMeta.Builder.class.getClassLoader(),
                                new Class[]{CommandMeta.Builder.class},
                                (builderProxy, builderMethod, builderArgs) -> {
                                    if (builderMethod.getName().equals("plugin")) {
                                        return builderProxy;
                                    }
                                    if (builderMethod.getName().equals("build")) {
                                        return Proxy.newProxyInstance(
                                                CommandMeta.class.getClassLoader(),
                                                new Class[]{CommandMeta.class},
                                                (metaProxy, metaMethod, metaArgs) -> defaultValue(metaMethod.getReturnType())
                                        );
                                    }
                                    return builderProxy;
                                }
                        );
                    }
                    return defaultValue(method.getReturnType());
                }
        );
        ProxyServer proxyServer = (ProxyServer) Proxy.newProxyInstance(
                ProxyServer.class.getClassLoader(),
                new Class[]{ProxyServer.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getChannelRegistrar")) {
                        return channelRegistrar;
                    }
                    if (method.getName().equals("getCommandManager")) {
                        return commandManager;
                    }
                    return defaultValue(method.getReturnType());
                }
        );
        List<String> infoMessages = new ArrayList<>();
        Logger logger = (Logger) Proxy.newProxyInstance(
                Logger.class.getClassLoader(),
                new Class[]{Logger.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("info") && args != null && args.length == 1 && args[0] instanceof String message) {
                        infoMessages.add(message);
                    }
                    return defaultValue(method.getReturnType());
                }
        );
        Path dataDirectory = Files.createTempDirectory("beezstdvelocity-plugin-test");
        BeeZstdVelocityPlugin plugin = new BeeZstdVelocityPlugin(proxyServer, logger, dataDirectory);

        plugin.onProxyInitialize((ProxyInitializeEvent) null);

        assertEquals(List.of(BeeZstdVelocityChannels.LOGIN_QUERY_CHANNEL), registeredChannels);
        assertEquals(List.of("beezstd"), registeredCommandAliases);
        assertEquals(1, infoMessages.size());
        assertEquals("BeeZstdVelocity initialized", infoMessages.get(0));
    }

    @Test
    void onLoginShouldDenyWhenRequiredClientModDenialWasRecorded() {
        BeeZstdVelocityState.markRequiredClientModDenied("player", "该代理要求安装 BeeZstd 客户端模组。");
        Player player = (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class[]{Player.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getUsername")) {
                        return "player";
                    }
                    return defaultValue(method.getReturnType());
                }
        );
        LoginEvent event = new LoginEvent(player);
        ProxyServer proxyServer = (ProxyServer) Proxy.newProxyInstance(
                ProxyServer.class.getClassLoader(),
                new Class[]{ProxyServer.class},
                (proxy, method, args) -> defaultValue(method.getReturnType())
        );
        Logger logger = (Logger) Proxy.newProxyInstance(
                Logger.class.getClassLoader(),
                new Class[]{Logger.class},
                (proxy, method, args) -> defaultValue(method.getReturnType())
        );
        BeeZstdVelocityPlugin plugin = new BeeZstdVelocityPlugin(proxyServer, logger, java.nio.file.Path.of("."));

        plugin.onLogin(event);

        assertFalse(event.getResult().isAllowed());
        assertEquals(ResultedEvent.ComponentResult.denied(net.kyori.adventure.text.Component.text("该代理要求安装 BeeZstd 客户端模组。")).getReasonComponent(), event.getResult().getReasonComponent());
        assertNull(BeeZstdVelocityState.consumeRequiredClientModDenied("player"));
    }

    @Test
    void onPreLoginShouldStartNegotiation() {
        List<ChannelIdentifier> channelIdentifiers = new ArrayList<>();
        List<byte[]> sentPayloads = new ArrayList<>();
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
        LoginPhaseConnection connection = (LoginPhaseConnection) Proxy.newProxyInstance(
                LoginPhaseConnection.class.getClassLoader(),
                new Class[]{LoginPhaseConnection.class, FrontendAware.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("sendLoginPluginMessage")) {
                        channelIdentifiers.add((ChannelIdentifier) args[0]);
                        sentPayloads.add((byte[]) args[1]);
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
        PreLoginEvent event = new PreLoginEvent((InboundConnection) connection, "player");
        ProxyServer proxyServer = (ProxyServer) Proxy.newProxyInstance(
                ProxyServer.class.getClassLoader(),
                new Class[]{ProxyServer.class},
                (proxy, method, args) -> defaultValue(method.getReturnType())
        );
        Logger logger = (Logger) Proxy.newProxyInstance(
                Logger.class.getClassLoader(),
                new Class[]{Logger.class},
                (proxy, method, args) -> defaultValue(method.getReturnType())
        );
        BeeZstdVelocityPlugin plugin = new BeeZstdVelocityPlugin(proxyServer, logger, java.nio.file.Path.of("."));

        plugin.onPreLogin(event);

        assertEquals(List.of(BeeZstdVelocityChannels.LOGIN_QUERY_CHANNEL), channelIdentifiers);
        assertEquals(1, sentPayloads.size());
        assertTrue(sentPayloads.get(0).length > 0);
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
