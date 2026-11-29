package com.nort8985.chestsearch.gui.widget;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;

/**
 * A lightweight, allocation-free scrollable list.
 *
 * <p>Unlike vanilla {@code EntryListWidget} it does not create one object per row: the owning screen
 * supplies the row count and paints a row on demand, which keeps large databases (thousands of
 * storages) cheap to render and lets ChestSearch draw rows with column alignment of its own.
 */
public final class ScrollableList implements Element {
	/** Delegate that the screen implements to provide data and interactions. */
	public interface RowProvider {
		int rowCount();

		int rowHeight();

		void renderRow(DrawContext context, int index, int x, int y, int width, int height, boolean hovered,
				int mouseX, int mouseY);

		default void onRowClicked(int index, int mouseX, int mouseY) {
		}

		default boolean onRowRightClicked(int index, int mouseX, int mouseY) {
			return false;
		}

		default void onRowHovered(int index) {
		}

		/** Optional tooltip for the row under the cursor; may return {@code null}. */
		default java.util.List<net.minecraft.text.Text> tooltip(int index) {
			return null;
		}
	}

	private final RowProvider provider;
	private int x;
	private int y;
	private int width;
	private int height;
	private double scroll;
	private int hoveredIndex = -1;
	private boolean dragging;
	private boolean focused;
	private double dragStartY;
	private double dragStartScroll;

	public ScrollableList(RowProvider provider) {
		this.provider = provider;
	}

	public void setBounds(int x, int y, int width, int height) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		clampScroll();
	}

	public int getX() {
		return x;
	}

	public int getY() {
		return y;
	}

	public int getWidth() {
		return width;
	}

	public int getHeight() {
		return height;
	}

	public int getHoveredIndex() {
		return hoveredIndex;
	}

	private int rowHeight() {
		return Math.max(1, provider.rowHeight());
	}

	private int visibleRows() {
		return Math.max(1, height / rowHeight());
	}

	private int maxScroll() {
		int content = provider.rowCount() * rowHeight();
		return Math.max(0, content - height);
	}

	public void clampScroll() {
		double max = maxScroll();
		if (scroll > max) {
			scroll = max;
		}
		if (scroll < 0) {
			scroll = 0;
		}
	}

	/** Ensures the given row is visible (after keyboard selection). */
	public void scrollToRow(int index) {
		int rowHeight = rowHeight();
		int top = index * rowHeight;
		int bottom = top + rowHeight;
		if (top < scroll) {
			scroll = top;
		} else if (bottom > scroll + height) {
			scroll = bottom - height;
		}
		clampScroll();
	}

	public int getFirstVisibleRow() {
		return (int) (scroll / rowHeight());
	}

	public void render(DrawContext context, int mouseX, int mouseY) {
		MinecraftClient client = MinecraftClient.getInstance();
		int rowHeight = rowHeight();
		int count = provider.rowCount();
		int first = (int) Math.floor(scroll / rowHeight);
		int offset = (int) (scroll - first * rowHeight);

		hoveredIndex = -1;
		context.enableScissor(x, y, x + width, y + height);
		try {
			int drawY = y - offset;
			for (int i = first; i < count && drawY < y + height; i++, drawY += rowHeight) {
				boolean hovered = mouseX >= x && mouseX < x + width && mouseY >= drawY && mouseY < drawY + rowHeight
						&& mouseY >= y && mouseY < y + height;
				if (hovered) {
					hoveredIndex = i;
				}
				provider.renderRow(context, i, x, drawY, width, rowHeight, hovered, mouseX, mouseY);
			}
		} finally {
			context.disableScissor();
		}

		if (hoveredIndex >= 0) {
			provider.onRowHovered(hoveredIndex);
		}
		renderScrollbar(context);
	}

	private void renderScrollbar(DrawContext context) {
		int max = maxScroll();
		if (max <= 0) {
			return;
		}
		int barX = x + width - 3;
		int barHeight = Math.max(16, (int) ((float) height * height / (height + max)));
		int barY = y + (int) ((float) (height - barHeight) * scroll / max);
		context.fill(barX, y, barX + 3, y + height, 0x30FFFFFF);
		context.fill(barX, barY, barX + 3, barY + barHeight, 0x90A9C4F5);
	}

	/** Hovered tooltip if any. */
	public java.util.List<net.minecraft.text.Text> getTooltip() {
		return hoveredIndex >= 0 ? provider.tooltip(hoveredIndex) : null;
	}

	// ------------------------------------------------------------------------------------------
	// Input
	// ------------------------------------------------------------------------------------------

	public boolean mouseClicked(Click click, boolean doubled) {
		int button = click.button();
		double mouseX = click.x();
		double mouseY = click.y();
		if (mouseX < x || mouseX >= x + width || mouseY < y || mouseY >= y + height) {
			return false;
		}
		if (button == 1) {
			if (hoveredIndex >= 0) {
				return provider.onRowRightClicked(hoveredIndex, (int) mouseX, (int) mouseY);
			}
			return false;
		}
		if (button == 0) {
			dragging = true;
			dragStartY = mouseY;
			dragStartScroll = scroll;
			if (hoveredIndex >= 0) {
				provider.onRowClicked(hoveredIndex, (int) mouseX, (int) mouseY);
			}
			return true;
		}
		return false;
	}

	public boolean mouseReleased(Click click) {
		boolean wasDragging = dragging;
		dragging = false;
		return wasDragging;
	}

	public boolean mouseDragged(Click click, double offsetX, double offsetY) {
		if (!dragging) {
			return false;
		}
		scroll = dragStartScroll - (click.y() - dragStartY);
		clampScroll();
		return true;
	}

	@Override
	public void setFocused(boolean focused) {
		this.focused = focused;
	}

	@Override
	public boolean isFocused() {
		return focused;
	}

	@Override
	public boolean isMouseOver(double mouseX, double mouseY) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	@Override
	public boolean charTyped(net.minecraft.client.input.CharInput input) {
		return false;
	}

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
		return false;
	}

	@Override
	public boolean keyReleased(net.minecraft.client.input.KeyInput input) {
		return false;
	}

	@Override
	public void mouseMoved(double mouseX, double mouseY) {
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		if (mouseX < x || mouseX >= x + width || mouseY < y || mouseY >= y + height) {
			return false;
		}
		scroll -= vertical * rowHeight();
		clampScroll();
		return true;
	}
}
