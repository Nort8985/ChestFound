package com.nort8985.chestsearch.search;

import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.database.StorageDatabase;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Turns a {@link SearchQuery} plus {@link SearchFilter} into a {@link SearchResponse}.
 *
 * <p>Responsibilities:
 * <ul>
 *     <li>keep a cached {@link SearchIndex} that is rebuilt only when the database revision changes;</li>
 *     <li>cache the last response so a screen can re-render without recomputing anything;</li>
 *     <li>apply the "loaded chunk" and dimension rules and produce aggregated totals.</li>
 * </ul>
 *
 * <p>Chunk state and player position are supplied through a {@link QueryContext} so this class
 * stays free of Minecraft imports and can be unit tested.
 */
public final class SearchManager {
	/** Everything the search needs to know about the current client state. */
	public interface QueryContext {
		/** Whether the chunk containing the position is loaded on the client. */
		boolean isChunkLoaded(String dimension, BlockPosData pos);

		/** The dimension the player is currently in, or {@code null}. */
		String currentDimension();

		/** Squared distance from the player to a position, or {@link Double#MAX_VALUE}. */
		double distanceSq(String dimension, BlockPosData pos);

		/** Player position bucket (chunk coordinates) used to invalidate distance caches. */
		default long positionBucket() {
			return 0L;
		}
	}

	/** Context used when no world is loaded. */
	public static final QueryContext NO_WORLD = new QueryContext() {
		@Override
		public boolean isChunkLoaded(String dimension, BlockPosData pos) {
			return false;
		}

		@Override
		public String currentDimension() {
			return null;
		}

		@Override
		public double distanceSq(String dimension, BlockPosData pos) {
			return Double.MAX_VALUE;
		}
	};

	/** Hard cap to keep the GUI responsive with pathological databases. */
	public static final int MAX_RESULTS = 4000;

	private final ItemNameResolver nameResolver;
	private volatile SearchIndex index = SearchIndex.empty(-1L);
	private volatile long indexRevision = Long.MIN_VALUE;
	private volatile StorageDatabase indexedDatabase;

	private String cachedKey;
	private SearchResponse cachedResponse;

	public SearchManager(ItemNameResolver nameResolver) {
		this.nameResolver = Objects.requireNonNull(nameResolver, "nameResolver");
	}

	public ItemNameResolver getNameResolver() {
		return nameResolver;
	}

	/** Drops caches; call after a language switch or when a name provider changes. */
	public synchronized void invalidateNames() {
		this.indexRevision = Long.MIN_VALUE;
		this.cachedKey = null;
		this.cachedResponse = null;
	}

	/** Returns an up-to-date index for the database. */
	public SearchIndex getIndex(StorageDatabase database) {
		if (database == null) {
			return SearchIndex.empty(-1L);
		}
		long revision = database.getRevision();
		SearchIndex current = index;
		if (indexedDatabase == database && indexRevision == revision && current.getRevision() == revision) {
			return current;
		}
		synchronized (this) {
			if (indexedDatabase == database && indexRevision == revision && index.getRevision() == revision) {
				return index;
			}
			SearchIndex rebuilt = SearchIndex.build(database.snapshot(), nameResolver, revision);
			index = rebuilt;
			indexRevision = revision;
			indexedDatabase = database;
			cachedKey = null;
			cachedResponse = null;
			return rebuilt;
		}
	}

	/** Column the result list is sorted by. */
	public enum SortKey {
		COUNT,
		DISTANCE,
		TYPE,
		COORDINATES,
		NAME,
		LAST_SCANNED
	}

	public static SortKey sortKeyOf(SearchFilter.SortMode mode) {
		if (mode == null) {
			return SortKey.COUNT;
		}
		return switch (mode) {
			case COUNT -> SortKey.COUNT;
			case DISTANCE -> SortKey.DISTANCE;
			case TYPE -> SortKey.TYPE;
			case COORDINATES -> SortKey.COORDINATES;
			case NAME -> SortKey.NAME;
			case LAST_SCANNED -> SortKey.LAST_SCANNED;
		};
	}

	/**
	 * Runs a search (or returns the cached result when nothing changed).
	 *
	 * @param database the database (may be {@code null} when no world is loaded)
	 * @param query    the parsed query
	 * @param filter   the active filter
	 * @param context  client state used for chunk / distance rules
	 */
	public synchronized SearchResponse search(StorageDatabase database, SearchQuery query, SearchFilter filter,
			QueryContext context) {
		if (database == null) {
			return SearchResponse.empty(query);
		}
		SearchFilter effectiveFilter = filter == null ? SearchFilter.defaults() : filter;
		SearchQuery effectiveQuery = query == null ? SearchQuery.empty() : query;
		QueryContext effectiveContext = context == null ? NO_WORLD : context;

		SearchIndex currentIndex = getIndex(database);

		// The cache key has to include everything that influences the result. Chunk-load state
		// changes rarely (only on chunk boundary crossings) and is compared by a cheap counter,
		// so it is safe to include the loaded-storage count in the key.
		String key = buildCacheKey(currentIndex, effectiveQuery, effectiveFilter, effectiveContext);
		if (key.equals(cachedKey) && cachedResponse != null) {
			return cachedResponse;
		}

		long start = System.nanoTime();
		SearchResponse response = compute(currentIndex, effectiveQuery, effectiveFilter, effectiveContext, start);
		cachedKey = key;
		cachedResponse = response;
		return response;
	}

	private String buildCacheKey(SearchIndex currentIndex, SearchQuery query, SearchFilter filter,
			QueryContext context) {
		StringBuilder sb = new StringBuilder(64);
		sb.append(currentIndex.getRevision()).append('|')
				.append(query.raw()).append('|')
				.append(filter.getSortMode().getId()).append('|')
				.append(filter.isOnlyLoadedChunks()).append(filter.isOnlyWithItem()).append('|')
				.append(filter.hasTypeFilter() ? filter.getTypes().hashCode() : 0).append('|')
				.append(context.currentDimension()).append('|')
				.append(nameResolver.getGeneration()).append('|')
				.append(indexedDatabase == null ? 0 : indexedDatabase.size());
		// Player position only influences distance sorting. It is bucketed to 16-block cells so the
		// key stays stable while the player moves inside a chunk and the cached response is reused.
		sb.append('|').append(filter.getSortMode() == SearchFilter.SortMode.DISTANCE
				? context.positionBucket()
				: 0L);
		return sb.toString();
	}

	private SearchResponse compute(SearchIndex currentIndex, SearchQuery query, SearchFilter filter,
			QueryContext context, long start) {
		List<SearchIndex.IndexedItem> matchedItems = currentIndex.findMatchingItems(query);
		if (matchedItems.isEmpty()) {
			return SearchResponse.empty(query);
		}

		String currentDimension = context.currentDimension();
		List<SearchResult> results = new ArrayList<>(Math.min(MAX_RESULTS, 256));
		Map<String, ItemAggregate> totals = new HashMap<>();
		Map<String, String> containerNames = new HashMap<>();
		Map<String, Integer> distinctStorages = new HashMap<>();
		boolean truncated = false;
		int totalCount = 0;

		outer:
		for (SearchIndex.IndexedItem item : matchedItems) {
			for (ChestData storage : item.getStorages()) {
				if (!filter.accepts(storage)) {
					continue;
				}
				boolean sameDimension = Objects.equals(storage.getDimension(), currentDimension);
				boolean loaded = sameDimension && context.isChunkLoaded(storage.getDimension(), storage.getPos());
				if (filter.isOnlyLoadedChunks() && !loaded) {
					continue;
				}
				int count = storage.countOf(item.getItemId());
				if (count <= 0) {
					continue;
				}
				if (results.size() >= MAX_RESULTS) {
					truncated = true;
					break outer;
				}
				double distance = sameDimension ? context.distanceSq(storage.getDimension(), storage.getPos()) : Double.MAX_VALUE;
				String containerName = containerNames.computeIfAbsent(storage.getId(),
						id -> com.nort8985.chestsearch.search.ContainerNaming.describe(storage));
				results.add(SearchResult.of(storage, item.getItemId(), count, containerName, loaded, distance, sameDimension));
				totalCount += count;
				totals.computeIfAbsent(item.getItemId(), k -> new ItemAggregate()).add(storage.getId(), count);
				distinctStorages.merge(storage.getId(), 1, Integer::sum);
			}
		}

		Map<String, SearchResponse.ItemSummary> summary = new LinkedHashMap<>();
		totals.entrySet().stream()
				.sorted((a, b) -> Integer.compare(b.getValue().count, a.getValue().count))
				.forEach(e -> summary.put(e.getKey(), new SearchResponse.ItemSummary(e.getKey(),
						e.getValue().count, e.getValue().storageIds.size())));

		sort(results, filter.getSortMode());
		int storageCount = distinctStorages.size();
		long elapsed = System.nanoTime() - start;
		return new SearchResponse(query, List.copyOf(results), summary, totalCount, storageCount, results.size(),
				elapsed, truncated);
	}

	private void sort(List<SearchResult> results, SearchFilter.SortMode mode) {
		Comparator<SearchResult> comparator = switch (sortKeyOf(mode)) {
			case COUNT -> Comparator.comparingInt(SearchResult::getCount).reversed();
			case DISTANCE -> Comparator.comparingDouble(SearchResult::getDistanceSq);
			case TYPE -> Comparator.comparing((SearchResult r) -> r.getStorageType().ordinal())
					.thenComparing(SearchResult::getPos, (a, b) -> Integer.compare(a.y(), b.y()));
			case COORDINATES -> Comparator.comparingInt((SearchResult r) -> r.getPos().x())
					.thenComparingInt(r -> r.getPos().z())
					.thenComparingInt(r -> r.getPos().y());
			case NAME -> Comparator.comparing(SearchResult::getItemId);
			case LAST_SCANNED -> Comparator.comparingLong(SearchResult::getLastScanned).reversed();
		};
		// Loaded storages first, then the chosen order: the player can act on those immediately.
		results.sort(Comparator.comparing((SearchResult r) -> !r.isLoaded())
				.thenComparing(comparator)
				.thenComparing(SearchResult::getStorageId));
	}

	/** Aggregate accumulator: total amount plus the set of storages that contributed. */
	private static final class ItemAggregate {
		private int count;
		private final java.util.Set<String> storageIds = new java.util.HashSet<>(4);

		void add(String storageId, int amount) {
			count += amount;
			storageIds.add(storageId);
		}
	}
}
