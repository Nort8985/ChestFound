package com.nort8985.chestsearch.gui.widget;

import com.nort8985.chestsearch.gui.theme.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * The small square ChestSearch button that is injected into container windows.
 *
 * <p>Purely drawn with quads and text (no texture) so it works with any resource pack and GUI scale.
 */
public class InventoryButton extends Clickable {
	private Runnable action;

	public InventoryButton(int x, int y, Text tooltip, Runnable action) {
		super(x, y, 16, 16, Text.literal("CS"));
		this.action = action;
		this.setTooltip(net.minecraft.client.gui.tooltip.Tooltip.of(tooltip));
	}

	public void setPosition(int x, int y) {
		if (getX() != x) {
			setX(x);
		}
		if (getY() != y) {
			setY(y);
		}
	}

	public void setAction(Runnable action) {
		this.action = action;
	}

	@Override
	protected void handleClick() {
		if (action != null) {
			action.run();
		}
	}

	@Override
	protected void drawContent(DrawContext context, int mouseX, int mouseY, float delta, boolean isHovered) {
		context.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xFF2B3341);
		context.fill(getX(), getY(), getX() + getWidth(), getY() + 1, Theme.ACCENT);
		context.drawTextWithShadow(MinecraftClient.getInstance().textRenderer, "CS",
				getX() + 3, getY() + 4, isHovered ? Theme.TEXT_ON_ACCENT : Theme.ACCENT_TEXT);
	}
}
