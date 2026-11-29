package com.nort8985.chestsearch.client;

import com.nort8985.chestsearch.gui.theme.Theme;
import com.nort8985.chestsearch.navigation.ChestWaypoint;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;

/**
 * Draws the navigation strip for the focused waypoint: direction arrow, distance, coordinates and
 * a stop hint.
 *
 * <p>Registered through the current Fabric HUD API ({@code HudElementRegistry}) right above the
 * chat, so it sits on top of the hotbar but under chat messages.
 */
public final class HudOverlay {
	private static final Identifier ID = Identifier.of("chestsearch", "waypoint_hud");

	private HudOverlay() {
	}

	public static void register() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, ID, HudOverlay::render);
	}

	private static void render(DrawContext context, RenderTickCounter tickCounter) {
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
		ChestWaypoint waypoint = mod.getWaypoints().focused();
		if (waypoint == null) {
			return;
		}
		String dimension = world.getRegistryKey().getValue().toString();
		if (!waypoint.getDimension().equals(dimension)) {
			return;
		}

		double distance = waypoint.distanceTo(player.getX(), player.getY(), player.getZ());
		double targetX = waypoint.x();
		double targetZ = waypoint.z();
		double dx = targetX - player.getX();
		double dz = targetZ - player.getZ();

		// Bearing relative to the direction the player is facing.
		double targetAngle = Math.toDegrees(Math.atan2(-dx, dz));
		double playerAngle = -player.getYaw() % 360.0;
		double relative = ((targetAngle - playerAngle) % 360.0 + 540.0) % 360.0 - 180.0;

		int screenWidth = client.getWindow().getScaledWidth();
		int screenHeight = client.getWindow().getScaledHeight();
		int width = 150;
		int height = 30;
		int x = screenWidth / 2 - width / 2;
		int y = screenHeight - 74;

		context.fill(x - 1, y - 1, x + width + 1, y + height + 1, Theme.PANEL_BORDER);
		context.fill(x, y, x + width, y + height, 0xC0101419);
		context.fill(x, y, x + 2, y + height, Theme.ACCENT);

		String arrow = arrowFor(relative);
		context.drawTextWithShadow(client.textRenderer, arrow, x + 6, y + 5, Theme.ACCENT);
		context.drawTextWithShadow(client.textRenderer, waypoint.getLabel(), x + 20, y + 5, Theme.TEXT_PRIMARY);

		String distanceText = String.format(java.util.Locale.ROOT, "%.0f m", distance);
		context.drawTextWithShadow(client.textRenderer, distanceText, x + width - 6 - client.textRenderer.getWidth(distanceText),
				y + 5, Theme.SUCCESS);

		String coords = (int) Math.floor(targetX) + ", " + (int) Math.floor(waypoint.y()) + ", " + (int) Math.floor(targetZ);
		context.drawTextWithShadow(client.textRenderer, coords, x + 20, y + 16, Theme.TEXT_SECONDARY);
		// (the coordinate row shares its line with the clear hint; hint is drawn first so it wins
		//  when the window is too narrow)

		String hint = Keybinds.clearWaypointsKey().getString();
		context.drawTextWithShadow(client.textRenderer, "[" + hint + "] clear", x + 6, y + 16, Theme.TEXT_MUTED);
	}

	/** One of 8 arrows for the relative bearing. */
	public static String arrowFor(double relativeDegrees) {
		double r = ((relativeDegrees % 360.0) + 360.0) % 360.0;
		if (r < 22.5 || r >= 337.5) {
			return "\u2191";
		}
		if (r < 67.5) {
			return "\u2197";
		}
		if (r < 112.5) {
			return "\u2192";
		}
		if (r < 157.5) {
			return "\u2198";
		}
		if (r < 202.5) {
			return "\u2193";
		}
		if (r < 247.5) {
			return "\u2199";
		}
		if (r < 292.5) {
			return "\u2190";
		}
		return "\u2196";
	}
}
