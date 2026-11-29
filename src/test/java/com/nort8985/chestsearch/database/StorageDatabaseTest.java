package com.nort8985.chestsearch.database;

import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.data.StorageType;
import com.nort8985.chestsearch.data.WorldIdentifier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageDatabaseTest {
	private final WorldIdentifier world = WorldIdentifier.singleplayer("/saves/Test World", "Test World");

	private ChestData chest(String id, int x, int z) {
		return new ChestData(id, StorageType.CHEST, "minecraft:chest", "minecraft:overworld",
				new BlockPosData(x, 64, z));
	}

	@Test
	void findsEntriesByBothDoubleChestHalves() {
		StorageDatabase database = new StorageDatabase(world);
		ChestData doubleChest = chest("double", 10, 10);
		doubleChest.setType(StorageType.DOUBLE_CHEST);
		doubleChest.setSecondaryPos(new BlockPosData(11, 64, 10));
		doubleChest.putItem("minecraft:diamond", 3);
		database.put(doubleChest);

		assertSame(doubleChest, database.findByPosition("minecraft:overworld", new BlockPosData(10, 64, 10)));
		assertSame(doubleChest, database.findByPosition("minecraft:overworld", new BlockPosData(11, 64, 10)));
		assertNull(database.findByPosition("minecraft:overworld", new BlockPosData(12, 64, 10)));
		assertNull(database.findByPosition("minecraft:the_nether", new BlockPosData(10, 64, 10)));
	}

	@Test
	void findExistingMatchesAnyHalf() {
		StorageDatabase database = new StorageDatabase(world);
		ChestData doubleChest = chest("double", 10, 10);
		doubleChest.setType(StorageType.DOUBLE_CHEST);
		doubleChest.setSecondaryPos(new BlockPosData(9, 64, 10));
		database.put(doubleChest);

		ChestData found = database.findExisting("minecraft:overworld",
				List.of(new BlockPosData(9, 64, 10), new BlockPosData(10, 64, 10)));
		assertSame(doubleChest, found);
	}

	@Test
	void replacingAnEntryDropsStalePositions() {
		StorageDatabase database = new StorageDatabase(world);
		ChestData entry = chest("a", 1, 1);
		entry.setSecondaryPos(new BlockPosData(2, 64, 1));
		database.put(entry);

		ChestData moved = chest("a", 5, 5);
		database.put(moved);

		assertNull(database.findByPosition("minecraft:overworld", new BlockPosData(1, 64, 1)));
		assertNull(database.findByPosition("minecraft:overworld", new BlockPosData(2, 64, 1)));
		assertSame(moved, database.findByPosition("minecraft:overworld", new BlockPosData(5, 64, 5)));
		assertEquals(1, database.size());
	}

	@Test
	void revisionIncreasesOnEveryMutation() {
		StorageDatabase database = new StorageDatabase(world);
		long before = database.getRevision();
		database.put(chest("a", 0, 0));
		long afterPut = database.getRevision();
		database.remove("a");
		long afterRemove = database.getRevision();
		assertTrue(afterPut > before);
		assertTrue(afterRemove > afterPut);
	}

	@Test
	void clearRemovesEverything() {
		StorageDatabase database = new StorageDatabase(world);
		database.put(chest("a", 0, 0));
		database.put(chest("b", 1, 1));
		database.clear();
		assertTrue(database.isEmpty());
		assertNull(database.findByPosition("minecraft:overworld", new BlockPosData(0, 64, 0)));
	}

	@Test
	void replaceAllRebuildsThePositionIndex() {
		StorageDatabase database = new StorageDatabase(world);
		database.put(chest("old", 9, 9));
		database.replaceAll(List.of(chest("new", 3, 3)));
		assertEquals(1, database.size());
		assertNull(database.findByPosition("minecraft:overworld", new BlockPosData(9, 64, 9)));
		assertEquals("new", database.findByPosition("minecraft:overworld", new BlockPosData(3, 64, 3)).getId());
	}

	@Test
	void doubleChestCentreIsBetweenBothHalves() {
		ChestData doubleChest = chest("d", 10, 10);
		doubleChest.setSecondaryPos(new BlockPosData(11, 64, 10));
		double[] center = doubleChest.getCenter();
		assertEquals(11.0, center[0], 0.0001);
		assertEquals(64.5, center[1], 0.0001);
		assertEquals(10.5, center[2], 0.0001);
	}
}
