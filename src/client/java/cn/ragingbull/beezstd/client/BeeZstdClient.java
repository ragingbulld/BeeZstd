package cn.ragingbull.beezstd.client;

import cn.ragingbull.beezstd.BeeZstdConfig;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BeeZstdClient implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger("beezstd");
	@Override
	public void onInitializeClient() {
		BeeZstdConfig.init();
		BeeZstdClientNegotiation.init();
		BeeZstdCommands.init();
		LOGGER.info("BeeZstd client initialized");
	}
}
