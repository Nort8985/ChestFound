package com.nort8985.chestsearch.scanner;

import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.data.StorageType;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.registry.Registries;

import java.util.List;

/**
 * Answers "which container did the player just open?".
 *
 * <p>The client never receives the coordinates of an opened container in a dedicated packet, so the
 * position is resolved from the block the player looked at (which is exactly the block the server
 * processed the interaction for). The world is only <em>read</em> here for block states the client
 * already has, to tell chests from double chests and to know the true block type.
 */
public final class ContainerDetector {
	/** Maximum distance at which we trust the last interaction raycast. */
	private static final double MAX_INTERACTION_DISTANCE_SQ = 8.0 * 8.0;

	/** The block the player last interacted with, captured by the interaction hook. */
	private static volatile BlockHitResult lastHit;

	private ContainerDetector() {
	}

	/** Result of the detection. */
	public record Detected(BlockPos pos, Block block, BlockState state) {
		public BlockPosData toData() {
			return new BlockPosData(pos.getX(), pos.getY(), pos.getZ());
		}
	}

	/**
	 * Called by the interaction hook before a screen opens. Only positions in loaded chunks are
	 * accepted; this never sends anything to the server.
	 */
	public static void rememberInteraction(BlockHitResult hit) {
		if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
			return;
		}
		lastHit = hit;
	}

	public static void clearInteraction() {
		lastHit = null;
	}

	/**
	 * Resolves the container position for an opened screen.
	 *
	 * @return the detected container, or {@code null} when the screen is not a supported container
	 */
	public static Detected detect(HandledScreen<?> screen) {
		MinecraftClient client = MinecraftClient.getInstance();
		ClientWorld world = client.world;
		ClientPlayerEntity player = client.player;
		if (world == null || player == null || screen == null) {
			return null;
		}

		BlockPos candidate = null;

		// 1) The block the player actually clicked (most reliable).
		BlockHitResult hit = lastHit;
		if (hit != null) {
			double dx = hit.getPos().x - player.getX();
			double dy = hit.getPos().y - player.getY();
			double dz = hit.getPos().z - player.getZ();
			if (dx * dx + dy * dy + dz * dz <= MAX_INTERACTION_DISTANCE_SQ) {
				candidate = hit.getBlockPos();
			}
			lastHit = null;
		}

		// 2) What the crosshair is pointing at right now.
		if (candidate == null) {
			HitResult crosshair = client.crosshairTarget;
			if (crosshair instanceof BlockHitResult blockHit) {
				candidate = blockHit.getBlockPos();
			}
		}

		// 3) Raycast from the player's eyes along the reach like the vanilla interaction does. This
		//    covers containers opened by a keybind or a mod without an interaction packet of ours.
		if (candidate == null) {
			candidate = raycastReach(world, player, screen);
		}

		// 4) Last resort: the nearest container-looking block within a couple of blocks. Only used
		//    when the open screen's handler is a container handler, so a barrel behind the player
		//    cannot be picked up by opening an unrelated screen.
		if (candidate == null && screen != null && StorageKind.detect(screen.getScreenHandler()).isSupported()) {
			candidate = guessNearby(world, player);
		}

		if (candidate == null || !world.isChunkLoaded(candidate)) {
			return null;
		}

		BlockState state = world.getBlockState(candidate);
		Block block = state.getBlock();
		if (!isContainerBlock(block, screen)) {
			return null;
		}
		return new Detected(candidate, block, state);
	}

	/**
	 * Casts a ray from the player's eyes to the end of their block reach, using only data the client
	 * already has. Returns the first container block hit, or {@code null}.
	 */
	private static BlockPos raycastReach(ClientWorld world, ClientPlayerEntity player, HandledScreen<?> screen) {
		var start = player.getEyePos();
		var direction = player.getRotationVec(1.0f);
		BlockPos.Mutable cursor = new BlockPos.Mutable();
		// One fine pass over the reach distance is enough: a container is at least half a block wide,
		// so 0.2-block steps cannot slip past a valid target.
		for (double travelled = 0; travelled <= 5.0; travelled += 0.2) {
			cursor.set(start.x + direction.x * travelled, start.y + direction.y * travelled,
					start.z + direction.z * travelled);
			if (!world.isChunkLoaded(cursor)) {
				continue;
			}
			BlockState state = world.getBlockState(cursor);
			if (!state.isAir() && isContainerBlock(state.getBlock(), screen)) {
				return cursor.toImmutable();
			}
		}
		return null;
	}

	private static BlockPos guessNearby(ClientWorld world, ClientPlayerEntity player) {
		BlockPos origin = player.getBlockPos();
		BlockPos best = null;
		double bestScore = Double.MAX_VALUE;
		for (int dx = -3; dx <= 3; dx++) {
			for (int dy = -2; dy <= 2; dy++) {
				for (int dz = -3; dz <= 3; dz++) {
					BlockPos pos = origin.add(dx, dy, dz);
					if (!world.isChunkLoaded(pos)) {
						continue;
					}
					BlockState state = world.getBlockState(pos);
					if (!isContainerBlock(state.getBlock(), null)) {
						continue;
					}
					double distance = player.squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
					double score = distance + lookAlignmentPenalty(player, pos);
					if (score < bestScore) {
						bestScore = score;
						best = pos;
					}
				}
			}
		}
		return best;
	}

	private static double lookAlignmentPenalty(ClientPlayerEntity player, BlockPos pos) {
		var rotation = player.getRotationVec(1.0f);
		double dx = pos.getX() + 0.5 - player.getEyePos().x;
		double dy = pos.getY() + 0.5 - player.getEyePos().y;
		double dz = pos.getZ() + 0.5 - player.getEyePos().z;
		double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (length < 1.0E-4) {
			return 0;
		}
		double dot = (dx * rotation.x + dy * rotation.y + dz * rotation.z) / length;
		return (1.0 - dot) * 20.0;
	}

	/** Whether the block is a container the mod knows about. */
	public static boolean isContainerBlock(Block block, HandledScreen<?> screen) {
		if (block == null) {
			return false;
		}
		Identifier id = Registries.BLOCK.getId(block);
		if (id == null) {
			return false;
		}
		String path = id.getPath();
		if (path.equals("chest") || path.equals("trapped_chest") || path.equals("barrel")
				|| path.equals("ender_chest") || path.contains("shulker_box")) {
			return true;
		}
		// Modded containers: accept blocks whose name suggests storage, but only when the opened
		// screen handler really carries container slots.
		if (screen != null) {
			StorageKind kind = StorageKind.detect(screen.getScreenHandler());
			return kind.isSupported() && (path.contains("chest") || path.contains("barrel")
					|| path.contains("crate") || path.contains("drawer") || path.contains("box")
					|| path.contains("cabinet") || path.contains("storage"));
		}
		return false;
	}

	/** The facing direction of a chest-like block, or {@code null}. */
	public static Direction facing(BlockState state) {
		if (state == null) {
			return null;
		}
		for (var property : List.copyOf(state.getProperties())) {
			Comparable<?> value = state.get(property);
			if (value instanceof Direction direction) {
				return direction;
			}
		}
		return null;
	}

	/** Storage type for a block without double chest resolution. */
	public static StorageType typeOf(Block block, StorageKind kind) {
		return StorageKind.baseType(block, kind == null ? StorageKind.Family.NONE : kind.getFamily());
	}
}
