package com.nort8985.chestsearch.data;

import java.util.Locale;

/**
 * The kind of container block a storage entry describes.
 *
 * <p>Vanilla kinds are declared here; the identifier of the underlying block is stored alongside
 * every entry as well, so unknown or modded containers can still be recorded and <em>shown</em>
 * (see {@link #UNKNOWN}) even if they do not take part in container-type filters yet.
 *
 * <p>The enum is intentionally ordered from "most specific" to "least specific" so that filters
 * can be combined cheaply with {@link #ordinal()} comparisons if needed.
 */
public enum StorageType {
	/** A single (1x9, 2x9 or 3x9) chest. */
	CHEST("chest", true, 27),
	/** A double chest: the two halves of one chest block pair. */
	DOUBLE_CHEST("double_chest", true, 54),
	/** A barrel. */
	BARREL("barrel", true, 27),
	/** Any shulker box (all 16 dyed variants plus the plain one). */
	SHULKER_BOX("shulker_box", true, 27),
	/** A hopper (5 slots). */
	HOPPER("hopper", true, 5),
	/** A dispenser or dropper (9 slots). */
	DISPENSER("dispenser", true, 9),
	/** A trapped chest. */
	TRAPPED_CHEST("trapped_chest", true, 27),
	/** A double trapped chest. */
	DOUBLE_TRAPPED_CHEST("double_trapped_chest", true, 54),
	/** End chest: recorded, but never shown in searches because its content is per-player. */
	ENDER_CHEST("ender_chest", false, 27),
	/** Anything else that was detected generically (modded container with a known screen handler). */
	UNKNOWN("unknown", false, 0);

	private final String id;
	private final boolean searchable;
	private final int defaultSlots;

	StorageType(String id, boolean searchable, int defaultSlots) {
		this.id = id;
		this.searchable = searchable;
		this.defaultSlots = defaultSlots;
	}

	/** Stable id used in the JSON database; never change these strings. */
	public String getId() {
		return id;
	}

	/** Whether entries of this type are considered by the search engine. */
	public boolean isSearchable() {
		return searchable;
	}

	/** The slot count a vanilla container of this type has (0 when unknown). */
	public int getDefaultSlots() {
		return defaultSlots;
	}

	/** A chest or double chest, used for the "chests" filter bucket. */
	public boolean isChestLike() {
		return this == CHEST || this == DOUBLE_CHEST || this == TRAPPED_CHEST || this == DOUBLE_TRAPPED_CHEST;
	}

	public boolean isDouble() {
		return this == DOUBLE_CHEST || this == DOUBLE_TRAPPED_CHEST;
	}

	/** Parses a value produced by {@link #getId()}, returning {@link #UNKNOWN} for unknown ids. */
	public static StorageType byId(String id) {
		if (id == null) {
			return UNKNOWN;
		}
		String normalized = id.toLowerCase(Locale.ROOT);
		for (StorageType type : values()) {
			if (type.id.equals(normalized)) {
				return type;
			}
		}
		return UNKNOWN;
	}
}
