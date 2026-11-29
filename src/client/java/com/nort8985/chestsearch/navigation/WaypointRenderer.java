package com.nort8985.chestsearch.navigation;

import com.nort8985.chestsearch.client.ChestSearchClient;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShapes;

import java.util.List;

/**
 * Draws the chest markers in the world.
 *
 * <p>Implementation notes for 1.21.11:
 * <ul>
 *     <li>Markers are drawn during {@code WorldRenderEvents.AFTER_ENTITIES}, where the world
 *         vertex consumers are still usable and the camera matrix is already applied.</li>
 *     <li>All coordinates are camera relative, which is what the world render pipeline expects.</li>
 *     <li>Geometry goes through the vanilla {@link VertexRendering#drawOutline} helper instead of
 *         hand written vertices. Since 1.21.11 a line vertex carries the line width as an
 *         <em>attribute</em>, and the helper is the only supported way to emit vertices that match
 *         the layer's vertex format. Writing a vertex with the wrong element set corrupts the
 *         shared world buffer builder, which is what made the whole interface vanish.</li>
 *     <li>Only waypoints of the current dimension and only positions in loaded chunks are drawn.</li>
 *     <li>The whole callback is guarded: drawing is decoration, and a broken marker may never take
 *         the frame (or any later GUI) down with it.</li>
 * </ul>
 */
public final class WaypointRenderer {
	/** Search radius in blocks for the "is this chunk loaded" check; markers outside are skipped. */
	private static final double MAX_RENDER_DISTANCE = 512.0;
	/** Width in pixels of a marker outline. Part of the vertex data in 1.21.11. */
	private static final float LINE_WIDTH = 2.0f;

	/** Set after a failure so a broken frame is never retried in a tight loop. */
	private static boolean disabledAfterError;
	private static int loggedErrors;
	/** Whether the "markers are being drawn" line has been logged in this session. */
	private static boolean loggedFirstFrame;

	private WaypointRenderer() {
	}

	public static void register() {
		WorldRenderEvents.AFTER_ENTITIES.register(WaypointRenderer::renderSafely);
	}

	/**
	 * Never lets an exception escape into the world renderer.
	 *
	 * <p>An exception thrown from a render callback aborts the rest of the frame (world, HUD and any
	 * open screen), which is exactly the "everything disappears" symptom. Failing softly here keeps
	 * the game playable; the error is logged once with a full stack trace so it stays diagnosable.
	 */
	private static void renderSafely(WorldRenderContext context) {
		if (disabledAfterError) {
			return;
		}
		try {
			render(context);
		} catch (RuntimeException | LinkageError e) {
			disabledAfterError = true;
			if (loggedErrors++ < 1) {
				ChestSearchClient.LOGGER.error("Waypoint rendering failed and is now disabled for this session", e);
			}
		}
	}

	private static void render(WorldRenderContext context) {
		ChestSearchClient mod = ChestSearchClient.get();
		if (mod == null) {
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		ClientPlayerEntity player = client.player;
		ClientWorld world = client.world;
		if (player == null || world == null || client.options.hudHidden) {
			return;
		}
		if (!mod.getConfig().config.waypointsEnabled || !mod.getWaypoints().isVisible()) {
			return;
		}

		String dimension = world.getRegistryKey().getValue().toString();
		List<ChestWaypoint> waypoints = mod.getWaypoints().inDimension(dimension);
		if (waypoints.isEmpty()) {
			return;
		}

		// The camera position from the render state is the authoritative value for this frame; the
		// camera object itself is not part of the 1.21.11 world render context.
		Vec3d camera = context.worldState() != null && context.worldState().cameraRenderState != null
				? context.worldState().cameraRenderState.pos
				: player.getEyePos();

		MatrixStack matrices = context.matrices();
		VertexConsumerProvider consumers = context.consumers();
		if (matrices == null || consumers == null) {
			return;
		}

		RenderLayer layer = RenderLayers.lines();
		int maxDistance = mod.getConfig().config.waypointMaxDistance;

		// One line at the start of rendering is worth a lot when a log has to be read later: it
		// tells whether the marker code ran at all in a session where the interface broke.
		if (!loggedFirstFrame) {
			loggedFirstFrame = true;
			ChestSearchClient.LOGGER.info("Waypoint markers active ({} in {}), drawing through {}",
					waypoints.size(), dimension, layer);
		}

		matrices.push();
		try {
			VertexConsumer buffer = consumers.getBuffer(layer);

			for (ChestWaypoint waypoint : waypoints) {
				double distance = waypoint.distanceTo(camera.x, camera.y, camera.z);
				if (distance > MAX_RENDER_DISTANCE) {
					continue;
				}
				if (maxDistance > 0 && distance > maxDistance) {
					continue;
				}
				int blockX = (int) Math.floor(waypoint.x());
				int blockZ = (int) Math.floor(waypoint.z());
				if (!world.isChunkLoaded(blockX, blockZ)) {
					// Never draw markers for chunks the client does not have, and never show them as
					// "tracked" either: the strip would claim a location the game cannot confirm.
					continue;
				}
				drawMarker(matrices, buffer, waypoint, camera);
			}
		} finally {
			matrices.pop();
		}

		// Labels are drawn on top of the world using the text renderer. They are optional: if any
		// part of the text pipeline misbehaves the markers themselves still render.
		if (mod.getConfig().config.waypointLabels) {
			try {
				renderLabels(client, context, camera, waypoints, maxDistance);
			} catch (RuntimeException e) {
				ChestSearchClient.LOGGER.debug("Waypoint labels skipped: {}", e.toString());
			}
		}
	}

	/**
	 * Draws one marker as a thin vertical box outline with a wider "head" box on top.
	 *
	 * <p>Box outlines are cheap, readable from every angle and, most importantly, use the same line
	 * path vanilla uses for block outlines, so they cannot desynchronise the vertex format.
	 */
	private static void drawMarker(MatrixStack matrices, VertexConsumer buffer, ChestWaypoint waypoint,
			Vec3d camera) {
		double x = waypoint.x() - camera.x;
		double y = waypoint.markerHeight() - camera.y;
		double z = waypoint.z() - camera.z;
		int color = waypoint.getColor();
		// Vanilla expects ARGB with the alpha in the top byte.
		int argb = (int) (0.85f * 255) << 24 | (color & 0x00FFFFFF);

		double headSize = waypoint.isFocused() ? 0.36 : 0.24;
		double pinHeight = waypoint.isFocused() ? 1.4 : 0.9;

		// The pin: a thin box from the container block up to the marker head.
		drawBox(matrices, buffer, x, y, z, 0.05, Math.max(0.05, pinHeight), 0.05, argb);
		// The head: a slightly larger cube so the marker is obvious from far away.
		drawBox(matrices, buffer, x, y + pinHeight, z, headSize, headSize, headSize, argb);
	}

	/**
	 * Box outline whose base sits at {@code (x, y, z)} and which grows upwards by {@code height}.
	 *
	 * <p>Delegating to {@link VertexRendering#drawOutline} keeps the vertex layout exactly what the
	 * line layer expects, including the line width attribute added in 1.21.11.
	 */
	private static void drawBox(MatrixStack matrices, VertexConsumer buffer, double x, double y, double z,
			double halfX, double height, double halfZ, int argb) {
		double top = y + Math.max(0.05, height);
		VertexRendering.drawOutline(matrices, buffer,
				VoxelShapes.cuboid(x - halfX, y, z - halfZ, x + halfX, top, z + halfZ),
				0.0, 0.0, 0.0, argb, LINE_WIDTH);
	}

	private static void renderLabels(MinecraftClient client, WorldRenderContext context, Vec3d camera,
			List<ChestWaypoint> waypoints, int maxDistance) {
		VertexConsumerProvider consumers = context.consumers();
		MatrixStack matrices = context.matrices();
		if (consumers == null || matrices == null || client.world == null) {
			return;
		}
		TextRenderer font = client.textRenderer;

		for (ChestWaypoint waypoint : waypoints) {
			double distance = waypoint.distanceTo(camera.x, camera.y, camera.z);
			if (distance > MAX_RENDER_DISTANCE || (maxDistance > 0 && distance > maxDistance)) {
				continue;
			}
			int blockX = (int) Math.floor(waypoint.x());
			int blockZ = (int) Math.floor(waypoint.z());
			if (!client.world.isChunkLoaded(blockX, blockZ)) {
				continue;
			}
			double x = waypoint.x() - camera.x;
			double y = waypoint.markerHeight() + 1.6 - camera.y;
			double z = waypoint.z() - camera.z;
			double scale = Math.max(0.02, Math.min(0.05, 0.35 / Math.max(4.0, distance) * 2.0));

			matrices.push();
			try {
				matrices.translate(x, y, z);
				matrices.scale(-(float) scale, -(float) scale, (float) scale);
				var textMatrix = matrices.peek();
				String label = waypoint.getLabel() + "  " + (int) distance + "m";
				float width = font.getWidth(label) / 2f;
				// The font picks the text layer itself. It only works on an immediate provider, so
				// the batch is flushed straight after — a non-immediate provider would keep the
				// glyphs queued and fail later with a cast error.
				font.draw(Text.literal(label), -width, 0f, waypoint.getColor(), false,
						textMatrix.getPositionMatrix(), consumers, TextRenderer.TextLayerType.NORMAL,
						0x40000000, 0xF000F0);
				if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
					immediate.drawCurrentLayer();
				}
			} finally {
				matrices.pop();
			}
		}
	}
}
