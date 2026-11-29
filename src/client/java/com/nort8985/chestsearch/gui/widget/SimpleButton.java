package com.nort8985.chestsearch.gui.widget;

import com.nort8985.chestsearch.gui.theme.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * A compact themed text button. Used everywhere instead of the vanilla grey buttons so the whole
 * window looks like one piece.
 */
public class SimpleButton extends Clickable {
	private final Runnable action;
	private boolean primary;

	public SimpleButton(int x, int y, int width, int height, Text message, Runnable action) {
		super(x, y, width, height, message);
		this.action = action;
	}

	/** Marks the button as the primary action (accent background). */
	public SimpleButton primary() {
		this.primary = true;
		return this;
	}

	@Override
	protected void handleClick() {
		if (action != null) {
			action.run();
		}
	}

	@Override
	protected void drawContent(DrawContext context, int mouseX, int mouseY, float delta, boolean hovered) {
		int background;
		if (!active) {
			background = Theme2.BUTTON_DISABLED;
		} else if (primary) {
			background = hovered ? Theme.ACCENT : Theme.ACCENT_DIM;
		} else {
			background = hovered ? Theme2.BUTTON_HOVER : Theme2.BUTTON;
		}
		context.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), background);
		if (hovered && active) {
			context.fill(getX(), getY(), getX() + getWidth(), getY() + 1, Theme.ACCENT_TEXT);
		}
		if (isHighlighted()) {
			context.fill(getX(), getY() + getHeight() - 1, getX() + getWidth(), getY() + getHeight(), Theme.ACCENT);
		}
		int color = active ? (primary ? Theme.TEXT_ON_ACCENT : Theme.TEXT_PRIMARY) : Theme.TEXT_MUTED;
		String label = MinecraftClient.getInstance().textRenderer.trimToWidth(getMessage().getString(), getWidth() - 4);
		Draw.textCentered(context, MinecraftClient.getInstance().textRenderer, label,
				getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2, color);
	}
}
