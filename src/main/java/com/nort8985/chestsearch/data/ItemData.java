package com.nort8985.chestsearch.data;

import java.util.Objects;

/**
 * A single item entry inside a container: the item id plus the total amount found.
 *
 * <p>The instance is immutable. Item ids are stored as plain strings ("minecraft:diamond") so the
 * data model stays completely independent from the game — this makes the database, the search
 * index and the JSON serializer unit-testable without Minecraft.
 *
 * <p>Names are resolved at display time through {@code ItemNameResolver}, never persisted: a world
 * may be played in another language later on, and modded items may be removed.
 */
public final class ItemData {
	private final String itemId;
	private final int count;

	public ItemData(String itemId, int count) {
		this.itemId = Objects.requireNonNull(itemId, "itemId");
		this.count = Math.max(0, count);
	}

	/** The item id in "namespace:path" form. */
	public String getItemId() {
		return itemId;
	}

	/** The total amount of this item inside the container. */
	public int getCount() {
		return count;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		if (!(o instanceof ItemData other)) {
			return false;
		}
		return count == other.count && itemId.equals(other.itemId);
	}

	@Override
	public int hashCode() {
		return Objects.hash(itemId, count);
	}

	@Override
	public String toString() {
		return itemId + " x" + count;
	}
}
