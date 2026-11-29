package com.nort8985.chestsearch.search;

import com.nort8985.chestsearch.data.ChestData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Precomputed, read-only search structure built from a database snapshot.
 *
 * <p>Building the index is O(entries x items) and happens only when the database revision changes
 * (i.e. after a container was scanned, an import or a reset) — never per frame and never per
 * keystroke. A keystroke only runs {@link #findMatchingItems(SearchQuery)} over the distinct item
 * ids, which is a few thousand substring checks at most.
 *
 * <p>All strings inside are lowercase so matching does not allocate.
 */
public final class SearchIndex {
	private final Map<String, IndexedItem> itemsById;
	private final List<IndexedItem> allItems;
	private final List<ChestData> storages;
	private final long revision;

	private SearchIndex(Map<String, IndexedItem> itemsById, List<IndexedItem> allItems, List<ChestData> storages,
			long revision) {
		this.itemsById = itemsById;
		this.allItems = allItems;
		this.storages = storages;
		this.revision = revision;
	}

	public static SearchIndex empty(long revision) {
		return new SearchIndex(Map.of(), List.of(), List.of(), revision);
	}

	/** Builds an index from a snapshot. Name resolution happens here, once per item id. */
	public static SearchIndex build(List<ChestData> snapshot, ItemNameResolver nameResolver, long revision) {
		Map<String, IndexedItem> byId = new LinkedHashMap<>();
		Map<String, List<ChestData>> occurrences = new HashMap<>();
		List<ChestData> storages = new ArrayList<>(snapshot);

		for (ChestData entry : storages) {
			if (!entry.getType().isSearchable()) {
				continue;
			}
			for (Map.Entry<String, Integer> item : entry.getItems().entrySet()) {
				occurrences.computeIfAbsent(item.getKey(), key -> new ArrayList<>(4)).add(entry);
			}
		}

		List<IndexedItem> all = new ArrayList<>(occurrences.size());
		for (Map.Entry<String, List<ChestData>> e : occurrences.entrySet()) {
			String itemId = e.getKey();
			ItemNameResolver.ResolvedName name = nameResolver == null
					? new ItemNameResolver.ResolvedName(itemId, ItemNameResolver.prettify(itemId),
							ItemNameResolver.prettify(itemId), false)
					: nameResolver.resolve(itemId);
			IndexedItem item = new IndexedItem(itemId,
					itemId,
					name.displayName().toLowerCase(Locale.ROOT),
					name.englishName().toLowerCase(Locale.ROOT),
					name.localized(),
					List.copyOf(e.getValue()));
			byId.put(itemId, item);
			all.add(item);
		}
		all.sort((a, b) -> a.itemId.compareTo(b.itemId));
		return new SearchIndex(Collections.unmodifiableMap(byId), List.copyOf(all), List.copyOf(storages), revision);
	}

	public long getRevision() {
		return revision;
	}

	/** All storages of the snapshot (immutable). */
	public List<ChestData> getStorages() {
		return storages;
	}

	public List<IndexedItem> getAllItems() {
		return allItems;
	}

	public IndexedItem getItem(String itemId) {
		return itemId == null ? null : itemsById.get(itemId);
	}

	public int getItemCount() {
		return allItems.size();
	}

	public int getStorageCount() {
		return storages.size();
	}

	/**
	 * Finds all items whose id, English or localized name contains every token of the query.
	 * An empty query matches everything (the GUI then shows a storage/category overview).
	 */
	public List<IndexedItem> findMatchingItems(SearchQuery query) {
		if (query == null || query.isEmpty()) {
			return allItems;
		}
		List<String> tokens = query.tokens();
		List<IndexedItem> matches = new ArrayList<>();
		for (IndexedItem item : allItems) {
			if (item.matches(tokens)) {
				matches.add(item);
			}
		}
		return matches;
	}

	/** Searchable item with precomputed lowercase haystacks. */
	public static final class IndexedItem {
		private final String itemId;
		private final String lowerId;
		private final String lowerDisplay;
		private final String lowerEnglish;
		private final boolean localized;
		private final List<ChestData> storages;

		IndexedItem(String itemId, String lowerId, String lowerDisplay, String lowerEnglish, boolean localized,
				List<ChestData> storages) {
			this.itemId = itemId;
			this.lowerId = lowerId;
			this.lowerDisplay = lowerDisplay;
			this.lowerEnglish = lowerEnglish;
			this.localized = localized;
			this.storages = storages;
		}

		public String getItemId() {
			return itemId;
		}

		public String getDisplayName() {
			return lowerDisplay;
		}

		public boolean isLocalized() {
			return localized;
		}

		/** Storages containing this item. */
		public List<ChestData> getStorages() {
			return storages;
		}

		/** Total amount of this item over all known storages. */
		public int totalCount() {
			int sum = 0;
			for (ChestData entry : storages) {
				sum += entry.countOf(itemId);
			}
			return sum;
		}

		boolean matches(List<String> tokens) {
			for (String token : tokens) {
				if (!matchesToken(token)) {
					return false;
				}
			}
			return true;
		}

		private boolean matchesToken(String token) {
			return lowerId.contains(token) || lowerDisplay.contains(token) || lowerEnglish.contains(token);
		}

		@Override
		public String toString() {
			return itemId;
		}
	}
}
