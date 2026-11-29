package com.nort8985.chestsearch.navigation;

import com.nort8985.chestsearch.client.ChestSearchClient;
import com.nort8985.chestsearch.gui.theme.Theme;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Draws the chest markers in the world.
 *
 * <p>Implementation notes for 1.21.11:
 * <ul>
 *     <li>Markers are drawn during {@code WorldRenderEvents.AFTER_ENTITIES}, where the world
 *         vertex consumers are still usable and the camera matrix is already applied.</li>
 *     <li>All coordinates are camera relative, which is what the world render pipeline expects.</li>
 *     <li>Lines use the vanilla {@code RenderLayers.lines()} layer, which needs no custom shader or
 *         texture and works with depth testing (so markers are hidden behind terrain unless the
 *         "through blocks" option is enabled).</li>
 *     <li>Only waypoints of the current dimension and only positions in loaded chunks are drawn.</li>
 * </ul>
 */
public final class WaypointRenderer {
	/** Search radius in blocks for the "is this chunk loaded" check; markers outside are skipped. */
	private static final double MAX_RENDER_DISTANCE = 512.0;

	private WaypointRenderer() {
	}

	public static void register() {
		WorldRenderEvents.AFTER_ENTITIES.register(WaypointRenderer::render);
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

		matrices.push();
		try {
			Matrix4f matrix = matrices.peek().getPositionMatrix();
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
				drawMarker(buffer, matrix, waypoint, camera);
			}
		} finally {
			matrices.pop();
		}

		// Labels are drawn on top of the world using the text renderer. They are optional: if any
		// part of the text pipeline misbehaves the markers themselves still render.
		if (mod.getConfig().config.waypointLabels) {
			try {
				renderLabels(client, context, camera, waypoints, dimension, maxDistance);
			} catch (RuntimeException e) {
				ChestSearchClient.LOGGER.debug("Waypoint labels skipped: {}", e.toString());
			}
		}
	}

	private static void drawMarker(VertexConsumer buffer, Matrix4f matrix, ChestWaypoint waypoint, Vec3d camera) {
		double x = waypoint.x() - camera.x;
		double y = waypoint.markerHeight() - camera.y;
		double z = waypoint.z() - camera.z;
		int color = waypoint.getColor();
		float a = 0.85f;
		float r = ((color >> 16) & 0xFF) / 255f;
		float g = ((color >> 8) & 0xFF) / 255f;
		float b = (color & 0xFF) / 255f;

		double size = waypoint.isFocused() ? 0.35 : 0.22;
		double height = waypoint.isFocused() ? 1.4 : 0.9;

		// A vertical "pin" from the storage to the marker head.
		line(buffer, matrix, x, y, z, x, y + height, z, r, g, b, a);

		// A diamond shaped head built from four lines, visible from every angle.
		double top = y + height + size;
		double bottom = y + height - size;
		line(buffer, matrix, x, top, z, x + size, y + height, z, r, g, b, a);
		line(buffer, matrix, x + size, y + height, z, x, bottom, z, r, g, b, a);
		line(buffer, matrix, x, bottom, z, x - size, y + height, z, r, g, b, a);
		line(buffer, matrix, x - size, y + height, z, x, top, z, r, g, b, a);
		line(buffer, matrix, x, y + height, z + size, x, y + height, z - size, r, g, b, a);
		line(buffer, matrix, x + size, y + height, z, x - size, y + height, z, r, g, b, a);
	}

	private static void line(VertexConsumer buffer, Matrix4f matrix, double x1, double y1, double z1,
			double x2, double y2, double z2, float r, float g, float b, float a) {
		buffer.vertex(matrix, (float) x1, (float) y1, (float) z1).color(r, g, b, a).normal(0f, 1f, 0f);
		buffer.vertex(matrix, (float) x2, (float) y2, (float) z2).color(r, g, b, a).normal(0f, 1f, 0f);
	}

	private static void renderLabels(MinecraftClient client, WorldRenderContext context, Vec3d camera,
			List<ChestWaypoint> waypoints, String dimension, int maxDistance) {
		VertexConsumerProvider consumers = context.consumers();
		if (consumers == null) {
			return;
		}
		MatrixStack matrices = context.matrices();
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
			double y = waypoint.markerHeight() + 1.2 - camera.y;
			double z = waypoint.z() - camera.z;
			double scale = Math.max(0.02, Math.min(0.05, 0.35 / Math.max(4.0, distance) * 2.0));

			matrices.push();
			try {
				matrices.translate(x, y, z);
				matrices.scale(-(float) scale, -(float) scale, (float) scale);
				var textMatrix = matrices.peek();
				String label = waypoint.getLabel() + "  " + (int) distance + "m";
				float width = font.getWidth(label) / 2f;
				font.draw(Text.literal(label), -width, 0f, waypoint.getColor(), false, textMatrix.getPositionMatrix(),
						consumers, TextRenderer.TextLayerType.NORMAL, 0x64000000, 0xF000F0);
			} catch (RuntimeException e) {
				// Text rendering must never break the frame.
			} finally {
				matrices.pop();
			}
		}
	}
}
