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
 *     <li>singleplayer: the save directory name reported by the integrated server;</li>
 *     <li>multiplayer: the server address (host:port) the client connected to;</li>
 *     <li>fallback: the address reported by the connection, then the world name.</li>
 * </ul>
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

	/** Identifier for a singleplayer save. */
	public static WorldIdentifier singleplayer(String saveName) {
		String clean = normalize(saveName);
		if (clean.isEmpty()) {
			clean = "local_world";
		}
		return new WorldIdentifier("sp", saveName != null ? saveName : clean, "sp:" + clean);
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
