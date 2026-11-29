package com.nort8985.chestsearch.data;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * One known storage (a chest, barrel, shulker box, ...) and everything that was observed the last
 * time the player opened it.
 *
 * <p>Instances are mutable because the scanner updates them in place through the database's write
 * lock, but every field is guarded by the owning {@code StorageDatabase}. The class itself contains
 * no game references at all.
 */
public final class ChestData {
	private final String id;
	private StorageType type;
	private String blockId;
	private String dimension;
	private BlockPosData pos;
	private BlockPosData secondaryPos;
	private int slotCount;
	private long lastScanned;
	private long firstSeen;
	private int scanCount;
	private String customName;
	/** item id -> amount. Sorted for stable serialization. */
	private final Map<String, Integer> items = new LinkedHashMap<>();

	public ChestData(String id, StorageType type, String blockId, String dimension, BlockPosData pos) {
		this.id = Objects.requireNonNull(id, "id");
		this.type = type == null ? StorageType.UNKNOWN : type;
		this.blockId = blockId;
		this.dimension = dimension;
		this.pos = Objects.requireNonNull(pos, "pos");
		this.firstSeen = System.currentTimeMillis();
	}

	/** Creates a brand new entry with a random id. */
	public static ChestData create(StorageType type, String blockId, String dimension, BlockPosData pos) {
		return new ChestData(UUID.randomUUID().toString(), type, blockId, dimension, pos);
	}

	/** Stable unique id of this storage. Never changes, even if the container is moved. */
	public String getId() {
		return id;
	}

	public StorageType getType() {
		return type;
	}

	public void setType(StorageType type) {
		this.type = type == null ? StorageType.UNKNOWN : type;
	}

	/** The registry id of the block that was opened, e.g. {@code "minecraft:barrel"}. */
	public String getBlockId() {
		return blockId;
	}

	public void setBlockId(String blockId) {
		this.blockId = blockId;
	}

	/** The dimension identifier, e.g. {@code "minecraft:overworld"}. */
	public String getDimension() {
		return dimension;
	}

	public void setDimension(String dimension) {
		this.dimension = dimension;
	}

	public BlockPosData getPos() {
		return pos;
	}

	public void setPos(BlockPosData pos) {
		this.pos = Objects.requireNonNull(pos, "pos");
	}

	/** The second half of a double chest, or {@code null}. */
	public BlockPosData getSecondaryPos() {
		return secondaryPos;
	}

	public void setSecondaryPos(BlockPosData secondaryPos) {
		this.secondaryPos = secondaryPos;
	}

	/** The number of container slots that were scanned. */
	public int getSlotCount() {
		return slotCount;
	}

	public void setSlotCount(int slotCount) {
		this.slotCount = Math.max(0, slotCount);
	}

	/** Epoch millis of the last successful scan. */
	public long getLastScanned() {
		return lastScanned;
	}

	public void setLastScanned(long lastScanned) {
		this.lastScanned = lastScanned;
	}

	/** Epoch millis when this storage was first discovered. */
	public long getFirstSeen() {
		return firstSeen;
	}

	public void setFirstSeen(long firstSeen) {
		this.firstSeen = firstSeen;
	}

	/** How often the player opened this container. */
	public int getScanCount() {
		return scanCount;
	}

	public void setScanCount(int scanCount) {
		this.scanCount = Math.max(0, scanCount);
	}

	/** The custom container name if the client knew one (e.g. renamed chest), else {@code null}. */
	public String getCustomName() {
		return customName;
	}

	public void setCustomName(String customName) {
		this.customName = customName;
	}

	/** Unmodifiable view of the item counts. */
	public Map<String, Integer> getItems() {
		return Collections.unmodifiableMap(items);
	}

	/** Replaces the whole content snapshot. */
	public void setItems(Map<String, Integer> newItems) {
		items.clear();
		if (newItems != null) {
			for (Map.Entry<String, Integer> entry : newItems.entrySet()) {
				if (entry.getKey() != null && entry.getValue() != null && entry.getValue() > 0) {
					items.put(entry.getKey(), entry.getValue());
				}
			}
		}
	}

	public void putItem(String itemId, int count) {
		if (itemId == null) {
			return;
		}
		if (count <= 0) {
			items.remove(itemId);
		} else {
			items.merge(itemId, count, Integer::sum);
		}
	}

	/** The amount of a single item inside this storage. */
	public int countOf(String itemId) {
		return items.getOrDefault(itemId, 0);
	}

	/** Total amount of all items in this storage. */
	public int totalItemCount() {
		int sum = 0;
		for (int value : items.values()) {
			sum += value;
		}
		return sum;
	}

	/** Number of distinct item stacks/entries. */
	public int distinctItemCount() {
		return items.size();
	}

	/** All positions this storage occupies (one or two for double chests). */
	public List<BlockPosData> getPositions() {
		List<BlockPosData> positions = new ArrayList<>(2);
		positions.add(pos);
		if (secondaryPos != null) {
			positions.add(secondaryPos);
		}
		return positions;
	}

	/**
	 * Centre of the storage in world space, used for markers and distances. For double chests this
	 * is the point between both halves (+0.5 on one axis), for single containers the block centre.
	 */
	public double[] getCenter() {
		if (secondaryPos == null) {
			return new double[] {pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5};
		}
		double cx = (pos.x() + secondaryPos.x()) / 2.0 + 0.5;
		double cy = (pos.y() + secondaryPos.y()) / 2.0 + 0.5;
		double cz = (pos.z() + secondaryPos.z()) / 2.0 + 0.5;
		return new double[] {cx, cy, cz};
	}

	/** Whether the given block position belongs to this storage. */
	public boolean containsPosition(BlockPosData candidate) {
		return pos.equals(candidate) || (secondaryPos != null && secondaryPos.equals(candidate));
	}

	/**
	 * Copies all gameplay relevant fields from another entry. Keeps the id stable which is what
	 * makes "update instead of duplicate" work for double chests.
	 */
	public void copyFrom(ChestData other) {
		this.type = other.type;
		this.blockId = other.blockId;
		this.dimension = other.dimension;
		this.pos = other.pos;
		this.secondaryPos = other.secondaryPos;
		this.slotCount = other.slotCount;
		this.lastScanned = other.lastScanned;
		this.customName = other.customName;
		this.scanCount = other.scanCount;
		this.items.clear();
		this.items.putAll(other.items);
	}

	/** Compact debug representation. */
	@Override
	public String toString() {
		return type.getId() + "@" + pos.format() + " (" + items.size() + " items)";
	}

	/** Convenience for tests and the database. */
	public static String buildId(String dimension, BlockPosData pos) {
		return dimension + "|" + pos.x() + "|" + pos.y() + "|" + pos.z();
	}

	public Collection<String> itemIds() {
		return Collections.unmodifiableSet(items.keySet());
	}
}
