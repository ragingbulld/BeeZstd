package cn.ragingbull.beezstd.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.connection.PreLoginEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.ResultedEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import java.nio.file.Path;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;

@Plugin(id = "beezstdvelocity", name = "BeeZstdVelocity", version = "1.0.0")
public final class BeeZstdVelocityPlugin {

    private final ProxyServer proxyServer;
    private final Logger logger;
    private final Path dataDirectory;

    @Inject
    public BeeZstdVelocityPlugin(ProxyServer proxyServer, Logger logger, @DataDirectory Path dataDirectory) {
        this.proxyServer = proxyServer;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        BeeZstdVelocityConfig.init(dataDirectory, logger);
        proxyServer.getChannelRegistrar().register(BeeZstdVelocityChannels.LOGIN_QUERY_CHANNEL);
        proxyServer.getCommandManager().register(
                proxyServer.getCommandManager().metaBuilder("beezstd").plugin(this).build(),
                new BeeZstdVelocityCommand(logger)
        );
        logger.info("BeeZstdVelocity initialized");
    }

    @Subscribe
    public void onPreLogin(PreLoginEvent event) {
        logger.info("BeeZstdVelocity pre-login negotiation started for {}", event.getUsername());
        BeeZstdVelocityNegotiation.begin(event, logger);
    }

    @Subscribe
    public void onLogin(LoginEvent event) {
        String denialMessage = BeeZstdVelocityState.consumeRequiredClientModDenied(event.getPlayer().getUsername());
        if (denialMessage == null || !event.getResult().isAllowed()) {
            return;
        }
        logger.info("BeeZstdVelocity denied {} during login because BeeZstd client mod is required", event.getPlayer().getUsername());
        event.setResult(ResultedEvent.ComponentResult.denied(Component.text(denialMessage)));
    }

    public ProxyServer getProxyServer() {
        return proxyServer;
    }
}
