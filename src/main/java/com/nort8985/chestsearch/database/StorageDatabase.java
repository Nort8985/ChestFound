package com.nort8985.chestsearch.database;

import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.data.StorageType;
import com.nort8985.chestsearch.data.WorldIdentifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;

/**
 * In-memory index of all known storages of one world.
 *
 * <p>Threading model: the database is accessed from the client thread (scanner, GUI) and from the
 * background I/O executor (save/load, search index building). A {@link ReentrantReadWriteLock}
 * guards the entry maps; readers never block each other, writers are rare because entries are only
 * updated when a container is actually opened.
 *
 * <p>Duplicate handling: entries are keyed by their {@link ChestData#getId() id} <em>and</em> by
 * every occupied block position of their dimension. When a position is already known the existing
 * entry is updated instead of creating a new one, which is what keeps double chests from appearing
 * twice.
 *
 * <p>Change tracking: {@link #getRevision()} is incremented on every mutation so higher layers can
 * cheaply decide whether a cached search index is stale.
 */
public final class StorageDatabase {
	private final WorldIdentifier world;
	private final Map<String, ChestData> byId = Collections.synchronizedMap(new LinkedHashMap<>());
	/** dimension + "|" + pos -> id, used for de-duplication on scan. */
	private final Map<String, String> byPosition = Collections.synchronizedMap(new HashMap<>());
	private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
	private volatile long revision;
	private volatile boolean dirty;

	public StorageDatabase(WorldIdentifier world) {
		this.world = Objects.requireNonNull(world, "world");
	}

	public WorldIdentifier getWorld() {
		return world;
	}

	/** Monotonically increasing version number of the data. */
	public long getRevision() {
		return revision;
	}

	/** Whether there are unsaved changes. */
	public boolean isDirty() {
		return dirty;
	}

	/** Marks the current state as saved. */
	public void clearDirty() {
		dirty = false;
	}

	/** Number of known storages. */
	public int size() {
		return byId.size();
	}

	public boolean isEmpty() {
		return byId.isEmpty();
	}

	/** Immutable snapshot of all entries. Safe to iterate from any thread. */
	public List<ChestData> snapshot() {
		lock.readLock().lock();
		try {
			return new ArrayList<>(byId.values());
		} finally {
			lock.readLock().unlock();
		}
	}

	public ChestData getById(String id) {
		if (id == null) {
			return null;
		}
		lock.readLock().lock();
		try {
			return byId.get(id);
		} finally {
			lock.readLock().unlock();
		}
	}

	/** Finds the entry occupying a given block position in a given dimension. */
	public ChestData findByPosition(String dimension, BlockPosData pos) {
		if (dimension == null || pos == null) {
			return null;
		}
		lock.readLock().lock();
		try {
			String id = byPosition.get(positionKey(dimension, pos));
			return id == null ? null : byId.get(id);
		} finally {
			lock.readLock().unlock();
		}
	}

	/** All entries of one dimension. */
	public List<ChestData> inDimension(String dimension) {
		List<ChestData> result = new ArrayList<>();
		lock.readLock().lock();
		try {
			for (ChestData entry : byId.values()) {
				if (Objects.equals(entry.getDimension(), dimension)) {
					result.add(entry);
				}
			}
		} finally {
			lock.readLock().unlock();
		}
		return result;
	}

	/** Inserts or replaces an entry and re-registers its positions. */
	public void put(ChestData entry) {
		if (entry == null) {
			return;
		}
		lock.writeLock().lock();
		try {
			ChestData previous = byId.put(entry.getId(), entry);
			if (previous != null) {
				unregisterPositions(previous);
			}
			registerPositions(entry);
			dirty = true;
			revision++;
		} finally {
			lock.writeLock().unlock();
		}
	}

	/** Removes an entry by id. */
	public boolean remove(String id) {
		lock.writeLock().lock();
		try {
			ChestData removed = byId.remove(id);
			if (removed == null) {
				return false;
			}
			unregisterPositions(removed);
			dirty = true;
			revision++;
			return true;
		} finally {
			lock.writeLock().unlock();
		}
	}

	/** Removes everything. */
	public void clear() {
		lock.writeLock().lock();
		try {
			byId.clear();
			byPosition.clear();
			dirty = true;
			revision++;
		} finally {
			lock.writeLock().unlock();
		}
	}

	/** Bulk insert used when loading a file. Replaces the whole content. */
	public void replaceAll(Collection<ChestData> entries) {
		lock.writeLock().lock();
		try {
			byId.clear();
			byPosition.clear();
			for (ChestData entry : entries) {
				if (entry == null || entry.getId() == null) {
					continue;
				}
				// Drop duplicate ids (should not happen, but corrupted files exist).
				byId.put(entry.getId(), entry);
			}
			// Rebuild the position index from the final set so stale positions cannot survive.
			for (ChestData entry : byId.values()) {
				registerPositions(entry);
			}
			revision++;
		} finally {
			lock.writeLock().unlock();
		}
	}

	/**
	 * Returns the entry occupying any of the given positions, or {@code null}.
	 * Used by the scanner before creating a new entry.
	 */
	public ChestData findExisting(String dimension, List<BlockPosData> positions) {
		lock.readLock().lock();
		try {
			for (BlockPosData pos : positions) {
				String id = byPosition.get(positionKey(dimension, pos));
				if (id != null) {
					ChestData entry = byId.get(id);
					if (entry != null) {
						return entry;
					}
				}
			}
			return null;
		} finally {
			lock.readLock().unlock();
		}
	}

	/**
	 * Removes entries whose block no longer exists in the world. The callback is invoked on the
	 * client thread only, the world is never touched here.
	 */
	public int removeWhere(Consumer<ChestData> inspector, java.util.function.Predicate<ChestData> predicate) {
		List<ChestData> toRemove = new ArrayList<>();
		for (ChestData entry : snapshot()) {
			if (inspector != null) {
				inspector.accept(entry);
			}
			if (predicate.test(entry)) {
				toRemove.add(entry);
			}
		}
		for (ChestData entry : toRemove) {
			remove(entry.getId());
		}
		return toRemove.size();
	}

	/** Counts entries per storage type; useful for the storage list header. */
	public Map<StorageType, Integer> countsByType() {
		Map<StorageType, Integer> counts = new LinkedHashMap<>();
		lock.readLock().lock();
		try {
			for (ChestData entry : byId.values()) {
				counts.merge(entry.getType(), 1, Integer::sum);
			}
		} finally {
			lock.readLock().unlock();
		}
		return counts;
	}

	private void registerPositions(ChestData entry) {
		for (BlockPosData pos : entry.getPositions()) {
			byPosition.put(positionKey(entry.getDimension(), pos), entry.getId());
		}
	}

	private void unregisterPositions(ChestData entry) {
		for (BlockPosData pos : entry.getPositions()) {
			String key = positionKey(entry.getDimension(), pos);
			String current = byPosition.get(key);
			if (current != null && current.equals(entry.getId())) {
				byPosition.remove(key);
			}
		}
	}

	private static String positionKey(String dimension, BlockPosData pos) {
		return dimension + "|" + pos.x() + "|" + pos.y() + "|" + pos.z();
	}

	/**
	 * Rebuilds the position index; called after bulk edits (import) to make sure the de-duplication
	 * index matches the entry set.
	 */
	public void reindex() {
		lock.writeLock().lock();
		try {
			byPosition.clear();
			for (ChestData entry : byId.values()) {
				registerPositions(entry);
			}
			revision++;
		} finally {
			lock.writeLock().unlock();
		}
	}
}
