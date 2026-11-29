package com.nort8985.chestsearch.navigation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Locks down the compass-arrow maths.
 *
 * <p>These tests exist because the naive implementation (subtracting {@code -yaw} instead of
 * {@code yaw}) mirrors the arrow left-to-right: a chest to the player's right was shown as being to
 * the left. Every case below states where the player looks and where the chest is, and asserts the
 * arrow that ends up on screen.
 */
class DirectionHelperTest {
	private static final String UP = "\u2191";
	private static final String UP_RIGHT = "\u2197";
	private static final String RIGHT = "\u2192";
	private static final String DOWN_RIGHT = "\u2198";
	private static final String DOWN = "\u2193";
	private static final String DOWN_LEFT = "\u2199";
	private static final String LEFT = "\u2190";
	private static final String UP_LEFT = "\u2196";

	/** "Player at the origin looking south (+Z), chest at ..." — Minecraft yaw convention. */
	private static String arrowAhead(double yaw, double toX, double toZ) {
		return DirectionHelper.arrowFor(DirectionHelper.relativeAngle(yaw, 0, 0, toX, toZ));
	}

	@Test
	@DisplayName("bearing: +Z south, -Z north, +X east, -X west")
	void bearingFollowsMinecraftYawConvention() {
		assertEquals(0.0, DirectionHelper.bearingDegrees(0, 0, 0, 10), 1e-9, "south");
		assertEquals(180.0, Math.abs(DirectionHelper.bearingDegrees(0, 0, 0, -10)), 1e-9, "north");
		assertEquals(-90.0, DirectionHelper.bearingDegrees(0, 0, 10, 0), 1e-9, "east");
		assertEquals(90.0, DirectionHelper.bearingDegrees(0, 0, -10, 0), 1e-9, "west");
	}

	@Test
	@DisplayName("looking south (yaw 0): east is on the left, west on the right")
	void lookSouth() {
		assertEquals(UP, arrowAhead(0, 0, 10), "south chest is straight ahead");
		assertEquals(DOWN, arrowAhead(0, 0, -10), "north chest is behind");
		// Facing south, your left hand points east and your right hand points west.
		assertEquals(LEFT, arrowAhead(0, 10, 0), "east chest (+X) is on the left");
		assertEquals(RIGHT, arrowAhead(0, -10, 0), "west chest (-X) is on the right");
	}

	@Test
	@DisplayName("looking east (yaw -90): chest ahead is up, not mirrored")
	void lookEast() {
		assertEquals(UP, arrowAhead(-90, 10, 0), "east chest is straight ahead");
		assertEquals(UP, arrowAhead(270, 10, 0), "yaw also arrives normalised to 270");
		assertEquals(RIGHT, arrowAhead(-90, 0, 10), "south chest is on the right when facing east");
		assertEquals(LEFT, arrowAhead(-90, 0, -10), "north chest is on the left when facing east");
		assertEquals(DOWN, arrowAhead(-90, -10, 0), "west chest is behind when facing east");
	}

	@Test
	@DisplayName("looking west (yaw +90) mirrors the east case")
	void lookWest() {
		assertEquals(UP, arrowAhead(90, -10, 0), "west chest is straight ahead");
		assertEquals(RIGHT, arrowAhead(90, 0, -10), "north chest is on the right when facing west");
		assertEquals(LEFT, arrowAhead(90, 0, 10), "south chest is on the left when facing west");
		assertEquals(DOWN, arrowAhead(90, 10, 0), "east chest is behind when facing west");
	}

	@Test
	@DisplayName("looking north (yaw 180): chest ahead is up, not mirrored")
	void lookNorth() {
		assertEquals(UP, arrowAhead(180, 0, -10), "north chest is straight ahead");
		assertEquals(LEFT, arrowAhead(180, -10, 0), "west chest is on the left when facing north");
		assertEquals(RIGHT, arrowAhead(180, 10, 0), "east chest is on the right when facing north");
		assertEquals(DOWN, arrowAhead(180, 0, 10), "south chest is behind");
	}

	@Test
	@DisplayName("diagonals are not mirrored either")
	void diagonals() {
		// Facing south: south-east is ahead-left, south-west is ahead-right.
		assertEquals(UP_LEFT, arrowAhead(0, 10, 10), "SE chest is front-left");
		assertEquals(UP_RIGHT, arrowAhead(0, -10, 10), "SW chest is front-right");
		assertEquals(DOWN_LEFT, arrowAhead(0, 10, -10), "NE chest is back-left");
		assertEquals(DOWN_RIGHT, arrowAhead(0, -10, -10), "NW chest is back-right");
	}

	@Test
	@DisplayName("relative angle is normalised to [-180, 180)")
	void normalisation() {
		// The interval is half-open, so an exact -180 stays -180 and +180 does not exist; both
		// describe the same "directly behind" direction and map to the same arrow.
		assertEquals(-180.0, DirectionHelper.normalize(-180.0), 1e-9);
		assertEquals(-180.0, DirectionHelper.normalize(180.0), 1e-9);
		assertEquals(-170.0, DirectionHelper.normalize(190.0), 1e-9);
		assertEquals(170.0, DirectionHelper.normalize(170.0), 1e-9);
		assertEquals(0.0, DirectionHelper.normalize(360.0), 1e-9);
		assertEquals(-90.0, DirectionHelper.normalize(630.0), 1e-9);
		for (double value = -1000; value <= 1000; value += 0.5) {
			double normalised = DirectionHelper.normalize(value);
			assertTrue(normalised >= -180.0 && normalised < 180.0,
					"normalize(" + value + ") returned " + normalised);
			double turns = Math.rint((value - normalised) / 360.0);
			assertEquals(0.0, Math.abs(value - normalised - turns * 360.0), 1e-6,
					"normalize(" + value + ") changed the direction");
		}
	}


	@Test
	@DisplayName("+180 and -180 describe the same direction and show the same arrow")
	void behindIsUnambiguous() {
		assertEquals(DirectionHelper.arrowFor(-180.0), DirectionHelper.arrowFor(180.0));
		assertEquals(DOWN, DirectionHelper.arrowFor(180.0));
	}

	@Test
	@DisplayName("arrow index wraps around 8 sectors")
	void arrowIndexWraps() {
		assertEquals(0, DirectionHelper.arrowIndex(0));
		assertEquals(0, DirectionHelper.arrowIndex(22.4));
		assertEquals(1, DirectionHelper.arrowIndex(22.6));
		assertEquals(2, DirectionHelper.arrowIndex(90));
		assertEquals(4, DirectionHelper.arrowIndex(180));
		assertEquals(4, DirectionHelper.arrowIndex(-180));
		assertEquals(6, DirectionHelper.arrowIndex(-90));
		assertEquals(0, DirectionHelper.arrowIndex(359.9));
	}

	@Test
	@DisplayName("target exactly at the player does not produce NaN arrows")
	void samePositionIsSafe() {
		assertEquals(UP, arrowAhead(0, 0, 0));
	}
}
