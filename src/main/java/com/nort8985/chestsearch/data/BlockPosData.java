package com.nort8985.chestsearch.data;

import java.util.Locale;

/**
 * A block position. Deliberately independent from Minecraft so the database layer can be tested
 * without a running game.
 */
public final class BlockPosData {
	public static final BlockPosData ORIGIN = new BlockPosData(0, 0, 0);

	private final int x;
	private final int y;
	private final int z;

	public BlockPosData(int x, int y, int z) {
		this.x = x;
		this.y = y;
		this.z = z;
	}

	public int x() {
		return x;
	}

	public int y() {
		return y;
	}

	public int z() {
		return z;
	}

	public BlockPosData offset(int dx, int dy, int dz) {
		return new BlockPosData(x + dx, y + dy, z + dz);
	}

	/** Squared distance to another position, without floating point rounding surprises. */
	public double squaredDistanceTo(double px, double py, double pz) {
		double dx = this.x + 0.5 - px;
		double dy = this.y + 0.5 - py;
		double dz = this.z + 0.5 - pz;
		return dx * dx + dy * dy + dz * dz;
	}

	public long chunkX() {
		return x >> 4;
	}

	public long chunkZ() {
		return z >> 4;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		if (!(o instanceof BlockPosData other)) {
			return false;
		}
		return x == other.x && y == other.y && z == other.z;
	}

	@Override
	public int hashCode() {
		return (x * 31 + y) * 31 + z;
	}

	@Override
	public String toString() {
		return x + ", " + y + ", " + z;
	}

	/** Human readable coordinate string, e.g. {@code "120, 64, -45"}. */
	public String format() {
		return String.format(Locale.ROOT, "%d, %d, %d", x, y, z);
	}
}
