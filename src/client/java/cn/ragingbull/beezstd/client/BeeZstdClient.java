package cn.ragingbull.beezstd.client;

import cn.ragingbull.beezstd.BeeZstdMod;
import net.fabricmc.api.ClientModInitializer;

public class BeeZstdClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		BeeZstdClientNegotiation.init();
		BeeZstdMod.LOGGER.info("BeeZstd client initialized");
	}
}
