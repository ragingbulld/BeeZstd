package cn.ragingbull.beezstd.velocity;

import com.velocitypowered.api.event.connection.PreLoginEvent;
import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.LoginPhaseConnection;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelPipeline;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;

public final class BeeZstdVelocityNegotiation {

    private BeeZstdVelocityNegotiation() {
    }

    public static void begin(PreLoginEvent event, Logger logger) {
        InboundConnection connection = event.getConnection();
        BeeZstdVelocityState.clear(connection);

        if (!(connection instanceof LoginPhaseConnection loginPhaseConnection)) {
            BeeZstdVelocityState.disable(connection, "login phase unavailable");
            denyIfRequired(event, "该代理要求安装 BeeZstd 客户端模组。", logger);
            return;
        }

        try {
            ChannelPipeline pipeline = BeeZstdVelocityPipelineBridge.getPipeline(connection);
            try {
                BeeZstdVelocityCompressionSwitcher.installIfNeeded(pipeline, connection);
            } catch (Exception exception) {
                logger.warn("BeeZstdVelocity fallback for {} due to pipeline install failure", event.getUsername(), exception);
                BeeZstdVelocityState.disable(connection, "pipeline install failure");
                denyIfRequired(event, "该代理要求安装 BeeZstd 客户端模组。", logger);
                return;
            }

            BeeZstdVelocityLoginPayload payload = new BeeZstdVelocityLoginPayload(
                    BeeZstdVelocityState.PROTOCOL_VERSION,
                    BeeZstdVelocityState.STREAM_THRESHOLD,
                    BeeZstdVelocityConfig.getCompressionLevel(),
                    BeeZstdVelocityConfig.getFlushIntervalMillis()
            );

            loginPhaseConnection.sendLoginPluginMessage(
                    BeeZstdVelocityChannels.LOGIN_QUERY_CHANNEL,
                    payload.encode(),
                    response -> {
                        if (response == null || response.length == 0) {
                            logger.info("BeeZstdVelocity fallback for {}: empty response", event.getUsername());
                            BeeZstdVelocityState.disable(connection, "empty response");
                            denyIfRequired(event, "该代理要求安装 BeeZstd 客户端模组。", logger);
                            return;
                        }

                        try {
                            ByteBuf buffer = Unpooled.wrappedBuffer(response);
                            try {
                                int version = readVarInt(buffer);
                                boolean enabled = buffer.readBoolean();
                                handleResponse(event, connection, version, enabled, logger);
                            } finally {
                                buffer.release();
                            }
                        } catch (Exception exception) {
                            logger.warn("BeeZstdVelocity fallback for {} due to negotiation exception", event.getUsername(), exception);
                            BeeZstdVelocityState.disable(connection, "negotiation exception");
                            denyIfRequired(event, "该代理要求安装 BeeZstd 客户端模组。", logger);
                        }
                    }
            );
        } catch (Exception exception) {
            logger.warn("BeeZstdVelocity fallback for {} due to negotiation exception", event.getUsername(), exception);
            BeeZstdVelocityState.disable(connection, "negotiation exception");
            denyIfRequired(event, "该代理要求安装 BeeZstd 客户端模组。", logger);
        }
    }

    static void handleResponse(PreLoginEvent event, Object connection, int version, boolean enabled, Logger logger) {
        if (!enabled) {
            BeeZstdVelocityState.disable(connection, "client disabled");
            denyIfRequired(event, "该代理要求安装 BeeZstd 客户端模组。", logger);
            return;
        }
        if (version != BeeZstdVelocityState.PROTOCOL_VERSION) {
            logger.info("BeeZstdVelocity fallback for {}: protocol mismatch", event.getUsername());
            BeeZstdVelocityState.disable(connection, "protocol mismatch");
            denyIfRequired(event, "该代理要求安装 BeeZstd 客户端模组。", logger);
            return;
        }
        BeeZstdVelocityState.enable(
                connection,
                BeeZstdVelocityConfig.getCompressionLevel(),
                BeeZstdVelocityConfig.getFlushIntervalMillis()
        );
        logger.info(
                "BeeZstdVelocity enabled for {} with level {} and flushIntervalMillis {}",
                event.getUsername(),
                BeeZstdVelocityConfig.getCompressionLevel(),
                BeeZstdVelocityConfig.getFlushIntervalMillis()
        );
    }

    private static void denyIfRequired(PreLoginEvent event, String message, Logger logger) {
        if (!BeeZstdVelocityConfig.isForceClientMod() || !event.getResult().isAllowed()) {
            return;
        }
        logger.info("BeeZstdVelocity denied {} because BeeZstd client mod is required", event.getUsername());
        BeeZstdVelocityState.markRequiredClientModDenied(event.getUsername(), message);
        event.setResult(PreLoginEvent.PreLoginComponentResult.denied(Component.text(message)));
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
