package com.nort8985.chestsearch.gui;

import com.nort8985.chestsearch.client.ChestSearchClient;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.gui.theme.Theme;
import com.nort8985.chestsearch.gui.widget.Draw;
import com.nort8985.chestsearch.gui.widget.ScrollableList;
import com.nort8985.chestsearch.gui.widget.SimpleButton;
import com.nort8985.chestsearch.navigation.ChestWaypoint;
import com.nort8985.chestsearch.search.ContainerNaming;
import com.nort8985.chestsearch.util.ClientQueryContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Shows the full contents of a single storage, its metadata and the actions available on it
 * (waypoint, delete entry, search for an item).
 */
public class StorageDetailsScreen extends ScreenBase {
	private static final int ROW_HEIGHT = 20;

	private final String storageId;
	private final Screen parent;
	private final ClientQueryContext queryContext = new ClientQueryContext();

	private ChestData storage;
	private ScrollableList list;
	private List<Map.Entry<String, Integer>> items = List.of();
	private boolean confirmDelete;

	public StorageDetailsScreen(ChestData storage, Screen parent) {
		super(Text.translatable("chestsearch.details.title"));
		this.storage = storage;
		this.storageId = storage == null ? "" : storage.getId();
		this.parent = parent;
	}

	@Override
	protected int computeWidth() {
		return 320;
	}

	@Override
	protected int computeHeight() {
		return 240;
	}

	@Override
	protected void buildLayout() {
		if (mod() == null) {
			return;
		}
		reloadStorage();
		int contentLeft = left + 8;
		int contentWidth = panelWidth - 16;
		int buttonY = top + panelHeight - 20;

		int listTop = top + TITLE_HEIGHT + 48;
		int listBottom = buttonY - 6;
		list = new ScrollableList(new ItemRows());
		list.setBounds(contentLeft, listTop, contentWidth, Math.max(20, listBottom - listTop));

		int buttonWidth = (contentWidth - 12) / 4;
		addDrawableChild(new SimpleButton(contentLeft, buttonY, buttonWidth, 16,
				Text.translatable("chestsearch.button.waypoint"), this::toggleWaypoint));
		addDrawableChild(new SimpleButton(contentLeft + buttonWidth + 4, buttonY, buttonWidth, 16,
				Text.translatable("chestsearch.button.rescan"), this::rescan));
		addDrawableChild(new SimpleButton(contentLeft + (buttonWidth + 4) * 2, buttonY, buttonWidth, 16,
				Text.translatable("chestsearch.button.delete"), this::requestDelete));
		addDrawableChild(new SimpleButton(contentLeft + (buttonWidth + 4) * 3, buttonY,
				contentWidth - (buttonWidth + 4) * 3, 16, Text.translatable("chestsearch.button.back"), this::close));
	}

	private void reloadStorage() {
		ChestSearchClient client = mod();
		if (client == null || client.getDatabase() == null) {
			items = List.of();
			return;
		}
		ChestData current = client.getDatabase().getById(storageId);
		if (current != null) {
			storage = current;
		}
		List<Map.Entry<String, Integer>> sorted;
		if (storage == null) {
			sorted = List.of();
		} else {
			sorted = new ArrayList<>(storage.getItems().entrySet());
			sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
		}
		items = List.copyOf(sorted);
	}

	private void toggleWaypoint() {
		ChestSearchClient client = mod();
		if (client == null || storage == null) {
			return;
		}
		if (client.getWaypoints().isTracked(storage.getId())) {
			client.getWaypoints().remove(storage.getId());
			return;
		}
		ChestWaypoint waypoint = client.getWaypoints().track(storage);
		if (waypoint != null) {
			client.getWaypoints().focus(storage.getId());
		}
	}

	private void rescan() {
		ChestSearchClient client = mod();
		if (client != null && client.getScanner() != null) {
			client.getScanner().requestRescan();
		}
	}

	private void requestDelete() {
		if (!confirmDelete) {
			confirmDelete = true;
			return;
		}
		ChestSearchClient client = mod();
		if (client != null && client.getDatabase() != null && storage != null) {
			client.getDatabase().remove(storage.getId());
			client.getWaypoints().remove(storage.getId());
			client.requestSave();
		}
		close();
	}

	@Override
	protected void renderWindow(DrawContext context, int mouseX, int mouseY, float delta) {
		queryContext.newFrame();
		reloadStorage();
		String subtitle = storage == null ? "" : ContainerNaming.describe(storage);
		drawFrame(context, Text.translatable("chestsearch.details.title").getString(), subtitle);
		renderWidgets(context, mouseX, mouseY, delta);

		int contentLeft = left + 8;
		int y = top + TITLE_HEIGHT + 5;

		if (storage == null) {
			list.render(context, mouseX, mouseY);
			Draw.textCentered(context, textRenderer, Text.translatable("chestsearch.search.noDatabase").getString(),
					left + panelWidth / 2, top + panelHeight / 2, Theme.TEXT_MUTED);
			return;
		}

		// Metadata block
		String type = Text.translatable(ContainerNaming.translationKey(storage.getType())).getString();
		String dimension = ContainerNaming.dimensionName(storage.getDimension());
		Draw.text(context, textRenderer, type + "  •  " + dimension, contentLeft, y, Theme.ACCENT_TEXT,
				panelWidth - 16);
		y += 11;
		String coords = Text.translatable("chestsearch.details.position").getString() + ": " + storage.getPos().format();
		if (storage.getSecondaryPos() != null) {
			coords += "  +  " + storage.getSecondaryPos().format();
		}
		Draw.text(context, textRenderer, coords, contentLeft, y, Theme.TEXT_SECONDARY, panelWidth - 16);
		y += 11;

		boolean loaded = queryContext.isChunkLoaded(storage.getDimension(), storage.getPos());
		long ageMinutes = (System.currentTimeMillis() - storage.getLastScanned()) / 60_000L;
		String scan = Text.translatable("chestsearch.details.scanned").getString() + ": "
				+ ChestSearchScreen.ageText(ageMinutes);
		int scanColor = ageMinutes < 30 ? Theme.SUCCESS : (ageMinutes < 240 ? Theme.WARNING : Theme.DANGER);
		Draw.text(context, textRenderer, scan, contentLeft, y, scanColor, panelWidth - 16);

		String status = Text.translatable("chestsearch.status." + (loaded ? "loaded" : "unloaded")).getString();
		Draw.textRight(context, textRenderer, status, left + panelWidth - 8, y,
				loaded ? Theme.SUCCESS : Theme.TEXT_MUTED);
		y += 11;

		if (!loaded) {
			Draw.text(context, textRenderer, Text.translatable("chestsearch.details.unavailable").getString(),
					contentLeft, y, Theme.WARNING, panelWidth - 16);
		}

		list.render(context, mouseX, mouseY);

		if (items.isEmpty()) {
			Draw.textCentered(context, textRenderer, Text.translatable("chestsearch.details.empty").getString(),
					left + panelWidth / 2, list.getY() + list.getHeight() / 2, Theme.TEXT_MUTED);
		}

		if (confirmDelete) {
			int boxWidth = panelWidth - 40;
			int boxX = left + 20;
			int boxY = top + panelHeight / 2 - 20;
			context.fill(boxX - 2, boxY - 2, boxX + boxWidth + 2, boxY + 34, Theme.DANGER);
			context.fill(boxX, boxY, boxX + boxWidth, boxY + 32, 0xF020242E);
			Draw.textCentered(context, textRenderer, Text.translatable("chestsearch.storage.delete.confirm").getString(),
					left + panelWidth / 2, boxY + 6, Theme.TEXT_PRIMARY);
			Draw.textCentered(context, textRenderer, Text.translatable("chestsearch.storage.delete.yes").getString()
					+ " / " + Text.translatable("chestsearch.storage.delete.no").getString(),
					left + panelWidth / 2, boxY + 18, Theme.TEXT_SECONDARY);
		}
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (confirmDelete) {
			// Any click confirms; the button toggled it once already.
			confirmDelete = false;
		}
		if (list != null && list.mouseClicked(click, doubled)) {
			return true;
		}
		return super.mouseClicked(click, doubled);
	}

	@Override
	public boolean mouseReleased(Click click) {
		if (list != null) {
			list.mouseReleased(click);
		}
		return super.mouseReleased(click);
	}

	@Override
	public boolean mouseDragged(Click click, double offsetX, double offsetY) {
		if (list != null && list.mouseDragged(click, offsetX, offsetY)) {
			return true;
		}
		return super.mouseDragged(click, offsetX, offsetY);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		if (list != null && list.mouseScrolled(mouseX, mouseY, horizontal, vertical)) {
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
	}

	@Override
	public void close() {
		MinecraftClient.getInstance().setScreen(parent);
	}

	private final class ItemRows implements ScrollableList.RowProvider {
		@Override
		public int rowCount() {
			return items.size();
		}

		@Override
		public int rowHeight() {
			return ROW_HEIGHT;
		}

		@Override
		public void renderRow(DrawContext context, int index, int x, int y, int width, int height, boolean hovered,
				int mouseX, int mouseY) {
			if (index < 0 || index >= items.size()) {
				return;
			}
			Map.Entry<String, Integer> item = items.get(index);
			boolean searching = false;
			int background = hovered ? Theme.ROW_HOVER : searching ? Theme.ROW_HOVER
					: (index % 2 == 0 ? Theme.ROW_BACKGROUND : Theme.ROW_BACKGROUND_ALT);
			Draw.card(context, x, y, width, height - 1, background);

			ItemStack stack = ChestSearchScreen.stackFor(item.getKey());
			if (!stack.isEmpty()) {
				context.drawItem(stack, x + 2, y + 2);
				context.drawStackOverlay(textRenderer, stack, x + 2, y + 2,
						ChestSearchScreen.formatCount(item.getValue()));
			}
			String name = ChestSearchScreen.nameForStatic(item.getKey());
			Draw.text(context, textRenderer, name, x + 22, y + 2, Theme.TEXT_PRIMARY, width - 90);
			Draw.text(context, textRenderer, item.getKey(), x + 22, y + 11, Theme.TEXT_MUTED, width - 90);
			Draw.textRight(context, textRenderer, ChestSearchScreen.formatCount(item.getValue()), x + width - 6,
					y + 6, Theme.TEXT_COUNT);
		}

		@Override
		public void onRowClicked(int index, int mouseX, int mouseY) {
			if (index < 0 || index >= items.size()) {
				return;
			}
			String itemId = items.get(index).getKey();
			ChestSearchScreen screen = new ChestSearchScreen();
			MinecraftClient.getInstance().setScreen(screen);
			screen.setQuery(itemId);
		}

		@Override
		public List<Text> tooltip(int index) {
			if (index < 0 || index >= items.size()) {
				return null;
			}
			Map.Entry<String, Integer> item = items.get(index);
			List<Text> lines = new ArrayList<>();
			lines.add(Text.literal(ChestSearchScreen.nameForStatic(item.getKey())));
			lines.add(Text.literal(item.getKey()).formatted(net.minecraft.util.Formatting.DARK_GRAY));
			lines.add(Text.literal("x" + item.getValue()).formatted(net.minecraft.util.Formatting.YELLOW));
			return lines;
		}
	}
}
