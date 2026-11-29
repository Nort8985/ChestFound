package com.nort8985.chestsearch.util;

import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.search.SearchManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;

/**
 * Supplies the search engine with live client state (chunk load state, dimension, distance).
 *
 * <p>Only safe, read-only client queries are used. Chunk state lookups are cached per frame through
 * {@link ChunkUtils}, so a screen with hundreds of rows performs at most one world query per chunk
 * per frame.
 */
public final class ClientQueryContext implements SearchManager.QueryContext {
	private final ChunkUtils chunks = new ChunkUtils((chunkX, chunkZ) -> {
		ClientWorld world = MinecraftClient.getInstance().world;
		return world != null && world.isChunkLoaded(chunkX, chunkZ);
	});

	@Override
	public boolean isChunkLoaded(String dimension, BlockPosData pos) {
		ClientWorld world = MinecraftClient.getInstance().world;
		if (world == null || pos == null) {
			return false;
		}
		if (!world.getRegistryKey().getValue().toString().equals(dimension)) {
			return false;
		}
		return chunks.isChunkLoaded(pos.x(), pos.z());
	}

	@Override
	public String currentDimension() {
		ClientWorld world = MinecraftClient.getInstance().world;
		return world == null ? null : world.getRegistryKey().getValue().toString();
	}

	@Override
	public double distanceSq(String dimension, BlockPosData pos) {
		ClientPlayerEntity player = MinecraftClient.getInstance().player;
		if (player == null || pos == null) {
			return Double.MAX_VALUE;
		}
		if (!dimension.equals(currentDimension())) {
			return Double.MAX_VALUE;
		}
		return pos.squaredDistanceTo(player.getX(), player.getY(), player.getZ());
	}

	@Override
	public long positionBucket() {
		ClientPlayerEntity player = MinecraftClient.getInstance().player;
		if (player == null) {
			return 0L;
		}
		long chunkX = player.getBlockX() >> 4;
		long chunkZ = player.getBlockZ() >> 4;
		return (chunkX << 32) ^ (chunkZ & 0xFFFFFFFFL);
	}

	/** Starts a new frame pass; clears per-frame chunk caches. */
	public void newFrame() {
		chunks.beginPass();
	}

	/** Drops all cached chunk states (world or dimension change). */
	public void invalidate() {
		chunks.invalidate();
	}
}
