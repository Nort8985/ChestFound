package com.nort8985.chestsearch.navigation;

/**
 * Converts a world position into a screen compass arrow pointing from the player to the target.
 *
 * <p>Minecraft's horizontal angle convention:
 * <ul>
 *     <li>yaw {@code 0} looks towards {@code +Z} (south), {@code 90} towards {@code -X} (west),
 *         {@code -90} towards {@code +X} (east), {@code 180} towards {@code -Z} (north);</li>
 *     <li>the bearing of a direction vector {@code (dx, dz)} is therefore
 *         {@code atan2(-dx, dz)} in degrees, with the same convention.</li>
 * </ul>
 *
 * <p>The relative angle is {@code targetBearing - yaw}, normalised to {@code [-180, 180)}, where
 * {@code 0} means "straight ahead", {@code +90} "to the right of the screen" and {@code -90} "to the
 * left of the screen". Getting this wrong is easy (the yaw sign flips), so the conversion lives in
 * this small pure-Java class and is covered by unit tests.
 */
public final class DirectionHelper {
	/** Number of arrow glyphs (8 compass directions). */
	public static final int ARROW_COUNT = 8;

	private DirectionHelper() {
	}

	/**
	 * Bearing of the vector from {@code (fromX, fromZ)} to {@code (toX, toZ)} in degrees, using the
	 * Minecraft yaw convention (0 = south, 90 = west, -90 = east, 180 = north).
	 */
	public static double bearingDegrees(double fromX, double fromZ, double toX, double toZ) {
		double dx = toX - fromX;
		double dz = toZ - fromZ;
		return Math.toDegrees(Math.atan2(-dx, dz));
	}

	/**
	 * Angle of the target relative to where the player is looking.
	 *
	 * @param playerYaw          the player's yaw in degrees (see class docs for the convention)
	 * @param fromX/fromZ        player position
	 * @param toX/toZ            target position
	 * @return value in {@code [-180, 180)}; {@code 0} = ahead, {@code +90} = right, {@code -90} = left
	 */
	public static double relativeAngle(double playerYaw, double fromX, double fromZ, double toX, double toZ) {
		double delta = bearingDegrees(fromX, fromZ, toX, toZ) - playerYaw;
		return normalize(delta);
	}

	/** Normalises an angle to {@code [-180, 180)}. */
	public static double normalize(double degrees) {
		double value = degrees % 360.0;
		if (value >= 180.0) {
			value -= 360.0;
		}
		if (value < -180.0) {
			value += 360.0;
		}
		return value;
	}

	/**
	 * Index of the arrow to show for a relative angle: 0 = up, then clockwise by 45 degrees.
	 * {@code +45} degrees (front-right on screen) therefore maps to index 1.
	 */
	public static int arrowIndex(double relativeDegrees) {
		double normalized = normalize(relativeDegrees);
		int index = (int) Math.round(normalized / (360.0 / ARROW_COUNT));
		return ((index % ARROW_COUNT) + ARROW_COUNT) % ARROW_COUNT;
	}

	/** Unicode arrows in clockwise order starting at "up" (screen-relative). */
	private static final String[] ARROWS = {
			"\u2191", // up
			"\u2197", // up-right
			"\u2192", // right
			"\u2198", // down-right
			"\u2193", // down
			"\u2199", // down-left
			"\u2190", // left
			"\u2196", // up-left
	};

	/** The arrow glyph for a relative angle. */
	public static String arrowFor(double relativeDegrees) {
		return ARROWS[arrowIndex(relativeDegrees)];
	}
}
