package com.nort8985.chestsearch.util;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks which chunks are loaded on the client, with a small per-frame friendly cache.
 *
 * <p>Chunk load state only changes when the player crosses a chunk border or the server sends new
 * chunks, and both happen far less often than frames are drawn. The {@link #beginPass()} counter is
 * therefore used to reuse the answer of the underlying world query for the whole frame/tick instead
 * of asking the world once per result row.
 */
public final class ChunkUtils {
	/** Ask the world whether a chunk is loaded. Must only be called on the client thread. */
	public interface ChunkProbe {
		boolean isLoaded(int chunkX, int chunkZ);
	}

	private final Map<Long, Boolean> cache = new ConcurrentHashMap<>();
	private final ChunkProbe probe;
	private int pass;
	private int cachedPass = -1;

	public ChunkUtils(ChunkProbe probe) {
		this.probe = probe;
	}

	/** Starts a new logical pass (one frame or one tick); invalidates cached answers. */
	public void beginPass() {
		pass++;
	}

	/** World identifier used in the cache key, changed when the player switches dimension/world. */
	public void invalidate() {
		cache.clear();
		cachedPass = -1;
	}

	private void ensureFresh() {
		if (cachedPass != pass) {
			cache.clear();
			cachedPass = pass;
		}
	}

	/** Whether the chunk containing the given block coordinates is currently loaded. */
	public boolean isChunkLoaded(int blockX, int blockZ) {
		ensureFresh();
		long key = packKey(blockX >> 4, blockZ >> 4);
		Boolean cached = cache.get(key);
		if (cached != null) {
			return cached;
		}
		boolean loaded = probe != null && probe.isLoaded(blockX >> 4, blockZ >> 4);
		cache.put(key, loaded);
		return loaded;
	}

	private static long packKey(int chunkX, int chunkZ) {
		return ((long) chunkX << 32) ^ (chunkZ & 0xFFFFFFFFL);
	}
}
