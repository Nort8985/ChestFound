package com.nort8985.chestsearch.database;

import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.data.StorageType;
import com.nort8985.chestsearch.data.WorldIdentifier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseSerializerTest {
	private ChestData chest(String id, int x, int y, int z, String item, int count) {
		ChestData data = new ChestData(id, StorageType.CHEST, "minecraft:chest", "minecraft:overworld",
				new BlockPosData(x, y, z));
		data.putItem(item, count);
		data.setLastScanned(1000L);
		data.setSlotCount(27);
		return data;
	}

	@Test
	void roundTripKeepsAllFields() {
		ChestData doubleChest = new ChestData("double", StorageType.DOUBLE_CHEST, "minecraft:chest",
				"minecraft:overworld", new BlockPosData(10, 64, 10));
		doubleChest.setSecondaryPos(new BlockPosData(11, 64, 10));
		doubleChest.putItem("minecraft:diamond", 12);
		doubleChest.putItem("minecraft:iron_ingot", 64);
		doubleChest.setLastScanned(42L);
		doubleChest.setCustomName("Угол склада");

		WorldIdentifier world = WorldIdentifier.multiplayer("play.example.net:25565");
		String json = DatabaseSerializer.toJson(world, List.of(doubleChest), 123L);
		DatabaseSerializer.LoadResult result = DatabaseSerializer.fromJson(json);

		assertFalse(result.recovered());
		assertEquals(1, result.entries().size());
		ChestData parsed = result.entries().get(0);
		assertEquals("double", parsed.getId());
		assertEquals(StorageType.DOUBLE_CHEST, parsed.getType());
		assertEquals(new BlockPosData(11, 64, 10), parsed.getSecondaryPos());
		assertEquals(12, parsed.countOf("minecraft:diamond"));
		assertEquals(64, parsed.countOf("minecraft:iron_ingot"));
		assertEquals("Угол склада", parsed.getCustomName());
		assertEquals(42L, parsed.getLastScanned());

		WorldIdentifier storedWorld = DatabaseSerializer.readWorld(json);
		assertNotNull(storedWorld);
		assertEquals(world.getKey(), storedWorld.getKey());
	}

	@Test
	void brokenEntriesAreSkippedButOthersLoad() {
		String json = """
				{
				  "schema": "chestsearch-storage",
				  "formatVersion": 1,
				  "storages": [
				    {"id": "ok", "type": "barrel", "dimension": "minecraft:overworld",
				     "pos": [1, 2, 3], "items": [{"id": "minecraft:dirt", "count": 5}]},
				    {"id": "broken", "type": "chest", "dimension": "minecraft:overworld"},
				    "not even an object",
				    {"id": "ok2", "type": "chest", "dimension": "minecraft:overworld",
				     "pos": [4, 5, 6], "items": [{"id": "minecraft:stone", "count": 0}]}
				  ]
				}
				""";
		DatabaseSerializer.LoadResult result = DatabaseSerializer.fromJson(json);
		assertTrue(result.recovered());
		assertEquals(2, result.entries().size());
		assertEquals(2, result.skippedEntries());
	}

	@Test
	void garbageIsRejected() {
		assertThrows(IllegalArgumentException.class, () -> DatabaseSerializer.fromJson("not json at all"));
		assertThrows(IllegalArgumentException.class, () -> DatabaseSerializer.fromJson(""));
		assertThrows(IllegalArgumentException.class, () -> DatabaseSerializer.fromJson("[1,2,3]"));
		assertThrows(IllegalArgumentException.class, () -> DatabaseSerializer.fromJson("{\"schema\":\"other\"}"));
	}

	@Test
	void unknownStorageTypeFallsBackToUnknown() {
		ChestData data = ChestData.create(StorageType.byId("does_not_exist"), null, "minecraft:overworld",
				new BlockPosData(0, 0, 0));
		assertEquals(StorageType.UNKNOWN, data.getType());
	}
}
