package com.nort8985.chestsearch.gui;

import com.nort8985.chestsearch.client.ChestSearchClient;
import com.nort8985.chestsearch.config.ChestSearchConfig;
import com.nort8985.chestsearch.gui.theme.Theme;
import com.nort8985.chestsearch.gui.widget.Draw;
import com.nort8985.chestsearch.gui.widget.SimpleButton;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Settings: scanning toggles, waypoint options, database maintenance (export / import / clear) and
 * some diagnostics about the active world.
 *
 * <p>Every toggle writes the config file immediately so the player cannot lose a change by
 * disconnecting.
 */
public class SettingsScreen extends ScreenBase {
	private final Screen parent;
	private final List<Toggle> toggles = new ArrayList<>();
	private String status;
	private long statusUntil;
	private boolean confirmClear;

	private record Toggle(String label, java.util.function.BooleanSupplier getter, Runnable toggle) {
	}

	public SettingsScreen(Screen parent) {
		super(Text.translatable("chestsearch.settings.title"));
		this.parent = parent;
	}

	@Override
	protected int computeWidth() {
		return 340;
	}

	@Override
	protected int computeHeight() {
		return 270;
	}

	@Override
	protected void buildLayout() {
		ChestSearchClient client = mod();
		if (client == null) {
			return;
		}
		ChestSearchConfig config = client.getConfig().config;
		toggles.clear();
		toggles.add(new Toggle("chestsearch.settings.scan", () -> config.scanEnabled,
				() -> config.scanEnabled = !config.scanEnabled));
		toggles.add(new Toggle("chestsearch.settings.autoSave", () -> config.autoSave,
				() -> config.autoSave = !config.autoSave));
		toggles.add(new Toggle("chestsearch.settings.waypoints", () -> config.waypointsEnabled,
				() -> config.waypointsEnabled = !config.waypointsEnabled));
		toggles.add(new Toggle("chestsearch.settings.labels", () -> config.waypointLabels,
				() -> config.waypointLabels = !config.waypointLabels));
		toggles.add(new Toggle("chestsearch.settings.rememberSize", () -> config.rememberWindowSize,
				() -> config.rememberWindowSize = !config.rememberWindowSize));
		toggles.add(new Toggle("chestsearch.settings.inventoryButton", () -> config.showInventoryButton,
				() -> config.showInventoryButton = !config.showInventoryButton));

		int contentLeft = left + 8;
		int rowY = top + TITLE_HEIGHT + 8;
		for (Toggle toggle : toggles) {
			SimpleButton button = new SimpleButton(contentLeft, rowY, panelWidth - 16, 16,
					Text.literal(toggle.label()), () -> {
						toggle.toggle().run();
						client.getConfig().save();
						clearAndInit();
					});
			button.setHighlight(toggle.getter().getAsBoolean());
			addDrawableChild(button);
			rowY += 19;
		}

		int buttonY = top + panelHeight - 20;
		int width = (panelWidth - 16 - 8) / 3;
		addDrawableChild(new SimpleButton(contentLeft, buttonY, width, 16,
				Text.translatable("chestsearch.button.export"), this::exportDatabase));
		addDrawableChild(new SimpleButton(contentLeft + width + 4, buttonY, width, 16,
				Text.translatable("chestsearch.button.import"), this::importDatabase));
		addDrawableChild(new SimpleButton(contentLeft + (width + 4) * 2, buttonY,
				panelWidth - 16 - (width + 4) * 2, 16,
				Text.translatable("chestsearch.settings.clearDatabase"), this::clearDatabase));
	}

	private void exportDatabase() {
		ChestSearchClient client = mod();
		if (client == null || client.getCurrentWorld() == null) {
			return;
		}
		Path target = client.getDatabaseManager().suggestExportFile(client.getCurrentWorld());
		client.getDatabaseManager().exportTo(target).thenAccept(path ->
				MinecraftClient.getInstance().execute(() -> {
					showStatus(path != null
							? Text.translatable("chestsearch.settings.exported", path.getFileName().toString()).getString()
							: Text.translatable("chestsearch.settings.importFailed").getString());
				}));
	}

	private void importDatabase() {
		ChestSearchClient client = mod();
		if (client == null || client.getCurrentWorld() == null || client.getDatabase() == null) {
			return;
		}
		// The most recent export is imported; the player can drop a file into the exports folder.
		Path exports = client.getDatabaseManager().exportsDirectory();
		Path newest = newestExport(exports);
		if (newest == null) {
			showStatus(Text.translatable("chestsearch.settings.importFailed").getString());
			return;
		}
		client.getDatabaseManager().readImport(newest).thenAccept(entries ->
				MinecraftClient.getInstance().execute(() -> {
					if (entries.isEmpty()) {
						showStatus(Text.translatable("chestsearch.settings.importFailed").getString());
						return;
					}
					int added = 0;
					for (var entry : entries) {
						if (client.getDatabase().getById(entry.getId()) == null) {
							added++;
						}
						client.getDatabase().put(entry);
					}
					client.requestSave();
					showStatus(Text.translatable("chestsearch.settings.imported", String.valueOf(added)).getString());
				}));
	}

	private Path newestExport(Path directory) {
		try (var stream = java.nio.file.Files.list(directory)) {
			return stream.filter(p -> p.getFileName().toString().endsWith(".json"))
					.max(java.util.Comparator.comparingLong(p -> p.toFile().lastModified()))
					.orElse(null);
		} catch (Exception e) {
			return null;
		}
	}

	private void clearDatabase() {
		ChestSearchClient client = mod();
		if (client == null || client.getDatabase() == null) {
			return;
		}
		if (!confirmClear) {
			confirmClear = true;
			showStatus(Text.translatable("chestsearch.settings.clearConfirm").getString());
			return;
		}
		confirmClear = false;
		client.getDatabase().clear();
		client.getWaypoints().clear();
		client.requestSave();
		showStatus(Text.translatable("chestsearch.settings.cleared").getString());
	}

	private void showStatus(String message) {
		this.status = message;
		this.statusUntil = System.currentTimeMillis() + 4000;
	}

	@Override
	protected void renderWindow(DrawContext context, int mouseX, int mouseY, float delta) {
		drawFrame(context, Text.translatable("chestsearch.settings.title").getString(), "");
		renderWidgets(context, mouseX, mouseY, delta);

		ChestSearchClient client = mod();
		int y = top + panelHeight - 58;
		if (client != null) {
			String world = client.getCurrentWorld() != null ? client.getCurrentWorld().getDisplayName() : "-";
			Draw.text(context, textRenderer, Text.translatable("chestsearch.settings.world", world).getString(),
					left + 8, y, Theme.TEXT_MUTED, panelWidth - 16);
			if (client.getDatabase() != null) {
				Draw.text(context, textRenderer, Text.translatable("chestsearch.settings.database",
						String.valueOf(client.getDatabase().size())).getString(), left + 8, y + 10,
						Theme.TEXT_MUTED, panelWidth - 16);
			}
		}
		if (status != null && System.currentTimeMillis() < statusUntil) {
			Draw.text(context, textRenderer, status, left + 8, y + 22, Theme.WARNING, panelWidth - 16);
		}
	}

	@Override
	public void close() {
		MinecraftClient.getInstance().setScreen(parent);
	}
}
