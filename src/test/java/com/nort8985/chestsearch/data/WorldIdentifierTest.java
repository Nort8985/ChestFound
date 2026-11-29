package com.nort8985.chestsearch.data;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The world identifier decides which database a world gets, so its stability is a correctness
 * property, not a detail: keying on the display name mixes or loses player data.
 */
class WorldIdentifierTest {
	@Test
	void renamingTheWorldKeepsTheSameDatabase() {
		WorldIdentifier before = WorldIdentifier.singleplayer("/saves/base_1", "Новый мир");
		WorldIdentifier after = WorldIdentifier.singleplayer("/saves/base_1", "Переименованный мир");

		assertEquals(before.getKey(), after.getKey());
		assertEquals(before.getFolderName(), after.getFolderName());
		// Only the label shown in the UI changes.
		assertNotEquals(before.getDisplayName(), after.getDisplayName());
	}

	@Test
	void twoWorldsWithTheSameNameGetDifferentDatabases() {
		WorldIdentifier first = WorldIdentifier.singleplayer("/saves/copy_a", "Новый мир");
		WorldIdentifier second = WorldIdentifier.singleplayer("/saves/copy_b", "Новый мир");

		assertNotEquals(first.getKey(), second.getKey());
		assertNotEquals(first.getFolderName(), second.getFolderName());
	}

	@Test
	void windowsAndUnixSeparatorsProduceTheSameKey() {
		WorldIdentifier unix = WorldIdentifier.singleplayer("/saves/world", "world");
		WorldIdentifier windows = WorldIdentifier.singleplayer("C:\\saves\\world", "world");

		assertEquals("sp:/saves/world", unix.getKey());
		assertTrue(windows.getKey().startsWith("sp:"));
		assertTrue(windows.getKey().indexOf('\\') < 0, "backslashes must be normalised: " + windows.getKey());
		// Same world reached through different separators must not fork into two folders.
		assertEquals(WorldIdentifier.singleplayer("C:/saves/world", "world"), windows);
	}

	@Test
	void displayNameFallsBackToTheFolderName() {
		WorldIdentifier world = WorldIdentifier.singleplayer("/saves/my_world", null);

		assertEquals("my_world", world.getDisplayName());
	}

	@Test
	void folderNameIsFilesystemSafe() {
		WorldIdentifier world = WorldIdentifier.singleplayer("/saves/мир с пробелами/../evil", "мир");

		String folder = world.getFolderName();
		assertTrue(folder.matches("[a-z0-9._-]+"), "unexpected characters in " + folder);
		assertTrue(folder.length() <= 64);
		assertTrue(folder.indexOf('/') < 0);
		assertTrue(folder.indexOf('\\') < 0);
	}

	@Test
	void legacyFolderNameStillMatchesTheOldLayout() {
		// 1.0.1 and earlier keyed singleplayer databases on the display name.
		WorldIdentifier legacy = WorldIdentifier.fromStored("sp:новый мир", "Новый мир");

		assertEquals(WorldIdentifier.legacySingleplayerFolderName("Новый мир"), legacy.getFolderName());
	}

	@Test
	void multiplayerStillKeysOnTheAddress() {
		WorldIdentifier server = WorldIdentifier.multiplayer("play.example.net:25565");

		assertEquals("mp:play.example.net:25565", server.getKey());
		assertEquals(server, WorldIdentifier.multiplayer("PLAY.example.net:25565 "));
	}
}
