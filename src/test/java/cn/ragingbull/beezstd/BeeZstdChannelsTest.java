package cn.ragingbull.beezstd;

import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BeeZstdChannelsTest {
	@Test
	void loginQueryChannelKeepsExistingIdentifier() {
		assertEquals(
			ResourceLocation.fromNamespaceAndPath("beezstd", "login_query"),
			BeeZstdChannels.LOGIN_QUERY_CHANNEL
		);
	}

	@Test
	void clearAllRemovesFlushIntervalOverride() {
		Connection connection = new Connection(null);
		BeeZstdState.setFlushIntervalMillis(connection, 2);
		assertEquals(2, BeeZstdState.getFlushIntervalMillis(connection));

		BeeZstdState.clearAll(connection);

		assertEquals(BeeZstdConfig.getFlushIntervalMillis(), BeeZstdState.getFlushIntervalMillis(connection));
	}
}
