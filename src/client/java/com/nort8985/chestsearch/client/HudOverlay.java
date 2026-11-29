package com.nort8985.chestsearch.client;

import com.nort8985.chestsearch.gui.theme.Theme;
import com.nort8985.chestsearch.gui.widget.Draw;
import com.nort8985.chestsearch.navigation.ChestWaypoint;
import com.nort8985.chestsearch.navigation.DirectionHelper;
import com.nort8985.chestsearch.util.RenderGuard;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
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
	/** Rate limited failure reporting: logged at most once every five seconds. */
	private static final RenderGuard GUARD = new RenderGuard("waypoint-hud");
	/** After this many failures the strip stays off for the rest of the session. */
	private static final int MAX_FAILURES = 5;
	/** Set when the strip gave up; the HUD keeps working without it. */
	private static boolean disabledAfterError;

	private HudOverlay() {
	}

	public static void register() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, ID, HudOverlay::renderSafely);
	}

	/** Allows the strip to try again after a world change or a fixed failure. */
	public static void resetForNewWorld() {
		disabledAfterError = false;
		GUARD.reset();
	}

	/**
	 * Never lets an exception escape into the HUD renderer.
	 *
	 * <p>A throw inside a HUD element aborts the rest of the GUI pass, which makes the whole
	 * interface (hotbar, chat, any open screen) disappear. The strip is decoration, so a failure
	 * must degrade to "no strip" and stay logged instead of breaking the frame.
	 */
	private static void renderSafely(DrawContext context, RenderTickCounter tickCounter) {
		if (disabledAfterError) {
			return;
		}
		try {
			render(context, tickCounter);
		} catch (RuntimeException | LinkageError e) {
			if (GUARD.totalFailures() + 1 >= MAX_FAILURES) {
				disabledAfterError = true;
			}
			GUARD.fail(ChestSearchClient.LOGGER, "Waypoint HUD strip failed and is skipped", e);
		}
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
		if (client.currentScreen != null) {
			// Not while a GUI is open: the strip would shine through every container window.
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

		// Bearing of the target relative to where the player is looking. The yaw convention
		// (0 = south, +90 = west) and the sign handling live in DirectionHelper and are unit tested.
		double relative = DirectionHelper.relativeAngle(player.getYaw(), player.getX(), player.getZ(),
				waypoint.x(), waypoint.z());

		int screenWidth = client.getWindow().getScaledWidth();
		int screenHeight = client.getWindow().getScaledHeight();
		int width = 158;
		int height = 36;
		int x = screenWidth / 2 - width / 2;
		int y = screenHeight - 82;

		// Panel with an accent stripe. Three rows: label/distance, coordinates, hint.
		context.fill(x - 1, y - 1, x + width + 1, y + height + 1, Theme.PANEL_BORDER);
		context.fill(x, y, x + width, y + height, 0xC0101419);
		context.fill(x, y, x + 2, y + height, Theme.ACCENT);

		String arrow = DirectionHelper.arrowFor(relative);
		context.drawTextWithShadow(client.textRenderer, arrow, x + 6, y + 4, Theme.ACCENT);
		Draw.text(context, client.textRenderer, waypoint.getLabel(), x + 18, y + 4, Theme.TEXT_PRIMARY, width - 66);

		String distanceText = String.format(java.util.Locale.ROOT, "%.0f m", distance);
		context.drawTextWithShadow(client.textRenderer, distanceText,
				x + width - 5 - client.textRenderer.getWidth(distanceText), y + 4, Theme.SUCCESS);

		String coords = (int) Math.floor(targetX) + ", " + (int) Math.floor(waypoint.y()) + ", " + (int) Math.floor(targetZ);
		context.drawTextWithShadow(client.textRenderer, coords, x + 6, y + 15, Theme.TEXT_SECONDARY);

		// Row 3: hotkey reminders. (Clicking is not possible here: during gameplay the mouse cursor
		// is locked by the game, so every marker action is also available in the GUI.)
		String hint = Text.translatable("chestsearch.nav.hint", Keybinds.clearWaypointsKey().getString()).getString();
		context.drawTextWithShadow(client.textRenderer, hint, x + 6, y + 25, Theme.TEXT_MUTED);
	}

}
