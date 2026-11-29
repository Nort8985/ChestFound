package com.nort8985.chestsearch.gui.widget;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;

/**
 * Base class for the small custom buttons of ChestSearch.
 *
 * <p>Subclasses implement {@link #handleClick()} and {@link #drawContent}. Hover/active handling is
 * done by the vanilla {@link ClickableWidget} machinery, so keyboard navigation and narration keep
 * working.
 */
public abstract class Clickable extends ClickableWidget {
	private boolean highlight;

	protected Clickable(int x, int y, int width, int height, Text message) {
		super(x, y, width, height, message);
	}

	/** Subclass hook invoked on a successful left click. */
	protected abstract void handleClick();

	/** Draws the button content; the background is already painted. */
	protected abstract void drawContent(DrawContext context, int mouseX, int mouseY, float delta, boolean hovered);

	/** Whether the widget paints its own background (default true). */
	protected boolean drawsBackgroundChrome() {
		return true;
	}

	public void setHighlight(boolean highlight) {
		this.highlight = highlight;
	}

	public boolean isHighlighted() {
		return highlight;
	}

	@Override
	protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		boolean hovered = isHovered() && active;
		if (drawsBackgroundChrome()) {
			int background = hovered ? Theme2.BUTTON_HOVER : Theme2.BUTTON;
			if (highlight) {
				background = Theme2.BUTTON_ACTIVE;
			}
			if (!active) {
				background = Theme2.BUTTON_DISABLED;
			}
			Draw.panel(context, getX(), getY(), getWidth(), getHeight(), background, Theme2.BUTTON_BORDER);
		}
		drawContent(context, mouseX, mouseY, delta, hovered);
	}

	@Override
	public void onClick(Click click, boolean doubled) {
		if (!active) {
			return;
		}
		playClickSound();
		handleClick();
	}

	/** Plays the vanilla button click through the widget implementation (mapping safe). */
	protected void playClickSound() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.getSoundManager() != null) {
			playDownSound(client.getSoundManager());
		}
	}

	@Override
	protected void appendClickableNarrations(net.minecraft.client.gui.screen.narration.NarrationMessageBuilder builder) {
		appendDefaultNarrations(builder);
	}

	/** Convenience helpers for the subclasses. */
	protected void drawLabel(DrawContext context, int color) {
		Draw.textCentered(context, MinecraftClient.getInstance().textRenderer, getMessage().getString(),
				getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2, color);
	}

	/** Colours used by custom widgets (kept separate from the screen theme for clarity). */
	public static final class Theme2 {
		public static final int BUTTON = 0xFF2C3340;
		public static final int BUTTON_HOVER = 0xFF3B465A;
		public static final int BUTTON_ACTIVE = 0xFF4E7AB5;
		public static final int BUTTON_DISABLED = 0xFF232830;
		public static final int BUTTON_BORDER = 0xFF49546A;

		private Theme2() {
		}
	}
}
