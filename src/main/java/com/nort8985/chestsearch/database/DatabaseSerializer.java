package com.nort8985.chestsearch.database;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.data.StorageType;
import com.nort8985.chestsearch.data.WorldIdentifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Serializes a {@link StorageDatabase} to / from JSON.
 *
 * <p>All parsing is defensive: a partially corrupted file should never abort the load. Unreadable
 * entries are skipped and reported through the returned {@link LoadResult}, so the mod can log them
 * and continue with whatever could be recovered.
 */
public final class DatabaseSerializer {
	/** Current on-disk format. Bump when the schema changes in an incompatible way. */
	public static final int FORMAT_VERSION = 1;

	/** Fixed schema tag, helps to distinguish our files from random JSON. */
	public static final String SCHEMA = "chestsearch-storage";

	private static final Gson GSON = new GsonBuilder()
			.setPrettyPrinting()
			.disableHtmlEscaping()
			.create();

	private DatabaseSerializer() {
	}

	/** Result of a load operation. */
	public record LoadResult(List<ChestData> entries, boolean recovered, int skippedEntries, String message) {
	}

	// ------------------------------------------------------------------------------------------
	// Writing
	// ------------------------------------------------------------------------------------------

	public static String toJson(WorldIdentifier world, Collection<ChestData> entries, long savedAt) {
		JsonObject root = new JsonObject();
		root.addProperty("schema", SCHEMA);
		root.addProperty("formatVersion", FORMAT_VERSION);
		root.addProperty("savedAt", savedAt);
		root.addProperty("storageCount", entries.size());

		JsonObject worldObject = new JsonObject();
		worldObject.addProperty("key", world.getKey());
		worldObject.addProperty("kind", world.getKind());
		worldObject.addProperty("displayName", world.getDisplayName());
		worldObject.addProperty("folder", world.getFolderName());
		root.add("world", worldObject);

		JsonArray array = new JsonArray();
		List<ChestData> sorted = new ArrayList<>(entries);
		// Stable ordering keeps diffs small and the files human readable.
		sorted.sort(Comparator.comparing(ChestData::getId));
		for (ChestData entry : sorted) {
			array.add(entryToJson(entry));
		}
		root.add("storages", array);
		return GSON.toJson(root);
	}

	private static JsonObject entryToJson(ChestData entry) {
		JsonObject object = new JsonObject();
		object.addProperty("id", entry.getId());
		object.addProperty("type", entry.getType().getId());
		if (entry.getBlockId() != null) {
			object.addProperty("block", entry.getBlockId());
		}
		object.addProperty("dimension", entry.getDimension());
		object.add("pos", posToJson(entry.getPos()));
		if (entry.getSecondaryPos() != null) {
			object.add("pos2", posToJson(entry.getSecondaryPos()));
		}
		object.addProperty("slots", entry.getSlotCount());
		object.addProperty("lastScanned", entry.getLastScanned());
		object.addProperty("firstSeen", entry.getFirstSeen());
		object.addProperty("scanCount", entry.getScanCount());
		if (entry.getCustomName() != null && !entry.getCustomName().isBlank()) {
			object.addProperty("name", entry.getCustomName());
		}

		JsonArray items = new JsonArray();
		entry.getItems().entrySet().stream()
				.sorted(Map.Entry.comparingByKey())
				.forEach(e -> {
					JsonObject item = new JsonObject();
					item.addProperty("id", e.getKey());
					item.addProperty("count", e.getValue());
					items.add(item);
				});
		object.add("items", items);
		return object;
	}

	private static JsonArray posToJson(BlockPosData pos) {
		JsonArray array = new JsonArray();
		array.add(pos.x());
		array.add(pos.y());
		array.add(pos.z());
		return array;
	}

	// ------------------------------------------------------------------------------------------
	// Reading
	// ------------------------------------------------------------------------------------------

	/**
	 * Parses a database file.
	 *
	 * @param json the raw file content
	 * @return the parsed entries together with information about recovered / skipped entries
	 * @throws IllegalArgumentException when the document is not a ChestSearch database at all
	 */
	public static LoadResult fromJson(String json) {
		if (json == null || json.isBlank()) {
			throw new IllegalArgumentException("empty database file");
		}

		JsonElement parsed;
		try {
			parsed = JsonParser.parseString(json);
		} catch (RuntimeException e) {
			throw new IllegalArgumentException("invalid JSON: " + e.getMessage(), e);
		}
		if (!parsed.isJsonObject()) {
			throw new IllegalArgumentException("database root is not a JSON object");
		}
		JsonObject root = parsed.getAsJsonObject();

		if (root.has("schema") && root.get("schema").isJsonPrimitive()) {
			String schema = root.get("schema").getAsString();
			if (!SCHEMA.equals(schema)) {
				throw new IllegalArgumentException("unknown database schema: " + schema);
			}
		}

		int formatVersion = getInt(root, "formatVersion", FORMAT_VERSION);
		if (formatVersion > FORMAT_VERSION) {
			// Newer files are still read best-effort; unknown fields are ignored.
		}

		JsonElement storagesElement = root.get("storages");
		if (storagesElement == null) {
			storagesElement = root.get("chests"); // forward/backward compatible alias
		}
		if (storagesElement == null || !storagesElement.isJsonArray()) {
			throw new IllegalArgumentException("missing \"storages\" array");
		}

		List<ChestData> entries = new ArrayList<>();
		int skipped = 0;
		for (JsonElement element : storagesElement.getAsJsonArray()) {
			try {
				ChestData entry = entryFromJson(element);
				if (entry != null) {
					entries.add(entry);
				} else {
					skipped++;
				}
			} catch (RuntimeException e) {
				skipped++;
			}
		}
		return new LoadResult(entries, skipped > 0, skipped, null);
	}

	/** Reads the world identity that is stored inside the file (may be absent). */
	public static WorldIdentifier readWorld(String json) {
		try {
			JsonElement parsed = JsonParser.parseString(json);
			if (!parsed.isJsonObject()) {
				return null;
			}
			JsonElement world = parsed.getAsJsonObject().get("world");
			if (world == null || !world.isJsonObject()) {
				return null;
			}
			JsonObject object = world.getAsJsonObject();
			String key = getString(object, "key", null);
			String display = getString(object, "displayName", null);
			if (key == null) {
				return null;
			}
			return WorldIdentifier.fromStored(key, display);
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static ChestData entryFromJson(JsonElement element) {
		if (element == null || !element.isJsonObject()) {
			return null;
		}
		JsonObject object = element.getAsJsonObject();

		String dimension = getString(object, "dimension", "minecraft:overworld");
		BlockPosData pos = posFromJson(object.get("pos"));
		if (pos == null) {
			return null;
		}
		String id = getString(object, "id", null);
		if (id == null || id.isBlank()) {
			id = ChestData.buildId(dimension, pos);
		}

		StorageType type = StorageType.byId(getString(object, "type", "unknown"));
		String blockId = getString(object, "block", null);
		ChestData entry = new ChestData(id, type, blockId, dimension, pos);
		entry.setSecondaryPos(posFromJson(object.get("pos2")));
		entry.setSlotCount(getInt(object, "slots", type.getDefaultSlots()));
		entry.setLastScanned(getLong(object, "lastScanned", 0L));
		entry.setFirstSeen(getLong(object, "firstSeen", entry.getLastScanned()));
		entry.setScanCount(getInt(object, "scanCount", 0));
		entry.setCustomName(getString(object, "name", null));

		JsonElement itemsElement = object.get("items");
		if (itemsElement != null && itemsElement.isJsonArray()) {
			for (JsonElement itemElement : itemsElement.getAsJsonArray()) {
				if (!itemElement.isJsonObject()) {
					continue;
				}
				JsonObject item = itemElement.getAsJsonObject();
				String itemId = getString(item, "id", null);
				int count = getInt(item, "count", 0);
				if (itemId != null && count > 0) {
					entry.putItem(itemId, count);
				}
			}
		}
		return entry;
	}

	private static BlockPosData posFromJson(JsonElement element) {
		if (element == null || !element.isJsonArray()) {
			return null;
		}
		JsonArray array = element.getAsJsonArray();
		if (array.size() < 3) {
			return null;
		}
		try {
			return new BlockPosData(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static String getString(JsonObject object, String name, String fallback) {
		JsonElement element = object.get(name);
		if (element == null || !element.isJsonPrimitive()) {
			return fallback;
		}
		try {
			return element.getAsString();
		} catch (RuntimeException e) {
			return fallback;
		}
	}

	private static int getInt(JsonObject object, String name, int fallback) {
		JsonElement element = object.get(name);
		if (element == null || !element.isJsonPrimitive()) {
			return fallback;
		}
		try {
			return element.getAsInt();
		} catch (RuntimeException e) {
			return fallback;
		}
	}

	private static long getLong(JsonObject object, String name, long fallback) {
		JsonElement element = object.get(name);
		if (element == null || !element.isJsonPrimitive()) {
			return fallback;
		}
		try {
			return element.getAsLong();
		} catch (RuntimeException e) {
			return fallback;
		}
	}
}
