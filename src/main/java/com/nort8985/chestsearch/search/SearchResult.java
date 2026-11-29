package com.nort8985.chestsearch.search;

import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.data.StorageType;

/**
 * One hit of the search engine: an item in a specific storage.
 *
 * <p>Instances are immutable value objects produced by {@link SearchManager}. They hold only the
 * data needed for rendering, so the GUI never has to touch the database while drawing.
 */
public final class SearchResult {
	private final String storageId;
	private final String itemId;
	private final int count;
	private final StorageType storageType;
	private final String containerName;
	private final String dimension;
	private final BlockPosData pos;
	private final BlockPosData secondaryPos;
	private final long lastScanned;
	private final boolean loaded;
	private final double distanceSq;
	private final boolean currentDimension;

	public SearchResult(String storageId, String itemId, int count, StorageType storageType, String containerName,
			String dimension, BlockPosData pos, BlockPosData secondaryPos, long lastScanned, boolean loaded,
			double distanceSq, boolean currentDimension) {
		this.storageId = storageId;
		this.itemId = itemId;
		this.count = count;
		this.storageType = storageType;
		this.containerName = containerName;
		this.dimension = dimension;
		this.pos = pos;
		this.secondaryPos = secondaryPos;
		this.lastScanned = lastScanned;
		this.loaded = loaded;
		this.distanceSq = distanceSq;
		this.currentDimension = currentDimension;
	}

	public String getStorageId() {
		return storageId;
	}

	public String getItemId() {
		return itemId;
	}

	public int getCount() {
		return count;
	}

	public StorageType getStorageType() {
		return storageType;
	}

	/** Display name of the storage ("Сундук" / custom name). */
	public String getContainerName() {
		return containerName;
	}

	public String getDimension() {
		return dimension;
	}

	public BlockPosData getPos() {
		return pos;
	}

	public BlockPosData getSecondaryPos() {
		return secondaryPos;
	}

	public long getLastScanned() {
		return lastScanned;
	}

	/** Whether the chunk containing this storage is currently loaded on the client. */
	public boolean isLoaded() {
		return loaded;
	}

	/** Whether the storage lives in the dimension the player is currently in. */
	public boolean isCurrentDimension() {
		return currentDimension;
	}

	public double getDistanceSq() {
		return distanceSq;
	}

	public double getDistance() {
		return Math.sqrt(distanceSq);
	}

	/** A short status string for the result list. */
	public String statusKey() {
		if (!currentDimension) {
			return "other_dimension";
		}
		return loaded ? "loaded" : "unloaded";
	}

	@Override
	public String toString() {
		return itemId + " x" + count + " @ " + pos.format();
	}

	/** Helper used by the search manager when building results. */
	public static SearchResult of(ChestData entry, String itemId, int count, String containerName,
			boolean loaded, double distanceSq, boolean currentDimension) {
		return new SearchResult(entry.getId(), itemId, count, entry.getType(), containerName, entry.getDimension(),
				entry.getPos(), entry.getSecondaryPos(), entry.getLastScanned(), loaded, distanceSq, currentDimension);
	}
}
