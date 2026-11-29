package com.nort8985.chestsearch.navigation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exhaustive cross-check of {@link DirectionHelper} against an independent reference model.
 *
 * <p>The reference does not use the {@code atan2(-dx, dz)} bearing formula at all. It builds the
 * camera basis from the yaw and projects the target onto it:
 *
 * <pre>
 *   look  f = (-sin yaw, cos yaw)      (x, z) — matches Minecraft's yaw convention
 *   right r = f x up  = (-cos yaw, -sin yaw)
 *   relative = atan2(target·r, target·f)
 * </pre>
 *
 * If the sign of the yaw is ever flipped again, this test fails for every direction except the two
 * straight ones, which is exactly the "the arrow points the wrong way" bug it guards against.
 */
class DirectionHelperReferenceTest {
	/** Reference implementation: relative angle in degrees, 0 = ahead, +90 = right. */
	private static double referenceRelative(double yawDegrees, double dx, double dz) {
		double yaw = Math.toRadians(yawDegrees);
		double fx = -Math.sin(yaw);
		double fz = Math.cos(yaw);
		double rx = -Math.cos(yaw);
		double rz = -Math.sin(yaw);
		return Math.toDegrees(Math.atan2(dx * rx + dz * rz, dx * fx + dz * fz));
	}

	private static double angleDifference(double a, double b) {
		double diff = (a - b) % 360.0;
		if (diff >= 180.0) {
			diff -= 360.0;
		}
		if (diff < -180.0) {
			diff += 360.0;
		}
		return Math.abs(diff);
	}

	@Test
	@DisplayName("relative angle matches the camera-basis reference for every yaw/direction pair")
	void matchesReferenceForAllDirections() {
		double[] yaws = {0, 15, 45, 90, 135, 180, -180, -135, -90, -45, -15, 270, 359};
		double[][] targets = {
				{0, 10}, {0, -10}, {10, 0}, {-10, 0},
				{10, 10}, {-10, 10}, {10, -10}, {-10, -10},
				{1, 30}, {-30, 7}, {0.5, -0.5}, {17, -3},
		};
		for (double yaw : yaws) {
			for (double[] target : targets) {
				double expected = referenceRelative(yaw, target[0], target[1]);
				double actual = DirectionHelper.relativeAngle(yaw, 0, 0, target[0], target[1]);
				String message = "yaw=" + yaw + " target=(" + target[0] + "," + target[1] + ")";
				assertTrue(angleDifference(expected, actual) < 1e-6,
						message + ": expected " + expected + " but got " + actual);
			}
		}
	}

	@Test
	@DisplayName("the displayed arrow always matches the reference sector")
	void arrowSectorMatchesReference() {
		String[] arrows = {"\u2191", "\u2197", "\u2192", "\u2198", "\u2193", "\u2199", "\u2190", "\u2196"};
		double[] yaws = {0, 30, 90, 180, -90, -120, 45, 200};
		double[][] targets = {
				{0, 10}, {0, -10}, {10, 0}, {-10, 0},
				{10, 10}, {-10, 10}, {10, -10}, {-10, -10},
		};
		for (double yaw : yaws) {
			for (double[] target : targets) {
				double reference = referenceRelative(yaw, target[0], target[1]);
				int expectedIndex = Math.floorMod((int) Math.round(reference / 45.0), 8);
				String actual = DirectionHelper.arrowFor(
						DirectionHelper.relativeAngle(yaw, 0, 0, target[0], target[1]));
				assertEquals(arrows[expectedIndex], actual,
						"yaw=" + yaw + " target=(" + target[0] + "," + target[1] + ")");
			}
		}
	}

	@Test
	@DisplayName("arrow rotates through the sectors in order while the player turns")
	void arrowSweepsInOrder() {
		// Player stands next to a chest and turns on the spot: the arrow must visit the sectors in
		// clockwise order and return to the start, without jumping or mirroring.
		double chestX = 5;
		double chestZ = 7;
		double playerX = chestX;      // chest is due south of the player, so a yaw of 0 shows "up"
		double playerZ = chestZ - 10;
		int previous = -1;
		int firstIndex = -1;
		int visited = 0;
		for (int step = 0; step < 360; step++) {
			double yaw = step;
			int index = DirectionHelper.arrowIndex(
					DirectionHelper.relativeAngle(yaw, playerX, playerZ, chestX, chestZ));
			if (firstIndex < 0) {
				firstIndex = index;
				previous = index;
				visited++;
				continue;
			}
			if (index != previous) {
				// Turning by one degree may only move the arrow by exactly one sector. Increasing yaw
				// turns the player clockwise, which rotates the relative arrow anticlockwise, so the
				// sector index must decrease by one (modulo 8) on every transition.
				int delta = Math.floorMod(index - previous, 8);
				assertEquals(7, delta, "arrow jumped from sector " + previous + " to " + index
						+ " at yaw " + step);
				previous = index;
				visited++;
			}
		}
		assertTrue(visited >= 8, "all eight sectors must be visited in a full turn, visited=" + visited);
		assertEquals(firstIndex, previous, "a full turn returns to the starting sector");
	}

	@Test
	@DisplayName("target exactly at the player does not produce NaN arrows")
	void samePositionIsSafe() {
		String arrow = DirectionHelper.arrowFor(DirectionHelper.relativeAngle(0, 3, 3, 3, 3));
		assertEquals("\u2191", arrow);
	}
}
