package cn.ragingbull.beezstd;

import net.minecraft.resources.ResourceLocation;

public final class BeeZstdChannels {
	public static final int PROTOCOL_VERSION = 1;
	public static final ResourceLocation LOGIN_QUERY_CHANNEL = ResourceLocation.fromNamespaceAndPath("beezstd", "login_query");

	private BeeZstdChannels() {
	}
}
