package com.nort8985.chestfound.navigation;

import com.nort8985.chestfound.client.ChestFoundClient;
import com.nort8985.chestfound.util.RenderGuard;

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
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShapes;

import java.util.List;

/**
 * Draws the chest markers in the world.
 *
 * <p>Rendering rules for 1.21.11 — every one of them exists because the previous version made the
 * whole interface disappear (the game kept running, the HUD and every menu stayed blank):
 *
 * <ul>
 *     <li><b>Own buffer.</b> The markers are written to a private, immediately drawn provider owned
 *         by this renderer. They used to be written into the world renderer's shared
 *         {@code consumers}, which belongs to the level render pipeline: once a mod flushes that
 *         provider itself, the layers vanilla still expects to draw are left half written, and the
 *         later GUI pass ends up with nothing drawn.</li>
 *     <li><b>No manual flush of shared buffers.</b> The private provider is drawn by this renderer
 *         only, after its own vertices are queued, so no vanilla layer is touched.</li>
 *     <li><b>Geometry through {@link VertexRendering#drawOutline}.</b> Since 1.21.11 a line vertex
 *         carries the line width as an attribute; hand written vertices with the wrong element set
 *         corrupt the buffer.</li>
 *     <li><b>{@code BEFORE_DEBUG_RENDER} instead of {@code AFTER_ENTITIES}.</b> That is the stage
 *         Fabric documents for "lines, overlays and other content similar to vanilla debug
 *         renders", i.e. exactly this. It runs after the main pass, so a marker can never interfere
 *         with the entity/terrain layers.</li>
 *     <li><b>Guarded callback.</b> Nothing here may throw into the level renderer. A failure is
 *         reported at most once every five seconds and only disables the markers, never the frame.</li>
 * </ul>
 */
public final class WaypointRenderer {
	/** Search radius in blocks for the "is this chunk loaded" check; markers outside are skipped. */
	private static final double MAX_RENDER_DISTANCE = 512.0;
	/** Width in pixels of a marker outline. Part of the vertex data in 1.21.11. */
	private static final float LINE_WIDTH = 2.0f;
	/** Rate limited reporting, so a broken frame does not flood the log. */
	private static final RenderGuard GUARD = new RenderGuard("waypoint-render");

	/** Set after a failure so a broken frame is never retried in a tight loop. */
	private static boolean disabledAfterError;
	/** Whether the "markers are being drawn" line has been logged in this session. */
	private static boolean loggedFirstFrame;
	/**
	 * Own buffer for the markers. It is never handed to vanilla and never shared with another
	 * renderer, so flushing it cannot disturb the level render pipeline.
	 *
	 * <p>Both the provider and its allocator live for the whole session on purpose: the allocator
	 * owns off-heap memory and this API has no close, so re-creating it per world would leak. It is
	 * simply reused across worlds.
	 */
	private static VertexConsumerProvider.Immediate markerBuffer;

	private WaypointRenderer() {
	}

	public static void register() {
		WorldRenderEvents.BEFORE_DEBUG_RENDER.register(WaypointRenderer::renderSafely);
	}

	/**
	 * Never lets an exception escape into the world renderer.
	 *
	 * <p>An exception thrown from a render callback aborts the rest of the frame (world, HUD and any
	 * open screen), which is exactly the "everything disappears" symptom. Failing softly here keeps
	 * the game playable.
	 */
	private static void renderSafely(WorldRenderContext context) {
		if (disabledAfterError) {
			return;
		}
		try {
			render(context);
		} catch (RuntimeException | LinkageError e) {
			disabledAfterError = true;
			GUARD.fail(ChestFoundClient.LOGGER,
					"Waypoint rendering failed and is now disabled for this session", e);
		}
	}

	/**
	 * Resets the one-shot state when a world is joined, so a new session can try again instead of
	 * inheriting a previous failure.
	 */
	public static void resetForNewWorld() {
		disabledAfterError = false;
		loggedFirstFrame = false;
		GUARD.reset();
	}

	private static void render(WorldRenderContext context) {
		ChestFoundClient mod = ChestFoundClient.get();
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
		List<ChestFoundWaypoint> waypoints = mod.getWaypoints().inDimension(dimension);
		if (waypoints.isEmpty()) {
			return;
		}

		// The camera position from the render state is the authoritative value for this frame; the
		// camera object itself is not part of the 1.21.11 world render context.
		Vec3d camera = context.worldState() != null && context.worldState().cameraRenderState != null
				? context.worldState().cameraRenderState.pos
				: player.getEyePos();

		MatrixStack matrices = context.matrices();
		if (matrices == null) {
			return;
		}

		int maxDistance = mod.getConfig().config.waypointMaxDistance;
		VertexConsumerProvider.Immediate buffer = markerBuffer();
		RenderLayer layer = RenderLayers.lines();

		// One line at the start of rendering is worth a lot when a log has to be read later: it
		// tells whether the marker code ran at all in a session where the interface broke.
		if (!loggedFirstFrame) {
			loggedFirstFrame = true;
			ChestFoundClient.LOGGER.info("Waypoint markers active ({} in {}), drawing through {}",
					waypoints.size(), dimension, layer);
		}

		matrices.push();
		try {
			VertexConsumer consumer = buffer.getBuffer(layer);
			for (ChestFoundWaypoint waypoint : waypoints) {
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
					// Never draw markers for chunks the client does not have, and never show them
					// as "tracked" either: the strip would claim a location the game cannot confirm.
					continue;
				}
				drawMarker(matrices, consumer, waypoint, camera);
			}
			// Labels go into their own text layer of the same private provider.
			if (mod.getConfig().config.waypointLabels) {
				try {
					renderLabels(client, buffer, matrices, camera, waypoints, maxDistance);
				} catch (RuntimeException e) {
					ChestFoundClient.LOGGER.debug("Waypoint labels skipped: {}", e.toString());
				}
			}
			// Flush only the private provider: this draws our own layers and touches nothing that
			// belongs to the level renderer.
			buffer.draw();
		} finally {
			matrices.pop();
		}
	}

	/** Lazily creates the private provider. Never shared with other mods or with vanilla. */
	private static VertexConsumerProvider.Immediate markerBuffer() {
		VertexConsumerProvider.Immediate buffer = markerBuffer;
		if (buffer == null) {
			buffer = VertexConsumerProvider.immediate(new BufferAllocator(1536));
			markerBuffer = buffer;
		}
		return buffer;
	}

	/**
	 * Draws one marker as a thin vertical box outline with a wider "head" box on top.
	 *
	 * <p>Box outlines are cheap, readable from every angle and, most importantly, use the same line
	 * path vanilla uses for block outlines, so they cannot desynchronise the vertex format.
	 */
	private static void drawMarker(MatrixStack matrices, VertexConsumer buffer, ChestFoundWaypoint waypoint,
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

	private static void renderLabels(MinecraftClient client, VertexConsumerProvider buffer, MatrixStack matrices,
			Vec3d camera, List<ChestFoundWaypoint> waypoints, int maxDistance) {
		if (client.world == null) {
			return;
		}
		TextRenderer font = client.textRenderer;

		for (ChestFoundWaypoint waypoint : waypoints) {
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
				// The font picks the text layer itself; the private provider draws it on our flush.
				font.draw(Text.literal(label), -width, 0f, waypoint.getColor(), false,
						textMatrix.getPositionMatrix(), buffer, TextRenderer.TextLayerType.NORMAL,
						0x40000000, 0xF000F0);
			} finally {
				matrices.pop();
			}
		}
	}
}
