package com.nort8985.chestfound.navigation;

import com.nort8985.chestfound.data.BlockPosData;
import com.nort8985.chestfound.data.ChestData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps the set of active chest waypoints.
 *
 * <p>Pure Java on purpose: markers are plain data, rendering happens in the client layer. The
 * manager enforces a hard limit so a user cannot spam markers and tank the frame rate.
 */
public final class WaypointManager {
	public static final int MAX_WAYPOINTS = 16;

	private final Map<String, ChestFoundWaypoint> waypoints = new LinkedHashMap<>();
	private boolean visible = true;

	public WaypointManager() {
	}

	/** Adds or replaces a waypoint for a storage. Returns the waypoint, or {@code null} when full. */
	public ChestFoundWaypoint track(ChestData storage) {
		if (storage == null) {
			return null;
		}
		ChestFoundWaypoint existing = waypoints.get(storage.getId());
		if (existing != null) {
			existing.update(storage);
			return existing;
		}
		if (waypoints.size() >= MAX_WAYPOINTS) {
			return null;
		}
		ChestFoundWaypoint waypoint = new ChestFoundWaypoint(storage);
		waypoints.put(storage.getId(), waypoint);
		return waypoint;
	}

	/** Marks a waypoint as the one the HUD navigates to (only one at a time). */
	public void focus(String storageId) {
		for (ChestFoundWaypoint waypoint : waypoints.values()) {
			waypoint.setFocused(waypoint.getStorageId().equals(storageId));
		}
	}

	public ChestFoundWaypoint get(String storageId) {
		return waypoints.get(storageId);
	}

	public boolean isTracked(String storageId) {
		return waypoints.containsKey(storageId);
	}

	public boolean remove(String storageId) {
		return waypoints.remove(storageId) != null;
	}

	public void clear() {
		waypoints.clear();
	}

	public int size() {
		return waypoints.size();
	}

	public boolean isFull() {
		return waypoints.size() >= MAX_WAYPOINTS;
	}

	public boolean isVisible() {
		return visible;
	}

	public void setVisible(boolean visible) {
		this.visible = visible;
	}

	public boolean toggleVisible() {
		visible = !visible;
		return visible;
	}

	public Collection<ChestFoundWaypoint> all() {
		return List.copyOf(waypoints.values());
	}

	/** The waypoint the HUD currently navigates to, or {@code null}. */
	public ChestFoundWaypoint focused() {
		for (ChestFoundWaypoint waypoint : waypoints.values()) {
			if (waypoint.isFocused()) {
				return waypoint;
			}
		}
		return null;
	}

	/** Waypoints of one dimension (markers are never drawn across dimensions). */
	public List<ChestFoundWaypoint> inDimension(String dimension) {
		List<ChestFoundWaypoint> result = new ArrayList<>();
		for (ChestFoundWaypoint waypoint : waypoints.values()) {
			if (waypoint.getDimension().equals(dimension)) {
				result.add(waypoint);
			}
		}
		return result;
	}

	/**
	 * Refreshes position and label data after the database changed.
	 *
	 * @param storages the current snapshot of the database
	 * @param dropMissing whether waypoints of deleted storages should be removed
	 */
	public void refresh(Collection<ChestData> storages, boolean dropMissing) {
		Map<String, ChestData> byId = new LinkedHashMap<>();
		for (ChestData storage : storages) {
			byId.put(storage.getId(), storage);
		}
		if (dropMissing) {
			waypoints.keySet().removeIf(id -> !byId.containsKey(id));
		}
		for (ChestFoundWaypoint waypoint : waypoints.values()) {
			ChestData storage = byId.get(waypoint.getStorageId());
			if (storage != null) {
				waypoint.update(storage);
			}
		}
	}

	/** Centre of the tracked storage (marker anchor for double chests sits between both halves). */
	public static double[] centerOf(ChestData storage) {
		return storage.getCenter();
	}

	public static BlockPosData mainPos(ChestData storage) {
		return storage.getPos();
	}
}
