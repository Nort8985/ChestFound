package com.nort8985.chestsearch.client;

import com.nort8985.chestsearch.config.ChestSearchConfig;
import com.nort8985.chestsearch.config.ConfigManager;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.data.WorldIdentifier;
import com.nort8985.chestsearch.database.DatabaseManager;
import com.nort8985.chestsearch.database.StorageDatabase;
import com.nort8985.chestsearch.gui.ChestSearchScreen;
import com.nort8985.chestsearch.navigation.WaypointManager;
import com.nort8985.chestsearch.navigation.WaypointRenderer;
import com.nort8985.chestsearch.scanner.ContainerScanner;
import com.nort8985.chestsearch.search.ItemNameResolver;
import com.nort8985.chestsearch.search.SearchManager;
import com.nort8985.chestsearch.util.ItemNameProviderImpl;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.registry.RegistryKey;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Client entrypoint and central service locator of ChestSearch.
 *
 * <p>Owns the long lived objects (config, database, scanner, search engine, waypoints) and wires
 * the Fabric lifecycle events. Screens and renderers access them through {@link #get()} so no
 * static mutable singletons are scattered around the code base.
 */
public class ChestSearchClient implements ClientModInitializer {
	public static final String MOD_ID = "chestsearch";
	public static final Logger LOGGER = LoggerFactory.getLogger("ChestSearch");

	private static ChestSearchClient instance;

	private ConfigManager configManager;
	private DatabaseManager databaseManager;
	private ItemNameResolver nameResolver;
	private SearchManager searchManager;
	private WaypointManager waypointManager;
	private ContainerScanner scanner;

	private volatile StorageDatabase database;
	private volatile ContainerScanner activeScanner;
	private volatile WorldIdentifier currentWorld;
	/**
	 * Incremented for every join/leave. A load that finishes after the world already changed must not
	 * install its database over the new world's data, so callbacks compare against this token.
	 */
	private volatile int worldGeneration;
	private String lastDimension = "minecraft:overworld";
	private int autosaveTicker;
	/** Set when the database changed since the last save was *requested*. */
	private volatile boolean savePending;
	private long lastAutosaveRequest;

	public static ChestSearchClient get() {
		return instance;
	}

	@Override
	public void onInitializeClient() {
		instance = this;
		MinecraftClient client = MinecraftClient.getInstance();
		Path configDir = client.runDirectory.toPath().resolve("config");

		configManager = new ConfigManager(configDir);
		ChestSearchConfig config = configManager.load();
		LOGGER.info("ChestSearch {} starting (config: {})", MOD_ID, configManager.getFile());

		databaseManager = new DatabaseManager(configDir);
		nameResolver = new ItemNameResolver();
		nameResolver.setProvider(new ItemNameProviderImpl());
		searchManager = new SearchManager(nameResolver);
		waypointManager = new WaypointManager();

		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> onJoinWorld(mc, handler));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> onLeaveWorld());
		ClientTickEvents.END_CLIENT_TICK.register(this::onEndTick);
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> shutdown());

		Keybinds.register(this);
		HudOverlay.register();
		WaypointRenderer.register();

		LOGGER.info("ChestSearch initialized");
	}

	// ------------------------------------------------------------------------------------------
	// World lifecycle
	// ------------------------------------------------------------------------------------------

	private void onJoinWorld(MinecraftClient client, net.minecraft.client.network.ClientPlayNetworkHandler handler) {
		if (client.world == null) {
			return;
		}
		WorldIdentifier world = resolveWorld(client, handler);
		currentWorld = world;
		lastDimension = dimensionOf(client.world);
		int generation = ++worldGeneration;

		// A new world gets a fresh render session: a failure in the previous world (or a buffer that
		// belonged to its render lifecycle) must not disable the markers forever.
		WaypointRenderer.resetForNewWorld();
		HudOverlay.resetForNewWorld();

		databaseManager.load(world).thenAccept(outcome -> client.execute(() -> {
			if (generation != worldGeneration) {
				// The player left the world (or switched to another one) while the file was loading.
				LOGGER.debug("Discarding stale database load for {}", world);
				return;
			}
			// Everything below runs on the client thread from a tick/render callback: an exception
			// escaping here would be rethrown by the game loop and take the client down, so the
			// hand-over is guarded. A failed load simply leaves the database empty and usable.
			try {
				database = outcome.database();
				activeScanner = new ContainerScanner(database);
				savePending = false;
				if (outcome.isProblem()) {
					LOGGER.warn("Database for {} loaded with problems: {}", world, outcome.message());
				}
				LOGGER.info("Loaded {} storages for {} [{}]", database.size(), world.getDisplayName(), outcome.status());
			} catch (RuntimeException | LinkageError e) {
				LOGGER.error("Could not install the database for {}", world, e);
			}
		}));
	}

	private void onLeaveWorld() {
		worldGeneration++;
		if (database != null && savePending) {
			// Write before the world reference is dropped: switching servers quickly must not lose
			// the containers the player just opened.
			databaseManager.saveNow();
			savePending = false;
		}
		database = null;
		activeScanner = null;
		currentWorld = null;
		waypointManager.clear();
		nameResolver.clear();
	}

	/**
	 * Resolves the world identity from the singleplayer save folder or the server address.
	 *
	 * <p>Order matters for stability, not just for availability: the key must be the same on every
	 * join of the same save. The absolute save directory is used first; only when it cannot be
	 * resolved (very early join, unusual server setup) a weaker identity is used. The weaker paths
	 * are logged, because a key that changes between joins looks exactly like "my index vanished".
	 */
	public static WorldIdentifier resolveWorld(MinecraftClient client,
			net.minecraft.client.network.ClientPlayNetworkHandler handler) {
		ServerInfo serverInfo = client.getCurrentServerEntry();
		if (client.isInSingleplayer()) {
			String saveName = null;
			String saveFolder = null;
			if (client.getServer() != null) {
				if (client.getServer().getSaveProperties() != null) {
					saveName = client.getServer().getSaveProperties().getLevelName();
				}
				// The absolute directory of the save: the stable index of the world. The displayed
				// name is not stable — it can be renamed, and two worlds may share a name.
				try {
					java.nio.file.Path root = client.getServer()
							.getSavePath(net.minecraft.util.WorldSavePath.ROOT);
					if (root != null) {
						saveFolder = root.toAbsolutePath().normalize().toString();
					}
				} catch (RuntimeException e) {
					LOGGER.debug("Could not resolve the save directory: {}", e.toString());
				}
			}
			if (saveFolder != null) {
				return WorldIdentifier.singleplayer(saveFolder, saveName);
			}
			// Fallback chain. The world-list entry name is the save <em>folder</em> name, so it is
			// stable across joins and is preferred over the display name.
			if (serverInfo != null && serverInfo.name != null && !serverInfo.name.isBlank()) {
				LOGGER.warn("Save directory unavailable; keying the database by the world entry '{}'",
						serverInfo.name);
				return WorldIdentifier.singleplayerFolder(serverInfo.name, saveName);
			}
			if (saveName != null) {
				LOGGER.warn("Save directory and world entry unavailable; keying the database by the "
						+ "display name '{}' — renaming the world will change this key", saveName);
				return WorldIdentifier.singleplayerFolder(saveName, saveName);
			}
			return WorldIdentifier.fallback("singleplayer");
		}
		if (serverInfo != null && serverInfo.address != null && !serverInfo.address.isBlank()) {
			return WorldIdentifier.multiplayer(serverInfo.address);
		}
		if (handler != null && handler.getConnection() != null) {
			return WorldIdentifier.multiplayer(handler.getConnection().getAddress().toString());
		}
		return WorldIdentifier.fallback("server");
	}

	private static String dimensionOf(World world) {
		RegistryKey<World> key = world.getRegistryKey();
		return key.getValue().toString();
	}

	// ------------------------------------------------------------------------------------------
	// Tick
	// ------------------------------------------------------------------------------------------

	private void onEndTick(MinecraftClient client) {
		if (client.world == null || client.player == null) {
			return;
		}
		String dimension = dimensionOf(client.world);
		if (!dimension.equals(lastDimension)) {
			lastDimension = dimension;
			// Distance and load-state caches depend on the dimension.
			if (searchManager != null) {
				searchManager.invalidateNames();
			}
		}

		ContainerScanner active = activeScanner;
		if (active != null) {
			try {
				active.tick(client);
			} catch (RuntimeException e) {
				LOGGER.error("Container scan failed", e);
			}
		}

		Keybinds.handleTick(client, this);
		tickAutosave();
	}

	private void tickAutosave() {
		StorageDatabase db = database;
		ChestSearchConfig config = getConfig().config;
		if (db == null || !config.autoSave) {
			return;
		}
		if (!savePending) {
			return;
		}
		autosaveTicker++;
		long delayTicks = Math.max(20L, (long) config.autoSaveDelaySeconds * 20L);
		long now = System.currentTimeMillis();
		if (autosaveTicker >= delayTicks && now - lastAutosaveRequest > 1000) {
			autosaveTicker = 0;
			lastAutosaveRequest = now;
			savePending = false;
			databaseManager.saveAsync();
		}
	}

	// ------------------------------------------------------------------------------------------
	// Events from the scanner / GUI
	// ------------------------------------------------------------------------------------------

	public void markDirty() {
		savePending = true;
	}

	/** Called after a container was stored; refreshes markers and (optionally) the open screen. */
	public void onContainerScanned(ChestData entry) {
		WaypointManager manager = waypointManager;
		if (manager != null && !manager.all().isEmpty()) {
			manager.refresh(database == null ? java.util.List.of() : database.snapshot(), true);
		}
	}

	/** Opens the storage list window. */
	public void openStorageList(MinecraftClient client) {
		if (client.world == null) {
			return;
		}
		client.setScreen(new com.nort8985.chestsearch.gui.StorageListScreen(null));
	}

	/** Opens the main search window. */
	public void openSearchScreen(MinecraftClient client) {
		if (client.world == null) {
			return;
		}
		client.setScreen(new ChestSearchScreen());
	}

	public void shutdown() {
		if (databaseManager != null) {
			// Never lose the last few scans because the game is closing.
			if (savePending) {
				databaseManager.saveNow();
				savePending = false;
			}
			databaseManager.shutdown();
		}
	}

	// ------------------------------------------------------------------------------------------
	// Accessors
	// ------------------------------------------------------------------------------------------

	public ConfigManager getConfig() {
		return configManager;
	}

	public DatabaseManager getDatabaseManager() {
		return databaseManager;
	}

	public StorageDatabase getDatabase() {
		return database;
	}

	public SearchManager getSearchManager() {
		return searchManager;
	}

	public ItemNameResolver getNameResolver() {
		return nameResolver;
	}

	public WaypointManager getWaypoints() {
		return waypointManager;
	}

	public ContainerScanner getScanner() {
		return activeScanner;
	}

	public WorldIdentifier getCurrentWorld() {
		return currentWorld;
	}

	/** Saves the current database immediately (used when the GUI changes it). */
	public void requestSave() {
		savePending = false;
		if (databaseManager != null) {
			databaseManager.saveAsync();
		}
	}
}
