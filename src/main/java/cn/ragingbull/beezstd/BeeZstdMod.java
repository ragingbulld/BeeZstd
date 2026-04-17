package cn.ragingbull.beezstd;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BeeZstdMod implements ModInitializer {
	public static final String MOD_ID = "beezstd";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		BeeZstdConfig.init();
		BeeZstdNegotiation.init();
		BeeZstdCommands.init();
		LOGGER.info("BeeZstd initialized");
	}
}
