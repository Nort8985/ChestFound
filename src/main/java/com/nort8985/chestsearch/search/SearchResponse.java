package com.nort8985.chestsearch.search;

import java.util.List;
import java.util.Map;

/**
 * The immutable outcome of one search: hits, aggregated totals and per-item statistics.
 *
 * <p>A single instance is produced per query and cached by {@link SearchManager} so that screen
 * rendering never triggers a rebuild.
 */
public final class SearchResponse {
	/** Detail level used by the storage-list tab (no per-item aggregation needed). */
	public record ItemSummary(String itemId, int totalCount, int storageCount) {
	}

	private final SearchQuery query;
	private final List<SearchResult> results;
	private final Map<String, ItemSummary> itemTotals;
	private final int totalCount;
	private final int totalStorages;
	private final int totalItems;
	private final long buildTimeNanos;
	private final boolean truncated;

	public SearchResponse(SearchQuery query, List<SearchResult> results, Map<String, ItemSummary> itemTotals,
			int totalCount, int totalStorages, int totalItems, long buildTimeNanos, boolean truncated) {
		this.query = query;
		this.results = results;
		this.itemTotals = itemTotals;
		this.totalCount = totalCount;
		this.totalStorages = totalStorages;
		this.totalItems = totalItems;
		this.buildTimeNanos = buildTimeNanos;
		this.truncated = truncated;
	}

	public static SearchResponse empty(SearchQuery query) {
		return new SearchResponse(query, List.of(), Map.of(), 0, 0, 0, 0L, false);
	}

	public SearchQuery getQuery() {
		return query;
	}

	/** Hits, already filtered and sorted. Immutable. */
	public List<SearchResult> getResults() {
		return results;
	}

	/** Per-item aggregates: total amount and number of storages per matching item id. */
	public Map<String, ItemSummary> getItemTotals() {
		return itemTotals;
	}

	/** Total amount of the item(s) across all hits. */
	public int getTotalCount() {
		return totalCount;
	}

	/** Number of distinct storages that contain at least one hit. */
	public int getTotalStorages() {
		return totalStorages;
	}

	/** Number of hit rows (a storage can appear once per matched item). */
	public int getTotalItems() {
		return totalItems;
	}

	public boolean isTruncated() {
		return truncated;
	}

	public long getBuildTimeNanos() {
		return buildTimeNanos;
	}

	public boolean isEmpty() {
		return results.isEmpty();
	}
}
