package com.nort8985.chestsearch.gui;

import com.nort8985.chestsearch.client.ChestSearchClient;
import com.nort8985.chestsearch.data.ChestData;
import com.nort8985.chestsearch.data.StorageType;
import com.nort8985.chestsearch.gui.theme.Theme;
import com.nort8985.chestsearch.gui.widget.Draw;
import com.nort8985.chestsearch.gui.widget.ScrollableList;
import com.nort8985.chestsearch.gui.widget.SimpleButton;
import com.nort8985.chestsearch.search.ContainerNaming;
import com.nort8985.chestsearch.search.SearchFilter;
import com.nort8985.chestsearch.util.ClientQueryContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lists every storage the mod knows about for the current world.
 *
 * <p>Features: filtering by type, text filter over name/coordinates, sorting, chunk-load status and
 * a per-row action that opens the contents. The list is rebuilt from a database snapshot only when
 * the revision changes, never per frame.
 */
public class StorageListScreen extends ScreenBase {
	private static final int ROW_HEIGHT = 24;

	private final Screen parent;
	private final ClientQueryContext queryContext = new ClientQueryContext();

	private TextFieldWidget filterField;
	private ScrollableList list;
	private String textFilter = "";
	private SearchFilter filter = SearchFilter.defaults();
	private List<ChestData> visible = List.of();
	private long cachedRevision = Long.MIN_VALUE;
	private int sortIndex;

	private static final SearchFilter.SortMode[] SORTS = {
			SearchFilter.SortMode.DISTANCE,
			SearchFilter.SortMode.TYPE,
			SearchFilter.SortMode.COORDINATES,
			SearchFilter.SortMode.LAST_SCANNED,
			SearchFilter.SortMode.COUNT
	};

	public StorageListScreen(Screen parent) {
		super(Text.translatable("chestsearch.storage.title"));
		this.parent = parent;
	}

	@Override
	protected int computeWidth() {
		return 380;
	}

	@Override
	protected int computeHeight() {
		return 260;
	}

	@Override
	protected void buildLayout() {
		if (mod() == null) {
			return;
		}
		int contentLeft = left + 8;
		int contentWidth = panelWidth - 16;
		int fieldY = top + TITLE_HEIGHT + 6;

		filterField = new TextFieldWidget(textRenderer, contentLeft, fieldY, contentWidth - 104, 18,
				Text.translatable("chestsearch.storage.searchHint"));
		filterField.setMaxLength(64);
		filterField.setPlaceholder(Text.translatable("chestsearch.storage.searchHint"));
		filterField.setText(textFilter);
		filterField.setChangedListener(value -> {
			textFilter = value;
			cachedRevision = Long.MIN_VALUE;
		});
		addDrawableChild(filterField);

		addDrawableChild(new SimpleButton(contentLeft + contentWidth - 100, fieldY, 50, 18,
				Text.translatable("chestsearch.filter.all"), () -> setTypes(EnumSet.noneOf(StorageType.class))));
		addDrawableChild(new SimpleButton(contentLeft + contentWidth - 48, fieldY, 48, 18,
				Text.translatable("chestsearch.filter.chests"), () -> setTypes(EnumSet.of(StorageType.CHEST,
						StorageType.DOUBLE_CHEST, StorageType.TRAPPED_CHEST, StorageType.DOUBLE_TRAPPED_CHEST))));

		int chipsY = fieldY + 22;
		int chipX = contentLeft;
		chipX += addChip(chipX, chipsY, "chestsearch.filter.barrels", EnumSet.of(StorageType.BARREL));
		chipX += addChip(chipX, chipsY, "chestsearch.filter.shulkers", EnumSet.of(StorageType.SHULKER_BOX));
		chipX += addChip(chipX, chipsY, "chestsearch.filter.loaded", null);
		addChip(chipX, chipsY, "sort", null);

		int listTop = chipsY + 16;
		int listBottom = top + panelHeight - FOOTER_HEIGHT;
		list = new ScrollableList(new StorageRows());
		list.setBounds(contentLeft, listTop, contentWidth, Math.max(20, listBottom - listTop));
	}

	private int addChip(int x, int y, String key, Set<StorageType> types) {
		String label;
		boolean active;
		Runnable action;
		if (key.equals("sort")) {
			label = Text.translatable("chestsearch.sort." + SORTS[sortIndex % SORTS.length].getId().replace("_", ""))
					.getString();
			active = true;
			action = this::cycleSort;
		} else if (key.equals("chestsearch.filter.loaded")) {
			label = Text.translatable(key).getString();
			active = filter.isOnlyLoadedChunks();
			action = () -> {
				filter = filter.withOnlyLoadedChunks(!filter.isOnlyLoadedChunks());
				cachedRevision = Long.MIN_VALUE;
				clearAndInit();
			};
		} else {
			label = Text.translatable(key).getString();
			active = types != null && filter.getTypes().equals(types);
			action = () -> setTypes(types == null ? EnumSet.noneOf(StorageType.class) : EnumSet.copyOf(types));
		}
		int width = textRenderer.getWidth(label) + 10;
		SimpleButton button = new SimpleButton(x, y, width, 14, Text.literal(label), action);
		button.setHighlight(active);
		addDrawableChild(button);
		return width + 3;
	}

	private void setTypes(Set<StorageType> types) {
		filter = filter.withTypes(types);
		cachedRevision = Long.MIN_VALUE;
		clearAndInit();
	}

	private void cycleSort() {
		sortIndex = (sortIndex + 1) % SORTS.length;
		cachedRevision = Long.MIN_VALUE;
		clearAndInit();
	}

	// ------------------------------------------------------------------------------------------

	@Override
	protected void renderWindow(DrawContext context, int mouseX, int mouseY, float delta) {
		queryContext.newFrame();
		String world = mod() != null && mod().getCurrentWorld() != null
				? mod().getCurrentWorld().getDisplayName() : "";
		drawFrame(context, Text.translatable("chestsearch.storage.title").getString(), world);
		renderWidgets(context, mouseX, mouseY, delta);

		ChestSearchClient client = mod();
		if (client == null || client.getDatabase() == null) {
			return;
		}
		rebuildIfNeeded();

		list.render(context, mouseX, mouseY);

		int y = top + panelHeight - FOOTER_HEIGHT + 3;
		Draw.separator(context, left + 8, y - 2, panelWidth - 16);
		String count = Text.translatable("chestsearch.storage.count", String.valueOf(visible.size())).getString();
		context.drawTextWithShadow(textRenderer, count, left + 8, y + 2, Theme.TEXT_SECONDARY);
		String db = Text.translatable("chestsearch.settings.database",
				String.valueOf(client.getDatabase().size())).getString();
		context.drawTextWithShadow(textRenderer, db, left + panelWidth - 8 - textRenderer.getWidth(db), y + 2,
				Theme.TEXT_MUTED);

		if (visible.isEmpty()) {
			Draw.textCentered(context, textRenderer, Text.translatable("chestsearch.storage.empty").getString(),
					left + panelWidth / 2, list.getY() + list.getHeight() / 2, Theme.TEXT_MUTED);
		}
	}

	private void rebuildIfNeeded() {
		ChestSearchClient client = mod();
		long revision = client.getDatabase().getRevision();
		if (revision == cachedRevision) {
			return;
		}
		cachedRevision = revision;

		List<ChestData> all = client.getDatabase().snapshot();
		List<ChestData> filtered = new ArrayList<>(all.size());
		String needle = textFilter == null ? "" : textFilter.trim().toLowerCase(Locale.ROOT);
		for (ChestData entry : all) {
			if (!entry.getType().isSearchable()) {
				continue;
			}
			if (filter.hasTypeFilter() && !filter.getTypes().contains(entry.getType())) {
				continue;
			}
			if (filter.isOnlyLoadedChunks() && !queryContext.isChunkLoaded(entry.getDimension(), entry.getPos())) {
				continue;
			}
			if (!needle.isEmpty() && !matchesText(entry, needle)) {
				continue;
			}
			filtered.add(entry);
		}
		sort(filtered);
		visible = List.copyOf(filtered);
	}

	private boolean matchesText(ChestData entry, String needle) {
		String name = ContainerNaming.describe(entry).toLowerCase(Locale.ROOT);
		String coords = (entry.getPos().x() + " " + entry.getPos().y() + " " + entry.getPos().z()).toLowerCase(Locale.ROOT);
		String coordsComma = entry.getPos().format();
		return name.contains(needle) || coords.contains(needle) || coordsComma.contains(needle)
				|| Integer.toString(entry.getPos().x()).equals(needle)
				|| Integer.toString(entry.getPos().y()).equals(needle)
				|| Integer.toString(entry.getPos().z()).equals(needle);
	}

	private void sort(List<ChestData> entries) {
		SearchFilter.SortMode mode = SORTS[sortIndex % SORTS.length];
		Comparator<ChestData> comparator = switch (mode) {
			case DISTANCE -> Comparator.comparingDouble(entry -> queryContext.distanceSq(entry.getDimension(), entry.getPos()));
			case TYPE -> Comparator.comparing(entry -> entry.getType().ordinal());
			case COORDINATES -> Comparator.comparingInt((ChestData e) -> e.getPos().x())
					.thenComparingInt(e -> e.getPos().z()).thenComparingInt(e -> e.getPos().y());
			case LAST_SCANNED -> Comparator.comparingLong(ChestData::getLastScanned).reversed();
			default -> Comparator.comparingInt(ChestData::totalItemCount).reversed();
		};
		entries.sort(comparator);
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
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
		MinecraftClient.getInstance().setScreen(parent instanceof ChestSearchScreen ? parent : null);
	}

	private final class StorageRows implements ScrollableList.RowProvider {
		@Override
		public int rowCount() {
			return visible.size();
		}

		@Override
		public int rowHeight() {
			return ROW_HEIGHT;
		}

		@Override
		public void renderRow(DrawContext context, int index, int x, int y, int width, int height, boolean hovered,
				int mouseX, int mouseY) {
			if (index < 0 || index >= visible.size()) {
				return;
			}
			ChestData entry = visible.get(index);
			boolean loaded = queryContext.isChunkLoaded(entry.getDimension(), entry.getPos());
			int background = hovered ? Theme.ROW_HOVER : (index % 2 == 0 ? Theme.ROW_BACKGROUND : Theme.ROW_BACKGROUND_ALT);
			Draw.card(context, x, y, width, height - 1, background);

			int accent = ContainerNaming.typeColor(entry.getType());
			context.fill(x, y, x + 2, y + height - 1, accent);

			String name = ContainerNaming.describe(entry);
			Draw.text(context, textRenderer, name, x + 7, y + 3, Theme.TEXT_PRIMARY, width - 120);

			String details = entry.getPos().format() + "  " + ContainerNaming.dimensionShort(entry.getDimension());
			Draw.text(context, textRenderer, details, x + 7, y + 13, Theme.TEXT_SECONDARY, width - 120);

			String items = entry.distinctItemCount() + " / " + EntryCounts.total(entry);
			Draw.textRight(context, textRenderer, items, x + width - 6, y + 3, Theme.TEXT_COUNT);

			String status = loaded ? Text.translatable("chestsearch.status.loaded").getString()
					: Text.translatable("chestsearch.status.unloaded").getString();
			Draw.textRight(context, textRenderer, status, x + width - 6, y + 13,
					loaded ? Theme.SUCCESS : Theme.TEXT_MUTED);
		}

		@Override
		public void onRowClicked(int index, int mouseX, int mouseY) {
			if (index < 0 || index >= visible.size()) {
				return;
			}
			ChestData entry = visible.get(index);
			int width = list.getWidth();
			if (mouseX >= list.getX() + width - 26) {
				// Marker column toggles a waypoint.
				ChestSearchClient client = mod();
				if (client.getWaypoints().isTracked(entry.getId())) {
					client.getWaypoints().remove(entry.getId());
				} else {
					client.getWaypoints().track(entry);
					client.getWaypoints().focus(entry.getId());
				}
				return;
			}
			MinecraftClient.getInstance().setScreen(new StorageDetailsScreen(entry, StorageListScreen.this));
		}

		@Override
		public boolean onRowRightClicked(int index, int mouseX, int mouseY) {
			if (index < 0 || index >= visible.size()) {
				return false;
			}
			ChestData entry = visible.get(index);
			MinecraftClient.getInstance().setScreen(new StorageDetailsScreen(entry, StorageListScreen.this));
			return true;
		}

		@Override
		public List<Text> tooltip(int index) {
			if (index < 0 || index >= visible.size()) {
				return null;
			}
			ChestData entry = visible.get(index);
			boolean loaded = queryContext.isChunkLoaded(entry.getDimension(), entry.getPos());
			List<Text> lines = new ArrayList<>();
			lines.add(Text.literal(ContainerNaming.describe(entry)).formatted(net.minecraft.util.Formatting.WHITE));
			lines.add(Text.literal(Text.translatable("chestsearch.details.type").getString() + ": "
					+ Text.translatable(ContainerNaming.translationKey(entry.getType())).getString()));
			lines.add(Text.literal(entry.getPos().format() + " • "
					+ ContainerNaming.dimensionName(entry.getDimension())));
			lines.add(Text.literal(Text.translatable("chestsearch.storage.items",
					String.valueOf(entry.totalItemCount())).getString()));
			lines.add(Text.literal(Text.translatable("chestsearch.storage.lastScan",
					ChestSearchScreen.ageText((System.currentTimeMillis() - entry.getLastScanned()) / 60_000L))
					.getString()));
			lines.add(Text.literal(Text.translatable("chestsearch.status." + (loaded ? "loaded" : "unloaded"))
					.getString()).formatted(loaded ? net.minecraft.util.Formatting.GREEN
					: net.minecraft.util.Formatting.DARK_GRAY));
			return lines;
		}
	}

	/** Small helper for the row text. */
	private static final class EntryCounts {
		private EntryCounts() {
		}

		static int total(ChestData entry) {
			return entry.totalItemCount();
		}
	}
}
