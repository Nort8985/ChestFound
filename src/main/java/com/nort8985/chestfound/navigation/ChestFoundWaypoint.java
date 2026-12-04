package com.nort8985.chestfound.navigation;

import com.nort8985.chestfound.data.BlockPosData;
import com.nort8985.chestfound.data.ChestData;
import com.nort8985.chestfound.data.StorageType;

/**
 * A marker pointing at one stored container.
 *
 * <p>Holds a snapshot of everything the renderer and the HUD need so neither has to look at the
 * database during drawing.
 */
public final class ChestFoundWaypoint {
	/** ARGB colours cycled through when several markers are active. */
	private static final int[] COLORS = {
			0xFF6FA8DC, 0xFF74C365, 0xFFFFD86B, 0xFFE06C75, 0xFFB79CE8, 0xFF57C7C0
	};

	private final String storageId;
	private final int color;
	private String label;
	private StorageType type;
	private String dimension;
	private double x;
	private double y;
	private double z;
	private BlockPosData primaryPos;
	private BlockPosData secondaryPos;
	private boolean focused;

	ChestFoundWaypoint(ChestData storage) {
		this.storageId = storage.getId();
		this.color = COLORS[Math.abs(storage.getId().hashCode()) % COLORS.length];
		update(storage);
	}

	/** Refreshes position and label; keeps the emphasis flag. */
	public void update(ChestData storage) {
		double[] center = storage.getCenter();
		this.x = center[0];
		this.y = center[1];
		this.z = center[2];
		this.type = storage.getType();
		this.dimension = storage.getDimension();
		this.primaryPos = storage.getPos();
		this.secondaryPos = storage.getSecondaryPos();
		this.label = com.nort8985.chestfound.search.ContainerNaming.describe(storage);
	}

	public String getStorageId() {
		return storageId;
	}

	public String getLabel() {
		return label;
	}

	public StorageType getType() {
		return type;
	}

	public String getDimension() {
		return dimension;
	}

	public double x() {
		return x;
	}

	public double y() {
		return y;
	}

	public double z() {
		return z;
	}

	public BlockPosData getPrimaryPos() {
		return primaryPos;
	}

	public BlockPosData getSecondaryPos() {
		return secondaryPos;
	}

	public boolean isDouble() {
		return secondaryPos != null;
	}

	public int getColor() {
		return color;
	}

	public boolean isFocused() {
		return focused;
	}

	public void setFocused(boolean focused) {
		this.focused = focused;
	}

	/** Distance to a point in the same dimension. */
	public double distanceTo(double px, double py, double pz) {
		double dx = x - px;
		double dy = y - py;
		double dz = z - pz;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/**
	 * The y coordinate the marker floats at: one block above the storage top, for double chests
	 * above the higher half.
	 */
	public double markerHeight() {
		return y + 1.0;
	}

	@Override
	public String toString() {
		return label + " (" + (int) x + ", " + (int) y + ", " + (int) z + ")";
	}
}
