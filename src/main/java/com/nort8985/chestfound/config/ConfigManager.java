package com.nort8985.chestfound.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Loads and stores {@link ChestFoundConfig}.
 *
 * <p>A broken config file never prevents the game from starting: it is copied aside and defaults
 * are used instead.
 */
public final class ConfigManager {
	private static final Logger LOGGER = LoggerFactory.getLogger("ChestFound/Config");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private final Path file;
	/** Current configuration; replaced by {@link #load()}. Public for direct field access. */
	public ChestFoundConfig config = new ChestFoundConfig();

	public ConfigManager(Path configDirectory) {
		this.file = configDirectory.resolve("chestfound").resolve("config.json");
	}

	public ChestFoundConfig getConfig() {
		return config;
	}

	public Path getFile() {
		return file;
	}

	/** Loads the configuration, creating a default one when missing. */
	public ChestFoundConfig load() {
		if (!Files.exists(file)) {
			config = new ChestFoundConfig();
                save();
                return config;
            }
            try {
                String json = Files.readString(file, StandardCharsets.UTF_8);
                ChestFoundConfig parsed = GSON.fromJson(json, ChestFoundConfig.class);
			if (parsed == null) {
				throw new JsonSyntaxException("empty config");
			}
			config = sanitize(parsed);
		} catch (Exception e) {
			LOGGER.error("Config file {} is unreadable, using defaults ({})", file, e.toString());
			try {
				Files.copy(file, file.resolveSibling("config.broken.json"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException ignored) {
				// best effort
			}
			config = new ChestFoundConfig();
                save();
		}
		return config;
	}

	private ChestFoundConfig sanitize(ChestFoundConfig parsed) {
		// Clamp values that could break rendering or hammer the disk.
		parsed.autoSaveDelaySeconds = clamp(parsed.autoSaveDelaySeconds, 1, 120);
		parsed.waypointMaxDistance = clamp(parsed.waypointMaxDistance, 0, 4096);
		parsed.lastWindowWidth = clamp(parsed.lastWindowWidth, 240, 1200);
		parsed.lastWindowHeight = clamp(parsed.lastWindowHeight, 160, 900);
		if (parsed.disabledTypes == null) {
			parsed.disabledTypes = new java.util.HashSet<>();
		}
		if (parsed.defaultSortMode == null) {
			parsed.defaultSortMode = "count";
		}
		return parsed;
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}

	/** Writes the configuration to disk. */
	public void save() {
		try {
			Files.createDirectories(file.getParent());
			Path temp = file.resolveSibling("config.json.tmp");
			Files.writeString(temp, GSON.toJson(config), StandardCharsets.UTF_8);
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOGGER.error("Could not save config: {}", e.toString());
		}
	}
}
