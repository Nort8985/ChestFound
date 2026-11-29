package com.nort8985.chestsearch.search;

import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.data.StorageType;

/**
 * Produces the human readable container label used in result rows and markers.
 *
 * <p>The label is built from the storage type and a stable per-position ordinal ("Сундук №3"),
 * which is what players recognise in their world. Vanilla/Minecraft translation keys are provided
 * as {@link #translationKey(StorageType)}; the GUI wraps them with the language file.
 */
public final class ContainerNaming {
	private ContainerNaming() {
	}

	/** Translation key prefix for a storage type. */
	public static String translationKey(StorageType type) {
		return switch (type) {
			case CHEST -> "chestsearch.container.chest";
			case DOUBLE_CHEST -> "chestsearch.container.double_chest";
			case BARREL -> "chestsearch.container.barrel";
			case SHULKER_BOX -> "chestsearch.container.shulker_box";
			case HOPPER -> "chestsearch.container.hopper";
			case DISPENSER -> "chestsearch.container.dispenser";
			case TRAPPED_CHEST -> "chestsearch.container.trapped_chest";
			case DOUBLE_TRAPPED_CHEST -> "chestsearch.container.double_trapped_chest";
			case ENDER_CHEST -> "chestsearch.container.ender_chest";
			case UNKNOWN -> "chestsearch.container.unknown";
		};
	}

	/**
	 * Deterministic, human friendly name: the custom container name if present, otherwise
	 * "&lt;type&gt; №&lt;n&gt;" where {@code n} is derived from the position so it stays stable
	 * between sessions without storing extra data.
	 */
	public static String describe(ChestData storage) {
		if (storage == null) {
			return "?";
		}
		if (storage.getCustomName() != null && !storage.getCustomName().isBlank()) {
			return storage.getCustomName();
		}
		return baseName(storage.getType()) + " №" + ordinal(storage.getPos());
	}

	/** Plain, localized-or-fallback type name (no ordinal). */
	public static String baseName(StorageType type) {
		return switch (type) {
			case CHEST -> "Сундук";
			case DOUBLE_CHEST -> "Двойной сундук";
			case BARREL -> "Бочка";
			case SHULKER_BOX -> "Шалкер";
			case HOPPER -> "Воронка";
			case DISPENSER -> "Раздатчик";
			case TRAPPED_CHEST -> "Сундук-ловушка";
			case DOUBLE_TRAPPED_CHEST -> "Двойная ловушка";
			case ENDER_CHEST -> "Эндер-сундук";
			case UNKNOWN -> "Контейнер";
		};
	}

	/** English type name, used in exports and logs. */
	public static String baseNameEn(StorageType type) {
		return switch (type) {
			case CHEST -> "Chest";
			case DOUBLE_CHEST -> "Double chest";
			case BARREL -> "Barrel";
			case SHULKER_BOX -> "Shulker box";
			case HOPPER -> "Hopper";
			case DISPENSER -> "Dispenser";
			case TRAPPED_CHEST -> "Trapped chest";
			case DOUBLE_TRAPPED_CHEST -> "Double trapped chest";
			case ENDER_CHEST -> "Ender chest";
			case UNKNOWN -> "Container";
		};
	}

	/** A small, stable number for a position (1..999) so labels stay short. */
	public static int ordinal(BlockPosData pos) {
		if (pos == null) {
			return 1;
		}
		int hash = Math.abs((pos.x() * 73856093) ^ (pos.y() * 19349663) ^ (pos.z() * 83492791));
		return hash % 999 + 1;
	}

	/** Accent colour per storage type, used by list rows and markers. */
	public static int typeColor(StorageType type) {
		if (type == null) {
			return 0xFF6E7787;
		}
		return switch (type) {
			case CHEST, DOUBLE_CHEST -> 0xFFC9A227;
			case TRAPPED_CHEST, DOUBLE_TRAPPED_CHEST -> 0xFFE06C75;
			case BARREL -> 0xFFB07A45;
			case SHULKER_BOX -> 0xFFB79CE8;
			case HOPPER -> 0xFF8C99A8;
			case DISPENSER -> 0xFF7C8794;
			case ENDER_CHEST -> 0xFF5B8C6E;
			case UNKNOWN -> 0xFF6E7787;
		};
	}

	/** Formats a dimension id for display: "minecraft:overworld" -> "Верхний мир". */
	public static String dimensionName(String dimensionId) {
		if (dimensionId == null) {
			return "?";
		}
		return switch (dimensionId) {
			case "minecraft:overworld" -> "Верхний мир";
			case "minecraft:the_nether" -> "Нижний мир";
			case "minecraft:the_end" -> "Край";
			default -> dimensionId;
		};
	}

	/** Short dimension name for narrow columns. */
	public static String dimensionShort(String dimensionId) {
		if (dimensionId == null) {
			return "?";
		}
		return switch (dimensionId) {
			case "minecraft:overworld" -> "Верх";
			case "minecraft:the_nether" -> "Низ";
			case "minecraft:the_end" -> "Край";
			default -> dimensionId.replace("minecraft:", "");
		};
	}
}
