package com.nort8985.chestsearch.client;

import com.nort8985.chestsearch.gui.StorageListScreen;
import com.nort8985.chestsearch.navigation.WaypointManager;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Registers and handles the configurable hotkeys.
 *
 * <p>Default keys are deliberately unusual combinations so they cannot collide with the vanilla
 * bindings (which use single letters). Players can rebind everything in the vanilla controls screen
 * under the "ChestSearch" category.
 */
public final class Keybinds {
	public static final String CATEGORY_KEY = "key.categories.chestsearch";
	private static final KeyBinding.Category CATEGORY = KeyBinding.Category.create(
			Identifier.of(ChestSearchClient.MOD_ID, "general"));

	private static KeyBinding openSearch;
	private static KeyBinding openStorages;
	private static KeyBinding toggleWaypoints;
	private static KeyBinding clearWaypoints;

	private Keybinds() {
	}

	public static void register(ChestSearchClient mod) {
		openSearch = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.chestsearch.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_C, CATEGORY));
		openStorages = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.chestsearch.storages", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_BRACKET, CATEGORY));
		toggleWaypoints = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.chestsearch.toggleWaypoints", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET, CATEGORY));
		clearWaypoints = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.chestsearch.clearWaypoints", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_BACKSLASH, CATEGORY));
	}

	public static void handleTick(MinecraftClient client, ChestSearchClient mod) {
		if (client.player == null) {
			return;
		}
		// Opening the mod's own windows always works, also from a container window (where the
		// player is standing in front of the storage). The world-level toggles below are only
		// handled when no screen is open, so they never steal keys from text fields.
		if (openSearch != null && openSearch.wasPressed()) {
			mod.openSearchScreen(client);
			return;
		}
		if (openStorages != null && openStorages.wasPressed()) {
			client.setScreen(new StorageListScreen(null));
			return;
		}
		if (client.currentScreen != null) {
			return;
		}
		if (toggleWaypoints != null && toggleWaypoints.wasPressed()) {
			boolean visible = mod.getWaypoints().toggleVisible();
			client.player.sendMessage(Text.translatable(visible
					? "chestsearch.nav.shown"
					: "chestsearch.nav.hidden"), true);
		}
		if (clearWaypoints != null && clearWaypoints.wasPressed()) {
			WaypointManager manager = mod.getWaypoints();
			if (manager != null) {
				manager.clear();
				client.player.sendMessage(Text.translatable("chestsearch.nav.cleared"), true);
			}
		}
	}

	/** Display text of the open keybinding for tooltips and help text. */
	public static Text openSearchKey() {
		return openSearch == null ? Text.literal("C") : openSearch.getBoundKeyLocalizedText();
	}

	public static Text openStoragesKey() {
		return openStorages == null ? Text.literal("[") : openStorages.getBoundKeyLocalizedText();
	}

	public static Text toggleWaypointsKey() {
		return toggleWaypoints == null ? Text.literal("]") : toggleWaypoints.getBoundKeyLocalizedText();
	}

	public static Text clearWaypointsKey() {
		return clearWaypoints == null ? Text.literal("\\") : clearWaypoints.getBoundKeyLocalizedText();
	}
}
