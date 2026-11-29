package com.nort8985.chestsearch.client;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ChestSearchClient implements ClientModInitializer {
	public static final String MOD_ID = "chestsearch";
	public static final Logger LOGGER = LoggerFactory.getLogger("ChestSearch");

	@Override
	public void onInitializeClient() {
		LOGGER.info("ChestSearch bootstrap");
	}
}
