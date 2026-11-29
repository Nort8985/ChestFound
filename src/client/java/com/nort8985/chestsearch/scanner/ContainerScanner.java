package com.nort8985.chestsearch.scanner;

import com.nort8985.chestsearch.client.ChestSearchClient;
import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.data.StorageType;
import com.nort8985.chestsearch.database.StorageDatabase;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the contents of the container the player has currently open and stores them.
 *
 * <p>Design rules that are enforced here:
 * <ul>
 *     <li>Only the slots that belong to the container are read. The player inventory part of the
 *         screen handler is skipped, so items carried by the player never leak into the database.</li>
 *     <li>Only data the client already received is used ({@code ItemStack}s of the screen handler).</li>
 *     <li>Scans are debounced: a screen handler is rescanned at most every few ticks, so an open
 *         chest with a hopper attached cannot cause a scan per frame.</li>
 *     <li>Double chests are merged into one entry using the two block positions as identity.</li>
 * </ul>
 */
public final class ContainerScanner {
	/** Minimum ticks between two scans of the same open container. */
	private static final int RESCAN_INTERVAL_TICKS = 10;

	private final StorageDatabase database;
	private int lastScanTick = -1000;
	private int lastSyncId = Integer.MIN_VALUE;
	private long lastContentHash;

	public ContainerScanner(StorageDatabase database) {
		this.database = database;
	}

	/** Called once per client tick while the game is running. */
	public void tick(MinecraftClient client) {
		if (client.world == null || client.player == null) {
			return;
		}
		if (!(client.currentScreen instanceof HandledScreen<?> screen)) {
			// Any other screen (or none) ends the current container session.
			lastSyncId = Integer.MIN_VALUE;
			lastContentHash = 0;
			return;
		}
		if (screen instanceof InventoryScreen) {
			// The player inventory is not a container we store.
			return;
		}
		ChestSearchClient mod = ChestSearchClient.get();
		if (mod == null || mod.getConfig() == null || !mod.getConfig().config.scanEnabled) {
			return;
		}
		ScreenHandler handler = screen.getScreenHandler();
		if (handler == null) {
			return;
		}

		StorageKind kind = StorageKind.detect(handler);
		if (!kind.isSupported()) {
			return;
		}

		int ticks = client.player.age;
		boolean sameHandler = handler.syncId == lastSyncId;
		if (sameHandler && ticks - lastScanTick < RESCAN_INTERVAL_TICKS) {
			return;
		}

		long hash = contentHash(handler, kind);
		if (sameHandler && hash == lastContentHash && ticks - lastScanTick < RESCAN_INTERVAL_TICKS * 6) {
			return;
		}

		lastSyncId = handler.syncId;
		lastScanTick = ticks;
		lastContentHash = hash;

		scanScreen(client, screen, handler, kind);
	}

	private void scanScreen(MinecraftClient client, HandledScreen<?> screen, ScreenHandler handler, StorageKind kind) {
		ContainerDetector.Detected detected = ContainerDetector.detect(screen);
		if (detected == null) {
			return;
		}
		ClientWorld world = client.world;
		ClientPlayerEntity player = client.player;
		if (world == null || player == null) {
			return;
		}

		BlockPos pos = detected.pos();
		DoubleChestHandler.Pair pair;
		StorageType type = StorageKind.baseType(detected.block(), kind.getFamily());
		BlockPosData primary = detected.toData();
		BlockPosData secondary = null;

		if (type == StorageType.CHEST || type == StorageType.TRAPPED_CHEST) {
			pair = DoubleChestHandler.resolve(world, pos, detected.state());
			if (pair.isDouble()) {
				type = pair.type();
				primary = new BlockPosData(pair.primary().getX(), pair.primary().getY(), pair.primary().getZ());
				secondary = new BlockPosData(pair.secondary().getX(), pair.secondary().getY(), pair.secondary().getZ());
			}
		}

		ChestSearchClient mod = ChestSearchClient.get();
		if (mod == null || mod.getConfig() == null || !mod.getConfig().config.isScanAllowed(type)) {
			// This storage type was disabled by the player in config.json.
			return;
		}

		String dimension = world.getRegistryKey().getValue().toString();
		Map<String, Integer> items = readContainerSlots(handler, kind);

		List<BlockPosData> positions = new ArrayList<>(2);
		positions.add(primary);
		if (secondary != null) {
			positions.add(secondary);
		}

		ChestData existing = database.findExisting(dimension, positions);
		ChestData entry;
		if (existing != null) {
			entry = existing;
		} else {
			entry = ChestData.create(type, StorageKind.blockId(detected.block()), dimension, primary);
			entry.setFirstSeen(System.currentTimeMillis());
		}
		entry.setType(type);
		entry.setBlockId(StorageKind.blockId(detected.block()));
		entry.setDimension(dimension);
		entry.setPos(primary);
		entry.setSecondaryPos(secondary);
		entry.setSlotCount(kind.getContainerSlots());
		entry.setItems(items);
		entry.setLastScanned(System.currentTimeMillis());

		// A double chest always reports all 54 slots once opened from either half, so the stored
		// snapshot is complete. Count how often the player opened it for the details screen.
		entry.setScanCount(entry.getScanCount() + 1);

		database.put(entry);
		ChestSearchClient mod = ChestSearchClient.get();
		mod.markDirty();
		mod.onContainerScanned(entry);
	}

	/**
	 * Reads the item stacks of the container part of a screen handler.
	 *
	 * <p>Stacks in the player inventory are never read. Empty slots are skipped. Items are summed
	 * per item id so the database stores one entry per item type, not per slot.
	 */
	public static Map<String, Integer> readContainerSlots(ScreenHandler handler, StorageKind kind) {
		Map<String, Integer> items = new LinkedHashMap<>();
		if (handler == null || kind == null) {
			return items;
		}
		int containerSlots = Math.min(kind.getContainerSlots(), handler.slots.size());
		for (int i = 0; i < containerSlots; i++) {
			Slot slot = handler.slots.get(i);
			if (slot == null) {
				continue;
			}
			ItemStack stack = slot.getStack();
			if (stack == null || stack.isEmpty()) {
				continue;
			}
			String itemId = StorageKind.itemId(stack);
			if (itemId == null) {
				continue;
			}
			items.merge(itemId, stack.getCount(), Integer::sum);
		}
		return items;
	}

	/** Cheap hash of the container slots so unchanged containers are not rewritten every tick. */
	private static long contentHash(ScreenHandler handler, StorageKind kind) {
		long hash = 1125899906842597L;
		int containerSlots = Math.min(kind.getContainerSlots(), handler.slots.size());
		for (int i = 0; i < containerSlots; i++) {
			Slot slot = handler.slots.get(i);
			ItemStack stack = slot == null ? ItemStack.EMPTY : slot.getStack();
			if (stack == null || stack.isEmpty()) {
				hash = hash * 31 + 17;
				continue;
			}
			hash = hash * 31 + (stack.getItem().hashCode() & 0xFFFFFFFFL);
			hash = hash * 31 + stack.getCount();
		}
		return hash;
	}

	/** Forces a scan on the next tick, e.g. after the player changes a setting. */
	public void requestRescan() {
		lastScanTick = -1000;
		lastContentHash = 0;
	}
}
