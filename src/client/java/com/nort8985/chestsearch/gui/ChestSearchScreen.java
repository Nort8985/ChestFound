package com.nort8985.chestsearch.gui;

import com.nort8985.chestsearch.client.ChestSearchClient;
import com.nort8985.chestsearch.data.BlockPosData;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.data.StorageType;
import com.nort8985.chestsearch.gui.theme.Theme;
import com.nort8985.chestsearch.gui.widget.Draw;
import com.nort8985.chestsearch.gui.widget.ScrollableList;
import com.nort8985.chestsearch.gui.widget.SimpleButton;
import com.nort8985.chestsearch.navigation.ChestWaypoint;
import com.nort8985.chestsearch.search.ContainerNaming;
import com.nort8985.chestsearch.search.SearchFilter;
import com.nort8985.chestsearch.search.SearchManager;
import com.nort8985.chestsearch.search.SearchQuery;
import com.nort8985.chestsearch.search.SearchResponse;
import com.nort8985.chestsearch.search.SearchResult;
import com.nort8985.chestsearch.util.ClientQueryContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The main ChestSearch window: search field, filters, sorted result list and totals.
 *
 * <p>Rendering never rebuilds the search: the response is recomputed only when the query, the
 * filters, the database revision, the dimension or the player's chunk bucket changed. Everything the
 * rows draw is already prepared in {@link SearchResult}s.
 */
public class ChestSearchScreen extends ScreenBase {
	private static final int SEARCH_HEIGHT = 18;
	private static final int FILTER_HEIGHT = 16;
	private static final int ROW_HEIGHT = 30;

	private final ClientQueryContext queryContext = new ClientQueryContext();
	private final SearchFilter.SortMode[] sortModes = SearchFilter.SortMode.values();
	private int sortModeIndex;

	/** Screen to return to on close (the container that was open when this window was opened). */
	private final net.minecraft.client.gui.screen.Screen returnTo;
	private TextFieldWidget searchField;
	private ScrollableList results;
	private SearchQuery query = SearchQuery.empty();
	private SearchResponse response = SearchResponse.empty(query);
	private SearchFilter filter = SearchFilter.defaults();
	private long lastIndexRevision = Long.MIN_VALUE;

	private int selectedRow = -1;
	private String toast;
	private long toastUntil;

	public ChestSearchScreen() {
		this((net.minecraft.client.gui.screen.Screen) null);
	}

	/** @param returnTo screen shown again when this window closes (may be {@code null}) */
	public ChestSearchScreen(net.minecraft.client.gui.screen.Screen returnTo) {
		super(Text.translatable("chestsearch.name"));
		this.returnTo = returnTo;
	}

	@Override
	protected net.minecraft.client.gui.screen.Screen parentOrNull() {
		return returnTo;
	}

	/**
	 * Opens the search window from a container screen and remembers it, so closing the window puts
	 * the player back into the container they were using instead of dropping them into the world.
	 */
	public static void openFrom(net.minecraft.client.gui.screen.Screen parent) {
		net.minecraft.client.MinecraftClient.getInstance().setScreen(new ChestSearchScreen(parent));
	}

	@Override
	protected int computeWidth() {
		return Math.max(300, Math.min(420, rememberSize() && mod().getConfig().config.lastWindowWidth > 0
				? mod().getConfig().config.lastWindowWidth
				: 360));
	}

	@Override
	protected int computeHeight() {
		return Math.max(200, Math.min(360, rememberSize() && mod().getConfig().config.lastWindowHeight > 0
				? mod().getConfig().config.lastWindowHeight
				: 250));
	}

	private boolean rememberSize() {
		ChestSearchClient client = mod();
		return client != null && client.getConfig() != null && client.getConfig().config.rememberWindowSize;
	}

	@Override
	protected void buildLayout() {
		if (mod() == null) {
			return;
		}
		filter = filter.withSortMode(SearchFilter.SortMode.byId(mod().getConfig().config.defaultSortMode));
		sortModeIndex = indexOf(sortModes, filter.getSortMode());

		int contentLeft = left + 8;
		int contentWidth = panelWidth - 16;
		int fieldY = top + TITLE_HEIGHT + 6;

		searchField = new TextFieldWidget(textRenderer, contentLeft, fieldY, contentWidth - 96, SEARCH_HEIGHT,
				Text.translatable("chestsearch.search.hint"));
		searchField.setMaxLength(64);
		searchField.setPlaceholder(Text.translatable("chestsearch.search.hint"));
		searchField.setChangedListener(this::onQueryChanged);
		searchField.setText(query.raw());
		addDrawableChild(searchField);
		setInitialFocus(searchField);

		addDrawableChild(new SimpleButton(contentLeft + contentWidth - 92, fieldY, 44, SEARCH_HEIGHT,
				Text.translatable("chestsearch.button.clear"), this::clearSearch));
		addDrawableChild(new SimpleButton(contentLeft + contentWidth - 44, fieldY, 44, SEARCH_HEIGHT,
				Text.translatable("chestsearch.button.list"), () -> {
					MinecraftClient.getInstance().setScreen(new StorageListScreen(this));
				}));

		addDrawableChild(new SimpleButton(left + 8, top + panelHeight - 17, 58, 14,
				Text.translatable("chestsearch.button.nearby"), () -> {
					if (!searchNearby()) {
						showToast(Text.translatable("chestsearch.search.handEmpty").getString());
					}
				}));

		int filterY = fieldY + SEARCH_HEIGHT + 4;
		int chipX = contentLeft;
		for (FilterChip chip : filterChips()) {
			SimpleButton chipButton = new SimpleButton(chipX, filterY, chip.width(), FILTER_HEIGHT, Text.literal(chip.label()),
					chip.action());
			chipButton.setHighlight(chip.active());
			addDrawableChild(chipButton);
			chipX += chip.width() + 3;
		}

		int listTop = filterY + FILTER_HEIGHT + 4;
		// The footer holds one line of text plus the action buttons underneath it.
		int listBottom = top + panelHeight - FOOTER_HEIGHT - 18;
		results = new ScrollableList(new ResultRows());
		results.setBounds(contentLeft, listTop, contentWidth, Math.max(20, listBottom - listTop));
	}

	private record FilterChip(String label, int width, boolean active, Runnable action) {
	}

	/** Width a chip needs so its (possibly long, translated) label is never clipped. */
	private int chipWidth(String label) {
		return textRenderer.getWidth(label) + 8;
	}

	private List<FilterChip> filterChips() {
		List<FilterChip> chips = new ArrayList<>();
		boolean allTypes = !filter.hasTypeFilter();
		chips.add(chipOf("chestsearch.filter.all", allTypes,
				() -> applyFilter(filter.withTypes(Set.of()))));
		chips.add(chipOf("chestsearch.filter.chests",
				isTypeSet(Set.of(StorageType.CHEST, StorageType.DOUBLE_CHEST, StorageType.TRAPPED_CHEST,
						StorageType.DOUBLE_TRAPPED_CHEST)),
				() -> applyFilter(filter.withTypes(EnumSet.of(StorageType.CHEST, StorageType.DOUBLE_CHEST,
						StorageType.TRAPPED_CHEST, StorageType.DOUBLE_TRAPPED_CHEST)))));
		chips.add(chipOf("chestsearch.filter.barrels", isTypeSet(Set.of(StorageType.BARREL)),
				() -> applyFilter(filter.withTypes(EnumSet.of(StorageType.BARREL)))));
		chips.add(chipOf("chestsearch.filter.shulkers", isTypeSet(Set.of(StorageType.SHULKER_BOX)),
				() -> applyFilter(filter.withTypes(EnumSet.of(StorageType.SHULKER_BOX)))));
		chips.add(chipOf("chestsearch.filter.loaded", filter.isOnlyLoadedChunks(),
				() -> applyFilter(filter.withOnlyLoadedChunks(!filter.isOnlyLoadedChunks()))));
		chips.add(new FilterChip(sortLabel(), chipWidth(sortLabel()), true, this::cycleSort));
		return chips;
	}

	private FilterChip chipOf(String key, boolean active, Runnable action) {
		String label = Text.translatable(key).getString();
		return new FilterChip(label, chipWidth(label), active, action);
	}

	private boolean isTypeSet(Set<StorageType> types) {
		return filter.getTypes().equals(types);
	}

	private String sortLabel() {
		return Text.translatable("chestsearch.sort." + filter.getSortMode().getId().replace("_", "")).getString();
	}

	private static int indexOf(SearchFilter.SortMode[] modes, SearchFilter.SortMode mode) {
		for (int i = 0; i < modes.length; i++) {
			if (modes[i] == mode) {
				return i;
			}
		}
		return 0;
	}

	private void cycleSort() {
		sortModeIndex = (sortModeIndex + 1) % sortModes.length;
		applyFilter(filter.withSortMode(sortModes[sortModeIndex]));
	}

	private void applyFilter(SearchFilter newFilter) {
		this.filter = newFilter;
		this.response = SearchResponse.empty(query);
		this.lastIndexRevision = Long.MIN_VALUE;
		clearAndInit();
	}

	private void onQueryChanged(String text) {
		query = SearchQuery.parse(text);
		lastIndexRevision = Long.MIN_VALUE;
		response = SearchResponse.empty(query);
		selectedRow = -1;
	}

	private void clearSearch() {
		if (searchField != null) {
			searchField.setText("");
		}
		query = SearchQuery.empty();
		lastIndexRevision = Long.MIN_VALUE;
		response = SearchResponse.empty(query);
		selectedRow = -1;
	}

	private void runSearch() {
		ChestSearchClient client = mod();
		if (client == null || client.getDatabase() == null) {
			response = SearchResponse.empty(query);
			return;
		}
		response = client.getSearchManager().search(client.getDatabase(), query, filter, queryContext);
		lastIndexRevision = client.getDatabase().getRevision();
	}

	// ------------------------------------------------------------------------------------------
	// Rendering
	// ------------------------------------------------------------------------------------------

	@Override
	protected void renderWindow(DrawContext context, int mouseX, int mouseY, float delta) {
		queryContext.newFrame();

		ChestSearchClient client = mod();
		String worldName = client != null && client.getCurrentWorld() != null
				? client.getCurrentWorld().getDisplayName()
				: "";
		drawFrame(context, Text.translatable("chestsearch.name").getString(), worldName);

		if (client == null || client.getDatabase() == null) {
			Draw.textCentered(context, textRenderer, Text.translatable("chestsearch.settings.loading").getString(),
					left + panelWidth / 2, top + panelHeight / 2, Theme.TEXT_SECONDARY);
			return;
		}

		// Widgets (field, chips) first, then the list on top of the empty area.
		renderWidgets(context, mouseX, mouseY, delta);

		runSearchIfNeeded();
		drawTotals(context);
		results.render(context, mouseX, mouseY);
		drawEmptyState(context);
		drawToast(context);
		drawFooter(context);
	}

	private void runSearchIfNeeded() {
		ChestSearchClient client = mod();
		if (client == null || client.getDatabase() == null) {
			return;
		}
		if (lastIndexRevision != client.getDatabase().getRevision() || response.isEmpty() && !query.isEmpty()) {
			runSearch();
		}
	}

	private void drawTotals(DrawContext context) {
		if (query.isEmpty()) {
			Draw.textCentered(context, textRenderer, Text.translatable("chestsearch.search.empty").getString(),
					left + panelWidth / 2, top + TITLE_HEIGHT + 66, Theme.TEXT_MUTED);
			return;
		}
		int y = top + panelHeight - FOOTER_HEIGHT + 2;
		Draw.separator(context, left + 8, y - 2, panelWidth - 16);

		String count = Text.translatable("chestsearch.search.results",
				String.valueOf(response.getTotalItems())).getString();
		context.drawTextWithShadow(textRenderer, count, left + 8, y + 3, Theme.TEXT_SECONDARY);

		String total = Text.translatable("chestsearch.search.total",
				formatCount(response.getTotalCount())).getString();
		context.drawTextWithShadow(textRenderer, total,
				left + panelWidth - 8 - textRenderer.getWidth(total), y + 3, Theme.TEXT_COUNT);

		if (response.getTotalStorages() > 0) {
			String storages = Text.translatable("chestsearch.search.storages",
					String.valueOf(response.getTotalStorages())).getString();
			int x = left + 8 + textRenderer.getWidth(count) + 8;
			// Only draw the middle cell when it cannot collide with the right-aligned total.
			if (x + textRenderer.getWidth(storages) < left + panelWidth - 12 - textRenderer.getWidth(total)) {
				context.drawTextWithShadow(textRenderer, storages, x, y + 3, Theme.TEXT_MUTED);
			}
		}
	}

	private void drawEmptyState(DrawContext context) {
		if (!response.isEmpty() || query.isEmpty()) {
			return;
		}
		int centerY = results.getY() + results.getHeight() / 2 - 8;
		Draw.textCentered(context, textRenderer, Text.translatable("chestsearch.search.nothing").getString(),
				left + panelWidth / 2, centerY, Theme.TEXT_SECONDARY);
		Draw.textCentered(context, textRenderer, Text.translatable("chestsearch.search.nothing.hint").getString(),
				left + panelWidth / 2, centerY + 12, Theme.TEXT_MUTED);
	}

	private void drawFooter(DrawContext context) {
		ChestSearchClient client = mod();
		if (client == null || client.getDatabase() == null) {
			return;
		}
		if (client.getDatabase().isEmpty()) {
			drawFooterHint(context, Text.translatable("chestsearch.search.noDatabase").getString());
			return;
		}
		String hint = Text.translatable("chestsearch.search.queryHint",
				String.format(Locale.ROOT, "%.1f", response.getBuildTimeNanos() / 1_000_000.0)).getString();
		drawFooterHint(context, hint);
	}

	private void drawToast(DrawContext context) {
		if (toast == null || System.currentTimeMillis() > toastUntil) {
			toast = null;
			return;
		}
		int width = textRenderer.getWidth(toast) + 12;
		int x = left + (panelWidth - width) / 2;
		int y = top + panelHeight - 40;
		context.fill(x, y, x + width, y + 14, 0xE02A3242);
		context.fill(x, y, x + 2, y + 14, Theme.ACCENT);
		context.drawTextWithShadow(textRenderer, toast, x + 6, y + 3, Theme.TEXT_PRIMARY);
	}

	private void showToast(String message) {
		this.toast = message;
		this.toastUntil = System.currentTimeMillis() + 2600;
	}

	// ------------------------------------------------------------------------------------------
	// Input
	// ------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (results != null && results.mouseClicked(click, doubled)) {
			return true;
		}
		return super.mouseClicked(click, doubled);
	}

	@Override
	public boolean mouseReleased(Click click) {
		if (results != null) {
			results.mouseReleased(click);
		}
		return super.mouseReleased(click);
	}

	@Override
	public boolean mouseDragged(Click click, double offsetX, double offsetY) {
		if (results != null && results.mouseDragged(click, offsetX, offsetY)) {
			return true;
		}
		return super.mouseDragged(click, offsetX, offsetY);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		if (results != null && results.mouseScrolled(mouseX, mouseY, horizontal, vertical)) {
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
	}

	@Override
	public void close() {
		ChestSearchClient client = mod();
		if (client != null && client.getConfig().config.rememberWindowSize) {
			client.getConfig().config.lastWindowWidth = panelWidth;
			client.getConfig().config.lastWindowHeight = panelHeight;
			client.getConfig().save();
		}
		if (returnTo != null) {
			net.minecraft.client.MinecraftClient.getInstance().setScreen(returnTo);
		} else {
			super.close();
		}
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return true;
	}

	// ------------------------------------------------------------------------------------------
	// Row rendering
	// ------------------------------------------------------------------------------------------

	private final class ResultRows implements ScrollableList.RowProvider {
		@Override
		public int rowCount() {
			return response.getResults().size();
		}

		@Override
		public int rowHeight() {
			return ROW_HEIGHT;
		}

		@Override
		public void renderRow(DrawContext context, int index, int x, int y, int width, int height, boolean hovered,
				int mouseX, int mouseY) {
			List<SearchResult> rows = response.getResults();
			if (index < 0 || index >= rows.size()) {
				return;
			}
			SearchResult row = rows.get(index);
			int background = selectedRow == index ? Theme.ROW_HOVER
					: (index % 2 == 0 ? Theme.ROW_BACKGROUND : Theme.ROW_BACKGROUND_ALT);
			if (hovered) {
				background = Theme.ROW_HOVER;
			}
			Draw.card(context, x, y, width, height - 1, background);

			// Item icon
			ItemStack stack = stackFor(row.getItemId());
			if (!stack.isEmpty()) {
				context.drawItem(stack, x + 3, y + 6);
				String countText = formatCount(row.getCount());
				context.drawStackOverlay(textRenderer, stack, x + 3, y + 6, countText);
			}

			int textX = x + 24;
			int maxTextWidth = width - 90;
			String name = nameFor(row.getItemId());
			Draw.text(context, textRenderer, name, textX, y + 3, Theme.TEXT_PRIMARY, maxTextWidth);

			String id = row.getItemId();
			Draw.text(context, textRenderer, id, textX, y + 12, Theme.TEXT_MUTED, maxTextWidth);

			String coords = row.getPos().format();
			String dimension = ContainerNaming.dimensionShort(row.getDimension());
			String status = Text.translatable("chestsearch.status." + row.statusKey()).getString();
			int statusColor = row.isLoaded() ? Theme.SUCCESS
					: (row.isCurrentDimension() ? Theme.WARNING : Theme.TEXT_MUTED);
			String detail = coords + "  " + dimension;
			Draw.text(context, textRenderer, detail, textX, y + 20, Theme.TEXT_SECONDARY, maxTextWidth);

			// Right column: amount, container name, status
			String count = formatCount(row.getCount());
			Draw.textRight(context, textRenderer, count, x + width - 34, y + 3, Theme.TEXT_COUNT);
			Draw.textRight(context, textRenderer, row.getContainerName(), x + width - 34, y + 12,
					Theme.TEXT_SECONDARY);
			Draw.textRight(context, textRenderer, status, x + width - 34, y + 20, statusColor);

			// Waypoint button marker
			boolean tracked = mod().getWaypoints().isTracked(row.getStorageId());
			int buttonColor = tracked ? Theme.ACCENT : Theme.TEXT_MUTED;
			context.fill(x + width - 26, y + 6, x + width - 6, y + height - 7, tracked ? 0x604E7AB5 : 0x30202430);
			Draw.textCentered(context, textRenderer, tracked ? "◉" : "◎", x + width - 16, y + 10, buttonColor);
		}

		@Override
		public boolean onRowRightClicked(int index, int mouseX, int mouseY) {
			List<SearchResult> rows = response.getResults();
			if (index < 0 || index >= rows.size()) {
				return false;
			}
			toggleWaypoint(rows.get(index));
			return true;
		}

		public void onRowClicked(int index, int mouseX, int mouseY) {
			List<SearchResult> rows = response.getResults();
			if (index < 0 || index >= rows.size()) {
				return;
			}
			SearchResult row = rows.get(index);
			// A click in the marker column toggles the waypoint, anywhere else opens the details.
			int rowX = results.getX();
			int rowWidth = results.getWidth();
			selectedRow = index;
			if (mouseX >= rowX + rowWidth - 30) {
				toggleWaypoint(row);
			} else {
				openDetails(row);
			}
		}

		@Override
		public List<Text> tooltip(int index) {
			List<SearchResult> rows = response.getResults();
			if (index < 0 || index >= rows.size()) {
				return null;
			}
			SearchResult row = rows.get(index);
			List<Text> lines = new ArrayList<>();
			lines.add(Text.literal(nameFor(row.getItemId())).formatted(net.minecraft.util.Formatting.WHITE));
			lines.add(Text.literal(row.getItemId()).formatted(net.minecraft.util.Formatting.DARK_GRAY));
			lines.add(Text.literal("x" + formatCount(row.getCount()) + " " +
					Text.translatable("chestsearch.unit.stacks").getString())
					.formatted(net.minecraft.util.Formatting.YELLOW));
			lines.add(Text.literal(row.getContainerName() + " • " + row.getPos().format())
					.formatted(net.minecraft.util.Formatting.GRAY));
			lines.add(Text.literal(ContainerNaming.dimensionName(row.getDimension()))
					.formatted(net.minecraft.util.Formatting.GRAY));
			long ageMinutes = (System.currentTimeMillis() - row.getLastScanned()) / 60_000L;
			lines.add(Text.literal(Text.translatable("chestsearch.storage.lastScan",
					ageText(ageMinutes)).getString()).formatted(net.minecraft.util.Formatting.DARK_GRAY));
			return lines;
		}
	}

	private void toggleWaypoint(SearchResult row) {
		ChestSearchClient client = mod();
		if (client.getWaypoints().isTracked(row.getStorageId())) {
			client.getWaypoints().remove(row.getStorageId());
			showToast(Text.translatable("chestsearch.nav.removed").getString());
			return;
		}
		ChestData storage = storageOf(row);
		if (storage == null) {
			return;
		}
		ChestWaypoint waypoint = client.getWaypoints().track(storage);
		if (waypoint == null) {
			showToast(Text.translatable("chestsearch.nav.limit").getString());
			return;
		}
		client.getWaypoints().focus(row.getStorageId());
		showToast(Text.translatable("chestsearch.nav.added", row.getContainerName()).getString());
	}

	private ChestData storageOf(SearchResult row) {
		ChestSearchClient client = mod();
		if (client.getDatabase() == null) {
			return null;
		}
		return client.getDatabase().getById(row.getStorageId());
	}

	private void openDetails(SearchResult row) {
		ChestData storage = storageOf(row);
		if (storage == null) {
			return;
		}
		MinecraftClient.getInstance().setScreen(new StorageDetailsScreen(storage, this));
	}

	// ------------------------------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------------------------------

	/** Item stack for drawing; returns an empty stack for unknown ids. */
	public static ItemStack stackFor(String itemId) {
		try {
			Identifier id = Identifier.tryParse(itemId);
			if (id == null) {
				return ItemStack.EMPTY;
			}
			Item item = Registries.ITEM.get(id);
			return item == null ? ItemStack.EMPTY : new ItemStack(item);
		} catch (RuntimeException e) {
			return ItemStack.EMPTY;
		}
	}

	/** Static variant for callers that have no screen instance (rows of other screens). */
	public static String nameForStatic(String itemId) {
		ChestSearchClient client = ChestSearchClient.get();
		if (client != null && client.getNameResolver() != null) {
			return client.getNameResolver().resolve(itemId).displayName();
		}
		return com.nort8985.chestsearch.search.ItemNameResolver.prettify(itemId);
	}

	/** Localized item name with a graceful fallback. */
	public String nameFor(String itemId) {
		ChestSearchClient client = mod();
		if (client != null && client.getNameResolver() != null) {
			return client.getNameResolver().resolve(itemId).displayName();
		}
		return com.nort8985.chestsearch.search.ItemNameResolver.prettify(itemId);
	}

	public static String formatCount(int count) {
		if (count >= 100_000) {
			return String.format(Locale.ROOT, "%.0fk", count / 1000.0);
		}
		if (count >= 10_000) {
			return String.format(Locale.ROOT, "%.1fk", count / 1000.0);
		}
		return Integer.toString(count);
	}

	public static String ageText(long ageMinutes) {
		if (ageMinutes < 1) {
			return Text.translatable("chestsearch.status.scannedNow").getString();
		}
		if (ageMinutes < 60) {
			return Text.translatable("chestsearch.status.scannedMin", String.valueOf(ageMinutes)).getString();
		}
		long hours = ageMinutes / 60;
		if (hours < 24) {
			return Text.translatable("chestsearch.status.scannedHour", String.valueOf(hours)).getString();
		}
		return Text.translatable("chestsearch.status.scannedDay", String.valueOf(hours / 24)).getString();
	}

	@Override
	public void tick() {
		super.tick();
		if (searchField != null && searchField.isFocused()) {
			queryContext.invalidate();
		}
	}

	/** Accessor for sub-screens that want to know the current filter. */
	public SearchFilter getFilter() {
		return filter;
	}

	/** Replaces the query programmatically (used by the storage list "search here" action). */
	public void setQuery(String text) {
		if (searchField != null) {
			searchField.setText(text);
		}
		onQueryChanged(text);
	}

	/** Nearby search shortcut: fills the query with the item under the player's cursor. */
	public boolean searchNearby() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null) {
			return false;
		}
		ItemStack hand = client.player.getMainHandStack();
		if (hand.isEmpty()) {
			return false;
		}
		String id = Registries.ITEM.getId(hand.getItem()).toString();
		setQuery(id);
		return true;
	}

}
