package com.nort8985.chestsearch.search;

import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.data.StorageType;
import com.nort8985.chestsearch.data.WorldIdentifier;
import com.nort8985.chestsearch.database.StorageDatabase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchManagerTest {
	private static final String OVERWORLD = "minecraft:overworld";

	private StorageDatabase database;
	private SearchManager manager;
	private TestContext context;

	@BeforeEach
	void setUp() {
		database = new StorageDatabase(WorldIdentifier.singleplayer("/saves/unit", "unit"));
		ItemNameResolver names = new ItemNameResolver();
		Map<String, String> ru = new HashMap<>();
		ru.put("minecraft:diamond", "Алмаз");
		ru.put("minecraft:iron_ingot", "Железный слиток");
		ru.put("modid:magic_dust", "Магическая пыль");
		Map<String, String> en = new HashMap<>();
		en.put("minecraft:diamond", "Diamond");
		en.put("minecraft:iron_ingot", "Iron Ingot");
		names.setProvider(new ItemNameResolver.NameProvider() {
			@Override
			public String displayName(String itemId) {
				return ru.get(itemId);
			}

			@Override
			public String englishName(String itemId) {
				return en.get(itemId);
			}
		});
		manager = new SearchManager(names);
		context = new TestContext();
	}

	private ChestData addChest(String id, int x, int z, StorageType type, String item, int count) {
		ChestData data = new ChestData(id, type, "minecraft:chest", OVERWORLD, new BlockPosData(x, 64, z));
		data.putItem(item, count);
		data.setLastScanned(500L);
		database.put(data);
		context.loaded.add(x + "," + z);
		return data;
	}

	private SearchResponse search(String query) {
		return manager.search(database, SearchQuery.parse(query), SearchFilter.defaults(), context);
	}

	@Test
	void findsItemByEnglishName() {
		addChest("a", 0, 0, StorageType.CHEST, "minecraft:diamond", 12);
		SearchResponse response = search("diamond");
		assertEquals(1, response.getResults().size());
		assertEquals(12, response.getTotalCount());
		assertEquals(1, response.getTotalStorages());
	}

	@Test
	void findsItemByRussianNameAndPrefix() {
		addChest("a", 0, 0, StorageType.CHEST, "minecraft:diamond", 12);
		assertEquals(1, search("алмаз").getResults().size());
		assertEquals(1, search("алм").getResults().size());
		assertEquals(1, search("АЛМАЗ").getResults().size());
	}

	@Test
	void findsItemByIdAndPartialId() {
		addChest("a", 0, 0, StorageType.CHEST, "minecraft:diamond", 12);
		assertEquals(1, search("minecraft:diamond").getResults().size());
		assertEquals(1, search("diam").getResults().size());
	}

	@Test
	void supportsModdedItemsWithoutTranslation() {
		addChest("a", 0, 0, StorageType.BARREL, "modid:magic_dust", 3);
		SearchResponse response = search("magic");
		assertEquals(1, response.getResults().size());
		assertFalse(response.getResults().get(0).getStorageType() == StorageType.CHEST);
	}

	@Test
	void aggregatesAcrossSeveralStorages() {
		addChest("a", 0, 0, StorageType.CHEST, "minecraft:diamond", 12);
		addChest("b", 10, 0, StorageType.BARREL, "minecraft:diamond", 8);
		addChest("c", 20, 0, StorageType.CHEST, "minecraft:diamond", 32);
		SearchResponse response = search("алмаз");
		assertEquals(3, response.getResults().size());
		assertEquals(52, response.getTotalCount());
		assertEquals(3, response.getTotalStorages());
		assertEquals(52, response.getItemTotals().get("minecraft:diamond").totalCount());
	}

	@Test
	void multiWordQueryRequiresAllTokens() {
		addChest("a", 0, 0, StorageType.CHEST, "minecraft:iron_ingot", 5);
		assertEquals(1, search("iron ingot").getResults().size());
		assertEquals(0, search("iron diamond").getResults().size());
	}

	@Test
	void unloadedChunksAreExcludedOnlyWhenFilterIsOn() {
		addChest("a", 0, 0, StorageType.CHEST, "minecraft:diamond", 12);
		ChestData far = addChest("b", 1000, 1000, StorageType.CHEST, "minecraft:diamond", 12);
		context.loaded.remove("1000,1000");

		SearchResponse all = search("diamond");
		assertEquals(2, all.getResults().size());
		assertFalse(all.getResults().stream().filter(r -> r.getStorageId().equals(far.getId())).findFirst()
				.orElseThrow().isLoaded());

		SearchResponse loadedOnly = manager.search(database, SearchQuery.parse("diamond"),
				SearchFilter.defaults().withOnlyLoadedChunks(true), context);
		assertEquals(1, loadedOnly.getResults().size());
		assertEquals("a", loadedOnly.getResults().get(0).getStorageId());
	}

	@Test
	void storageListIsIndexedOnceAndCached() {
		addChest("a", 0, 0, StorageType.CHEST, "minecraft:diamond", 12);
		SearchIndex first = manager.getIndex(database);
		SearchIndex second = manager.getIndex(database);
		assertSame(first, second);

		database.put(new ChestData("b", StorageType.BARREL, "minecraft:barrel", OVERWORLD, new BlockPosData(2, 64, 2)));
		SearchIndex third = manager.getIndex(database);
		assertTrue(third != first);
	}

	@Test
	void repeatedSearchReturnsCachedResponse() {
		addChest("a", 0, 0, StorageType.CHEST, "minecraft:diamond", 12);
		SearchResponse first = search("diamond");
		SearchResponse second = search("diamond");
		assertSame(first, second);
	}

	@Test
	void typeFilterRestrictsResults() {
		addChest("a", 0, 0, StorageType.CHEST, "minecraft:diamond", 12);
		addChest("b", 1, 0, StorageType.BARREL, "minecraft:diamond", 7);
		SearchResponse response = manager.search(database, SearchQuery.parse("diamond"),
				SearchFilter.defaults().withTypes(Set.of(StorageType.BARREL)), context);
		assertEquals(1, response.getResults().size());
		assertEquals(StorageType.BARREL, response.getResults().get(0).getStorageType());
	}

	@Test
	void sortByCountOrdersDescending() {
		addChest("a", 0, 0, StorageType.CHEST, "minecraft:diamond", 1);
		addChest("b", 1, 0, StorageType.CHEST, "minecraft:diamond", 9);
		SearchResponse response = manager.search(database, SearchQuery.parse("diamond"),
				SearchFilter.defaults().withSortMode(SearchFilter.SortMode.COUNT), context);
		assertEquals("b", response.getResults().get(0).getStorageId());
	}

	@Test
	void emptyQueryDoesNotFail() {
		addChest("a", 0, 0, StorageType.CHEST, "minecraft:diamond", 12);
		SearchResponse response = search("");
		assertEquals(1, response.getResults().size());
		assertEquals(12, response.getTotalCount());
	}

	@Test
	void enderChestIsNeverSearched() {
		ChestData ender = new ChestData("e", StorageType.ENDER_CHEST, "minecraft:ender_chest", OVERWORLD,
				new BlockPosData(0, 64, 0));
		ender.putItem("minecraft:diamond", 64);
		database.put(ender);
		assertEquals(0, search("diamond").getResults().size());
	}

	/** Minimal fake of the client state. */
	private static final class TestContext implements SearchManager.QueryContext {
		private final Set<String> loaded = new java.util.HashSet<>();

		@Override
		public boolean isChunkLoaded(String dimension, BlockPosData pos) {
			return OVERWORLD.equals(dimension) && loaded.contains(pos.x() + "," + pos.z());
		}

		@Override
		public String currentDimension() {
			return OVERWORLD;
		}

		@Override
		public double distanceSq(String dimension, BlockPosData pos) {
			return pos.squaredDistanceTo(0, 64, 0);
		}

		@Override
		public long positionBucket() {
			return 1L;
		}
	}
}
