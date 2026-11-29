package com.nort8985.chestsearch.scanner;

import com.nort8985.chestsearch.data.StorageType;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.Generic3x3ContainerScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.HopperScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.util.Identifier;
import net.minecraft.registry.Registries;

import java.util.Locale;

/**
 * Describes how a given opened screen handler maps onto a storage kind.
 *
 * <p>Everything here is derived from what the client legitimately receives: the screen handler type
 * and its slots. No block entity content is ever read directly.
 */
public final class StorageKind {
	/** Which screen handler family we are looking at. */
	public enum Family {
		/** Generic 1-6 row container (chest, barrel, dropper, hopper-less modded containers). */
		GENERIC_CONTAINER,
		/** Shulker box (27 slots, dedicated handler type). */
		SHULKER,
		/** Hopper (5 slots). */
		HOPPER,
		/** Dispenser/dropper (9 slots, own handler). */
		GENERIC_3X3,
		/** Not a container we handle. */
		NONE
	}

	private final Family family;
	private final int containerSlots;
	private final int rows;

	public StorageKind(Family family, int containerSlots, int rows) {
		this.family = family;
		this.containerSlots = containerSlots;
		this.rows = rows;
	}

	public Family getFamily() {
		return family;
	}

	/** Number of slots that belong to the container (player inventory excluded). */
	public int getContainerSlots() {
		return containerSlots;
	}

	public int getRows() {
		return rows;
	}

	public boolean isSupported() {
		return family != Family.NONE && containerSlots > 0;
	}

	/**
	 * Detects the container part of a screen handler.
	 *
	 * <p>The container slots always come first in vanilla handlers; the player inventory and hotbar
	 * slots follow. To be safe we additionally verify that the first N slots are not backed by the
	 * player inventory, so items from the player's own inventory can never end up in the database.
	 */
	public static StorageKind detect(ScreenHandler handler) {
		if (handler == null) {
			return new StorageKind(Family.NONE, 0, 0);
		}
		if (handler instanceof ShulkerBoxScreenHandler) {
			return new StorageKind(Family.SHULKER, 27, 3);
		}
		if (handler instanceof Generic3x3ContainerScreenHandler) {
			return new StorageKind(Family.GENERIC_3X3, 9, 1);
		}
		if (handler instanceof HopperScreenHandler) {
			return new StorageKind(Family.HOPPER, 5, 1);
		}
		if (handler instanceof GenericContainerScreenHandler) {
			// The row count is a final field without a mapping-safe getter in every version, so it is
			// derived from the handler type instead (which is identical on both sides).
			int rows = genericRows(handler);
			return new StorageKind(Family.GENERIC_CONTAINER, rows * 9, rows);
		}
		// Unknown (modded) handler: fall back to "everything except the last 36 slots", but only
		// when that leaves a sane container size and the slots are not player inventory slots.
		int total = handler.slots.size();
		int containerSlots = total - 36;
		if (containerSlots > 0 && containerSlots % 9 == 0 && containerSlots <= 54 && !touchesPlayerInventory(handler, containerSlots)) {
			return new StorageKind(Family.GENERIC_CONTAINER, containerSlots, containerSlots / 9);
		}
		return new StorageKind(Family.NONE, 0, 0);
	}

	/** Rows of a generic container handler from its screen handler type. */
	public static int genericRows(ScreenHandler handler) {
		ScreenHandlerType<?> type = handler.getType();
		if (type == ScreenHandlerType.GENERIC_9X1) {
			return 1;
		}
		if (type == ScreenHandlerType.GENERIC_9X2) {
			return 2;
		}
		if (type == ScreenHandlerType.GENERIC_9X3) {
			return 3;
		}
		if (type == ScreenHandlerType.GENERIC_9X4) {
			return 4;
		}
		if (type == ScreenHandlerType.GENERIC_9X5) {
			return 5;
		}
		if (type == ScreenHandlerType.GENERIC_9X6) {
			return 6;
		}
		return 3;
	}

	private static boolean touchesPlayerInventory(ScreenHandler handler, int containerSlots) {
		for (int i = 0; i < containerSlots; i++) {
			var slot = handler.slots.get(i);
			if (slot == null || slot.inventory == null) {
				return true;
			}
			// Player inventories are PlayerInventory/S lock; compare by class name to stay mapping-safe.
			String name = slot.inventory.getClass().getName();
			if (name.endsWith("PlayerInventory") || name.endsWith("class_1661")) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Determines the storage type from the block that was opened. Double chests are resolved later
	 * by {@link DoubleChestHandler} because they need the neighbouring block state.
	 */
	public static StorageType baseType(Block block, Family family) {
		if (family == Family.SHULKER) {
			return StorageType.SHULKER_BOX;
		}
		if (family == Family.HOPPER) {
			return StorageType.HOPPER;
		}
		if (family == Family.GENERIC_3X3) {
			return StorageType.DISPENSER;
		}
		if (block == Blocks.CHEST) {
			return StorageType.CHEST;
		}
		if (block == Blocks.TRAPPED_CHEST) {
			return StorageType.TRAPPED_CHEST;
		}
		if (block == Blocks.BARREL) {
			return StorageType.BARREL;
		}
		if (block == Blocks.ENDER_CHEST) {
			return StorageType.ENDER_CHEST;
		}
		Identifier id = Registries.BLOCK.getId(block);
		if (id != null) {
			String path = id.getPath().toLowerCase(Locale.ROOT);
			if (path.contains("shulker_box")) {
				return StorageType.SHULKER_BOX;
			}
			if (path.contains("barrel")) {
				return StorageType.BARREL;
			}
			if (path.contains("chest") && !path.contains("ender")) {
				return StorageType.CHEST;
			}
		}
		return StorageType.UNKNOWN;
	}

	/** Registry id of the opened block, or {@code null}. */
	public static String blockId(Block block) {
		if (block == null) {
			return null;
		}
		Identifier id = Registries.BLOCK.getId(block);
		return id == null ? null : id.toString();
	}

	/** Registry id of an item stack's item, or {@code null}. */
	public static String itemId(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return null;
		}
		Identifier id = Registries.ITEM.getId(stack.getItem());
		return id == null ? null : id.toString();
	}
}
