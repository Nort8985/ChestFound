package com.nort8985.chestsearch.scanner;

import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.data.StorageType;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * Resolves the partner half of a double chest.
 *
 * <p>Vanilla stores the chest shape in two block state properties ({@code type} and {@code facing}).
 * The client has both of them for every loaded chunk, so the partner can be derived without
 * touching any container content:
 *
 * <ul>
 *     <li>{@code type = LEFT}  -> partner is to the right of the facing direction</li>
 *     <li>{@code type = RIGHT} -> partner is to the left of the facing direction</li>
 *     <li>{@code type = SINGLE} -> not a double chest</li>
 * </ul>
 *
 * <p>If the partner chunk is not loaded the result is {@code null} and the chest is recorded as a
 * single chest; when the other half is opened later the record is merged (see
 * {@link ContainerScanner}).
 */
public final class DoubleChestHandler {
	private DoubleChestHandler() {
	}

	/** Result of the double chest resolution. */
	public record Pair(BlockPos primary, BlockPos secondary, StorageType type) {
		public boolean isDouble() {
			return secondary != null;
		}
	}

	/**
	 * Determines both halves of a chest.
	 *
	 * @return the pair; {@code secondary} is {@code null} for single chests or unknown state
	 */
	public static Pair resolve(ClientWorld world, BlockPos pos, BlockState state) {
		if (world == null || pos == null || state == null) {
			return new Pair(pos, null, StorageType.CHEST);
		}
		if (!(state.getBlock() instanceof ChestBlock)) {
			return new Pair(pos, null, StorageType.UNKNOWN);
		}

		ChestType chestType = getChestType(state);
		Direction facing = getFacing(state);
		StorageType singleType = StorageKind.baseType(state.getBlock(), StorageKind.Family.GENERIC_CONTAINER);

		if (chestType == null || facing == null || chestType == ChestType.SINGLE) {
			return new Pair(pos, null, singleType);
		}

		Direction partnerDirection = chestType == ChestType.LEFT
				? facing.rotateYClockwise()
				: facing.rotateYCounterclockwise();
		BlockPos partnerPos = pos.offset(partnerDirection);

		// Only trust the neighbour when its chunk is loaded and it really is the other half.
		if (!world.isChunkLoaded(partnerPos)) {
			return new Pair(pos, null, singleType);
		}
		BlockState partnerState = world.getBlockState(partnerPos);
		if (!(partnerState.getBlock() instanceof ChestBlock)) {
			return new Pair(pos, null, singleType);
		}
		ChestType partnerType = getChestType(partnerState);
		if (partnerType == null || partnerType == ChestType.SINGLE) {
			return new Pair(pos, null, singleType);
		}

		// Stable order so both halves always produce the same (primary, secondary) pair, no matter
		// which half the player opened.
		BlockPos first = pos;
		BlockPos second = partnerPos;
		if (compare(second, first) < 0) {
			first = partnerPos;
			second = pos;
		}
		StorageType doubleType = singleType == StorageType.TRAPPED_CHEST
				? StorageType.DOUBLE_TRAPPED_CHEST
				: StorageType.DOUBLE_CHEST;
		return new Pair(first, second, doubleType);
	}

	/** Reads the chest type property in a mapping resilient way. */
	public static ChestType getChestType(BlockState state) {
		for (var property : state.getProperties()) {
			Comparable<?> value = state.get(property);
			if (value instanceof ChestType type) {
				return type;
			}
		}
		return null;
	}

	/** Reads the horizontal facing property. */
	public static Direction getFacing(BlockState state) {
		for (var property : state.getProperties()) {
			Comparable<?> value = state.get(property);
			if (value instanceof Direction direction && direction.getAxis().isHorizontal()) {
				return direction;
			}
		}
		return null;
	}

	private static int compare(BlockPos a, BlockPos b) {
		if (a.getX() != b.getX()) {
			return Integer.compare(a.getX(), b.getX());
		}
		if (a.getY() != b.getY()) {
			return Integer.compare(a.getY(), b.getY());
		}
		return Integer.compare(a.getZ(), b.getZ());
	}

	/** Converts a pair into the positions stored in the database. */
	public static BlockPosData secondaryOf(Pair pair) {
		return pair.isDouble() ? new BlockPosData(pair.secondary().getX(), pair.secondary().getY(), pair.secondary().getZ())
				: null;
	}
}
