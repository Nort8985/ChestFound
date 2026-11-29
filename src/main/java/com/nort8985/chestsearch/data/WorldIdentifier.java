package com.nort8985.chestsearch.data;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Objects;

/**
 * Identifies the world (singleplayer save or multiplayer server) a database belongs to.
 *
 * <p>Databases of different worlds and servers must never be mixed. The identifier is derived from
 * the most specific data the client can observe:
 *
 * <ul>
 *     <li>singleplayer: the save <em>folder</em> (the full path of the world directory), not the
 *         display name. The display name can be changed in the world list, and two different worlds
 *         can easily be called the same thing, so keying on it would silently mix databases or lose
 *         them on a rename;</li>
 *     <li>multiplayer: the server address (host:port) the client connected to;</li>
 *     <li>fallback: the address reported by the connection, then the world name.</li>
 * </ul>
 *
 * <p>Renaming a world keeps its folder, so the index survives a rename. Moving the folder is the one
 * case that produces a new index; that is intentional, because the client has no other stable handle
 * on a singleplayer world.
 *
 * <p>The {@link #getFolderName() folder name} is a filesystem safe, deterministic, lowercase hash of
 * the identifier so that no user supplied string can escape the worlds directory or contain
 * characters that are invalid on Windows.
 */
public final class WorldIdentifier {
	private static final int MAX_FOLDER_NAME = 64;

	private final String kind;
	private final String displayName;
	private final String key;
	private final String folderName;

	private WorldIdentifier(String kind, String displayName, String key) {
		this.kind = kind;
		this.displayName = displayName;
		this.key = key;
		this.folderName = toFolderName(kind, key);
	}

	/**
	 * Identifier for a singleplayer save.
	 *
	 * @param saveFolder the world directory (absolute or at least the folder name); this is the
	 *                   stable index, see the class docs
	 * @param saveName   the display name shown in the world list, used for the UI only
	 */
	public static WorldIdentifier singleplayer(String saveFolder, String saveName) {
		String clean = normalize(saveFolder);
		if (clean.isEmpty()) {
			clean = "local_world";
		}
		// Normalise separators so the same folder cannot produce two keys on Windows and Linux.
		clean = clean.replace('\\', '/');
		String display = saveName != null && !saveName.isBlank() ? saveName : baseName(clean);
		return new WorldIdentifier("sp", display, "sp:" + clean);
	}

	/** Last path segment of a normalised folder, used as a display name fallback. */
	private static String baseName(String path) {
		String trimmed = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
		int idx = trimmed.lastIndexOf('/');
		return idx >= 0 ? trimmed.substring(idx + 1) : trimmed;
	}

	/**
	 * Identifier for a save folder when only the folder name is known (no absolute path). It maps to
	 * the same key shape as {@link #singleplayer} so a later, more precise lookup still matches.
	 */
	public static WorldIdentifier singleplayerFolder(String folderName, String saveName) {
		return singleplayer(folderName, saveName);
	}

	/** Identifier for a multiplayer server. */
	public static WorldIdentifier multiplayer(String address) {
		String clean = normalize(address);
		if (clean.isEmpty()) {
			clean = "unknown_server";
		}
		return new WorldIdentifier("mp", address != null ? address : clean, "mp:" + clean);
	}

	/** Last-resort identifier, used when nothing else is available. */
	public static WorldIdentifier fallback(String hint) {
		String clean = normalize(hint);
		if (clean.isEmpty()) {
			clean = "unknown_world";
		}
		return new WorldIdentifier("fb", hint != null ? hint : clean, "fb:" + clean);
	}

	/**
	 * Folder name used by ChestSearch before 1.0.2, where a singleplayer database was keyed by the
	 * world's display name. Only needed to migrate existing databases; see
	 * {@code DatabaseManager#importLegacyDatabase}.
	 */
	public static String legacySingleplayerFolderName(String displayName) {
		String clean = normalize(displayName);
		if (clean.isEmpty()) {
			clean = "local_world";
		}
		return toFolderName("sp", "sp:" + clean);
	}

	/** Parses a stored identifier back from the JSON database. */
	public static WorldIdentifier fromStored(String storedKey, String storedDisplayName) {
		if (storedKey == null || storedKey.isBlank()) {
			return fallback(storedDisplayName);
		}
		int idx = storedKey.indexOf(':');
		String kind = idx > 0 ? storedKey.substring(0, idx) : "fb";
		String key = idx > 0 ? storedKey.substring(idx + 1) : storedKey;
		return new WorldIdentifier(kind, storedDisplayName != null ? storedDisplayName : key, storedKey);
	}

	private static String normalize(String raw) {
		if (raw == null) {
			return "";
		}
		return raw.trim().toLowerCase(Locale.ROOT);
	}

	private static String toFolderName(String kind, String key) {
		String readable = key.replace(':', '_').replaceAll("[^a-z0-9._-]", "_");
		if (readable.length() > 24) {
			readable = readable.substring(0, 24);
		}
		readable = readable.replaceAll("^[._]+", "");
		if (readable.isEmpty()) {
			readable = "world";
		}
		String hash = sha256Hex(key).substring(0, 12);
		String folder = kind + "-" + readable + "-" + hash;
		if (folder.length() > MAX_FOLDER_NAME) {
			folder = folder.substring(0, MAX_FOLDER_NAME);
		}
		return folder;
	}

	private static String sha256Hex(String input) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
			StringBuilder sb = new StringBuilder(bytes.length * 2);
			for (byte b : bytes) {
				sb.append(Character.forDigit((b >> 4) & 0xF, 16));
				sb.append(Character.forDigit(b & 0xF, 16));
			}
			return sb.toString();
		} catch (NoSuchAlgorithmException e) {
			// SHA-256 is mandatory on every Java platform; this cannot happen.
			return Integer.toHexString(input.hashCode());
		}
	}

	/** "sp", "mp" or "fb". */
	public String getKind() {
		return kind;
	}

	/** Human readable world name for the UI. */
	public String getDisplayName() {
		return displayName;
	}

	/** The stable key that is persisted inside the database. */
	public String getKey() {
		return key;
	}

	/** Filesystem-safe folder name used below {@code config/chestsearch/worlds/}. */
	public String getFolderName() {
		return folderName;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof WorldIdentifier other && key.equals(other.key);
	}

	@Override
	public int hashCode() {
		return Objects.hash(key);
	}

	@Override
	public String toString() {
		return displayName + " [" + key + "]";
	}
}
