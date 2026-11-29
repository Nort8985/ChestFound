package com.nort8985.chestsearch.search;

import com.nort8985.chestsearch.data.ChestData;

import java.util.EnumSet;
import java.util.Set;

/**
 * A set of optional constraints applied to search hits and to the storage list.
 *
 * <p>Immutable and cheap to copy — the GUI keeps one instance and replaces it when a toggle changes,
 * which invalidates the cached result set.
 */
public final class SearchFilter {
	private final Set<SortMode> ignoredUnused;
	private final SortMode sortMode;
	private final boolean onlyLoadedChunks;
	private final boolean onlyWithItem;
	private final Set<com.nort8985.chestsearch.data.StorageType> types;
	private final String dimension;

	private SearchFilter(SortMode sortMode, boolean onlyLoadedChunks, boolean onlyWithItem,
			Set<com.nort8985.chestsearch.data.StorageType> types, String dimension) {
		this.sortMode = sortMode;
		this.onlyLoadedChunks = onlyLoadedChunks;
		this.onlyWithItem = onlyWithItem;
		this.types = types;
		this.dimension = dimension;
		this.ignoredUnused = EnumSet.noneOf(SortMode.class);
	}

	public static SearchFilter defaults() {
		return new SearchFilter(SortMode.COUNT, false, false, Set.of(), null);
	}

	public SearchFilter withSortMode(SortMode mode) {
		return new SearchFilter(mode == null ? SortMode.COUNT : mode, onlyLoadedChunks, onlyWithItem, types, dimension);
	}

	public SearchFilter withOnlyLoadedChunks(boolean value) {
		return new SearchFilter(sortMode, value, onlyWithItem, types, dimension);
	}

	public SearchFilter withOnlyWithItem(boolean value) {
		return new SearchFilter(sortMode, onlyLoadedChunks, value, types, dimension);
	}

	public SearchFilter withTypes(Set<com.nort8985.chestsearch.data.StorageType> newTypes) {
		return new SearchFilter(sortMode, onlyLoadedChunks, onlyWithItem,
				newTypes == null ? Set.of() : Set.copyOf(newTypes), dimension);
	}

	public SearchFilter withDimension(String dimension) {
		return new SearchFilter(sortMode, onlyLoadedChunks, onlyWithItem, types, dimension);
	}

	public SortMode getSortMode() {
		return sortMode;
	}

	public boolean isOnlyLoadedChunks() {
		return onlyLoadedChunks;
	}

	public boolean isOnlyWithItem() {
		return onlyWithItem;
	}

	public Set<com.nort8985.chestsearch.data.StorageType> getTypes() {
		return types;
	}

	/** The dimension filter, or {@code null} for "current dimension only is applied elsewhere". */
	public String getDimension() {
		return dimension;
	}

	public boolean hasTypeFilter() {
		return !types.isEmpty();
	}

	/** Whether a storage passes the type / dimension constraints (chunk state is checked elsewhere). */
	public boolean accepts(ChestData entry) {
		if (entry == null) {
			return false;
		}
		if (!entry.getType().isSearchable()) {
			return false;
		}
		if (hasTypeFilter() && !types.contains(entry.getType())) {
			return false;
		}
		return dimension == null || dimension.equals(entry.getDimension());
	}

	/** Sorting of results. */
	public enum SortMode {
		COUNT("count"),
		DISTANCE("distance"),
		TYPE("type"),
		COORDINATES("coordinates"),
		NAME("name"),
		LAST_SCANNED("last_scanned");

		private final String id;

		SortMode(String id) {
			this.id = id;
		}

		public String getId() {
			return id;
		}

		public static SortMode byId(String id) {
			for (SortMode mode : values()) {
				if (mode.id.equalsIgnoreCase(id)) {
					return mode;
				}
			}
			return COUNT;
		}
	}
}
