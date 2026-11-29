package com.nort8985.chestsearch.config;

import com.nort8985.chestsearch.data.StorageType;
import com.nort8985.chestsearch.search.SearchFilter;

import java.util.EnumSet;
import java.util.Set;


/**
 * User configuration of ChestSearch. Persisted as {@code config/chestsearch/config.json}.
 *
 * <p>The class is a plain mutable bean on purpose: it is written rarely (when the player changes a
 * setting) and read on the client thread only. Fields are simple so the JSON stays human editable.
 */
public final class ChestSearchConfig {
	/** Master switch for automatic container scanning. */
	public boolean scanEnabled = true;

	/** Save the database automatically after every change (debounced). */
	public boolean autoSave = true;

	/** Seconds of inactivity before an automatic save is performed. */
	public int autoSaveDelaySeconds = 8;

	/** Whether markers (waypoints) are rendered in the world. */
	public boolean waypointsEnabled = true;

	/** Maximum distance in blocks at which markers are drawn. 0 = no limit. */
	public int waypointMaxDistance = 256;

	/** Whether a name/distance label is drawn next to each marker. */
	public boolean waypointLabels = true;

	/** Default sort mode of the search window. */
	public String defaultSortMode = SearchFilter.SortMode.COUNT.getId();

	/** Whether the "inventory button" is shown in the player inventory. */
	public boolean showInventoryButton = true;

	/** Whether to remember the size of the search window between sessions (see {@code lastWindow*}). */
	public boolean rememberWindowSize = true;

	public int lastWindowWidth = 320;

	public int lastWindowHeight = 232;

	/** Storage types that are disabled by the user (never scanned). */
	public Set<String> disabledTypes = new java.util.HashSet<>();

	/** Types currently disabled in the filter UI (persisted). */
	public Set<StorageType> getDisabledStorageTypes() {
		Set<StorageType> result = EnumSet.noneOf(StorageType.class);
		if (disabledTypes == null) {
			return result;
		}
		for (String id : disabledTypes) {
			result.add(StorageType.byId(id));
		}
		return result;
	}

	/** Whether a storage type may be scanned and stored. */
	public boolean isScanAllowed(StorageType type) {
		return type != null && !getDisabledStorageTypes().contains(type);
	}
}
