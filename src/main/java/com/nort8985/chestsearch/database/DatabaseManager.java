package com.nort8985.chestsearch.database;

import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.data.WorldIdentifier;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Owns the on-disk representation of the databases.
 *
 * <p>Layout (below the Minecraft config directory):
 * <pre>
 * config/chestsearch/
 *     worlds/
 *         &lt;world-folder&gt;/storage.json      current database
 *         &lt;world-folder&gt;/backups/storage-&lt;timestamp&gt;.json
 *     exports/...
 * </pre>
 *
 * <p>All disk I/O happens on a dedicated single-threaded executor so the game thread never blocks.
 * Saves are written to a temporary file first and then moved atomically over the real file, so a
 * crash during save cannot destroy the existing database. The previous file is kept as a backup.
 */
public final class DatabaseManager {
	private static final Logger LOGGER = LoggerFactory.getLogger("ChestSearch/Database");
	private static final DateTimeFormatter BACKUP_STAMP =
			DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault());
	private static final int MAX_BACKUPS = 5;
	private static final String DATABASE_FILE = "storage.json";
	private static final String BACKUP_DIR = "backups";

	private final Path rootDirectory;
	private final ExecutorService ioExecutor;
	private final AtomicLong saveSequence = new AtomicLong();

	private volatile StorageDatabase current;
	private volatile Path currentFile;

	public DatabaseManager(Path configDirectory) {
		this.rootDirectory = Objects.requireNonNull(configDirectory, "configDirectory").resolve("chestsearch");
		this.ioExecutor = Executors.newSingleThreadExecutor(new ThreadFactory() {
			private int counter;

			@Override
			public synchronized Thread newThread(Runnable runnable) {
				Thread thread = new Thread(runnable, "ChestSearch-IO-" + (++counter));
				thread.setDaemon(true);
				return thread;
			}
		});
	}

	public Path getRootDirectory() {
		return rootDirectory;
	}

	public Path getWorldsDirectory() {
		return rootDirectory.resolve("worlds");
	}

	/** The database of the currently loaded world, or {@code null}. */
	public StorageDatabase getCurrent() {
		return current;
	}

	/** Path of the file the current database is stored in, or {@code null}. */
	public Path getCurrentFile() {
		return currentFile;
	}

	/** Path of the database file for a world. */
	public Path databaseFile(WorldIdentifier world) {
		return getWorldsDirectory().resolve(world.getFolderName()).resolve(DATABASE_FILE);
	}

	// ------------------------------------------------------------------------------------------
	// Loading
	// ------------------------------------------------------------------------------------------

	/**
	 * Loads (or creates) the database for a world asynchronously.
	 *
	 * <p>The returned future completes with the loaded database; the {@code onLoaded} consumer is
	 * also invoked on the I/O thread and must therefore only hand the database to the client thread
	 * (e.g. via {@code MinecraftClient.execute}).
	 */
	public CompletableFuture<LoadOutcome> load(WorldIdentifier world) {
		Objects.requireNonNull(world, "world");
		return CompletableFuture.supplyAsync(() -> loadBlocking(world), ioExecutor);
	}

	/** Synchronous variant, used by tests and by the import flow. */
	public LoadOutcome loadBlocking(WorldIdentifier world) {
		Path file = databaseFile(world);
		// A migration may move a file that this key already had (e.g. after a folder rename), so
		// the target path is recomputed from whatever is on disk afterwards.
		file = importLegacyDatabase(world, file);
		StorageDatabase database = new StorageDatabase(world);
		LoadOutcome outcome;
		if (!Files.exists(file)) {
			outcome = new LoadOutcome(database, Status.NEW, 0, "no database yet");
		} else {
			try {
				String json = Files.readString(file, StandardCharsets.UTF_8);
				DatabaseSerializer.LoadResult result = DatabaseSerializer.fromJson(json);
				database.replaceAll(result.entries());
				database.clearDirty();
				if (result.recovered()) {
					outcome = new LoadOutcome(database, Status.RECOVERED, result.skippedEntries(),
							"skipped " + result.skippedEntries() + " broken entries");
					// Preserve the damaged file for the player, then write a clean copy.
					backupFile(file, "corrupt");
				} else {
					outcome = new LoadOutcome(database, Status.LOADED, 0, null);
				}
				WorldIdentifier stored = DatabaseSerializer.readWorld(json);
				if (stored != null && !stored.getKey().equals(world.getKey())) {
					LOGGER.warn("World identifier mismatch: file says {} but session is {}", stored.getKey(), world.getKey());
				}
			} catch (Exception e) {
				// Corrupted file: move it aside so it is not overwritten, then start fresh.
				LOGGER.error("Could not read database {}: {}", file, e.toString());
				backupFile(file, "unreadable");
				outcome = new LoadOutcome(database, Status.CORRUPT, 0, e.getMessage());
			}
		}
		this.current = outcome.database();
		this.currentFile = file;
		return outcome;
	}

	/**
	 * One-time migration from the pre-1.0.2 layout.
	 *
	 * <p>Before 1.0.2 a singleplayer database was keyed by the world's <em>display name</em>, so its
	 * folder was derived from it. Now the key is the save folder, which yields a different folder
	 * name for the same world. Renaming the old directory on first use keeps the player's index
	 * instead of silently starting from an empty database.
	 *
	 * <p>Only runs when the new file is absent, and only for singleplayer worlds. A world renamed in
	 * the meantime cannot be matched (the old key is gone), which is exactly why the key changed.
	 */
	private Path importLegacyDatabase(WorldIdentifier world, Path target) {
		if (!"sp".equals(world.getKind()) || Files.exists(target)) {
			return target;
		}
		Path legacy = getWorldsDirectory()
				.resolve(WorldIdentifier.legacySingleplayerFolderName(world.getDisplayName()))
				.resolve(DATABASE_FILE);
		if (!Files.exists(legacy)) {
			return target;
		}
		try {
			Files.createDirectories(target.getParent());
			Files.move(legacy, target, StandardCopyOption.REPLACE_EXISTING);
			LOGGER.info("Migrated the database of '{}' from the old name based layout", world.getDisplayName());
			return target;
		} catch (IOException e) {
			LOGGER.warn("Could not migrate the old database {}: {}", legacy, e.toString());
			return target;
		}
	}

	// ------------------------------------------------------------------------------------------
	// Saving
	// ------------------------------------------------------------------------------------------

	/** Requests an asynchronous save of the current database. Returns a future for the written file. */
	public CompletableFuture<Path> saveAsync() {
		StorageDatabase database = current;
		if (database == null) {
			return CompletableFuture.completedFuture(null);
		}
		// Snapshot immediately (must happen on the caller's thread to keep data consistent),
		// then write on the I/O thread.
		List<ChestData> entries = database.snapshot();
		WorldIdentifier world = database.getWorld();
		long sequence = saveSequence.incrementAndGet();
		long savedAt = System.currentTimeMillis();
		return CompletableFuture.supplyAsync(() -> {
			try {
				Path file = writeDatabase(world, entries, savedAt);
				LOGGER.debug("Saved {} entries (sequence {}) to {}", entries.size(), sequence, file);
				return file;
			} catch (IOException e) {
				LOGGER.error("Failed to save database for {}: {}", world, e.toString());
				return null;
			}
		}, ioExecutor);
	}

	/** Saves synchronously; intended for shutdown and world switch only. */
	public void saveNow() {
		StorageDatabase database = current;
		if (database == null) {
			return;
		}
		try {
			writeDatabase(database.getWorld(), database.snapshot(), System.currentTimeMillis());
		} catch (IOException e) {
			LOGGER.error("Failed to save database synchronously: {}", e.toString());
		}
	}

	private Path writeDatabase(WorldIdentifier world, Collection<ChestData> entries, long savedAt) throws IOException {
		Path file = databaseFile(world);
		Files.createDirectories(file.getParent());
		String json = DatabaseSerializer.toJson(world, entries, savedAt);

		Path temp = file.resolveSibling(DATABASE_FILE + ".tmp");
		Files.writeString(temp, json, StandardCharsets.UTF_8);

		// Keep one rolling backup of the previous content before replacing it.
		if (Files.exists(file)) {
			Path backups = file.getParent().resolve(BACKUP_DIR);
			Files.createDirectories(backups);
			Path backup = backups.resolve("storage-" + BACKUP_STAMP.format(Instant.ofEpochMilli(savedAt)) + ".json");
			try {
				Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
				pruneBackups(backups);
			} catch (IOException e) {
				LOGGER.warn("Could not create backup of {}: {}", file, e.toString());
			}
		}

		try {
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
		}
		return file;
	}

	private void pruneBackups(Path backupDirectory) {
		List<Path> backups = new ArrayList<>();
		try (DirectoryStream<Path> stream = Files.newDirectoryStream(backupDirectory, "storage-*.json")) {
			for (Path path : stream) {
				backups.add(path);
			}
		} catch (IOException e) {
			return;
		}
		if (backups.size() <= MAX_BACKUPS) {
			return;
		}
		backups.sort((a, b) -> a.getFileName().toString().compareTo(b.getFileName().toString()));
		for (int i = 0; i < backups.size() - MAX_BACKUPS; i++) {
			try {
				Files.deleteIfExists(backups.get(i));
			} catch (IOException ignored) {
				// best effort
			}
		}
	}

	private void backupFile(Path file, String reason) {
		try {
			Path target = file.resolveSibling(DATABASE_FILE + "." + reason + "-" + System.currentTimeMillis() + ".json");
			Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
			LOGGER.warn("Moved database {} to {} ({})", file, target, reason);
		} catch (IOException e) {
			LOGGER.error("Could not move damaged database aside: {}", e.toString());
		}
	}

	// ------------------------------------------------------------------------------------------
	// Import / export / reset
	// ------------------------------------------------------------------------------------------

	/** Marks the current database dirty (call after mutations). */
	public void markDirty() {
		StorageDatabase database = current;
		if (database != null) {
			database.reindex();
		}
	}

	/** Writes the current database to an arbitrary export file. */
	public CompletableFuture<Path> exportTo(Path target) {
		StorageDatabase database = current;
		if (database == null) {
			return CompletableFuture.completedFuture(null);
		}
		List<ChestData> entries = database.snapshot();
		WorldIdentifier world = database.getWorld();
		return CompletableFuture.supplyAsync(() -> {
			try {
				Files.createDirectories(target.getParent());
				String json = DatabaseSerializer.toJson(world, entries, System.currentTimeMillis());
				Files.writeString(target, json, StandardCharsets.UTF_8);
				return target;
			} catch (IOException e) {
				LOGGER.error("Export failed: {}", e.toString());
				return null;
			}
		}, ioExecutor);
	}

	/** Parses an export/import file on the I/O thread. */
	public CompletableFuture<List<ChestData>> readImport(Path source) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				String json = Files.readString(source, StandardCharsets.UTF_8);
				return DatabaseSerializer.fromJson(json).entries();
			} catch (Exception e) {
				LOGGER.error("Import failed: {}", e.toString());
				return List.of();
			}
		}, ioExecutor);
	}

	/** Directory where exports are placed by default. */
	public Path exportsDirectory() {
		return rootDirectory.resolve("exports");
	}

	/** Suggested export file name. */
	public Path suggestExportFile(WorldIdentifier world) {
		String stamp = BACKUP_STAMP.format(Instant.now());
		return exportsDirectory().resolve("chestsearch-" + world.getKind() + "-" + stamp + ".json");
	}

	/** Shuts the executor down, flushing pending writes. */
	public void shutdown() {
		saveNow();
		ioExecutor.shutdown();
		try {
			if (!ioExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
				ioExecutor.shutdownNow();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			ioExecutor.shutdownNow();
		}
	}

	/** Runs a task on the I/O thread. */
	public void execute(Runnable task) {
		ioExecutor.execute(task);
	}

	/** Runs a task on the I/O thread and reports the result through the consumer. */
	public <T> void executeAsync(java.util.concurrent.Callable<T> task, Consumer<T> onDone) {
		ioExecutor.execute(() -> {
			try {
				onDone.accept(task.call());
			} catch (Exception e) {
				LOGGER.error("Background task failed: {}", e.toString());
			}
		});
	}

	/** Status of a load operation. */
	public enum Status {
		NEW,
		LOADED,
		RECOVERED,
		CORRUPT
	}

	/** Result of a load operation. */
	public record LoadOutcome(StorageDatabase database, Status status, int skippedEntries, String message) {
		public boolean isProblem() {
			return status == Status.CORRUPT || status == Status.RECOVERED;
		}
	}
}
