package com.nort8985.chestsearch.gui;

import com.nort8985.chestsearch.client.ChestSearchClient;
import com.nort8985.chestsearch.gui.theme.Theme;
import com.nort8985.chestsearch.gui.widget.Draw;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/**
 * Common base for every ChestSearch window.
 *
 * <p>Provides:
 * <ul>
 *     <li>a consistent dark background with a subtle vignette,</li>
 *     <li>a title bar with the world name and a close button,</li>
 *     <li>helpers for creating styled buttons and text,</li>
 *     <li>the "pause the game" policy (the search window pauses singleplayer).</li>
 * </ul>
 *
 * The layout is computed from {@code width}/{@code height} on every init, so the GUI scales with
 * the player's GUI scale setting and any resolution.
 */
public abstract class ScreenBase extends Screen {
	protected static final int TITLE_HEIGHT = 22;
	protected static final int FOOTER_HEIGHT = 20;
	protected int left;
	protected int top;
	protected int panelWidth;
	protected int panelHeight;

	protected ScreenBase(Text title) {
		super(title);
	}

	protected ChestSearchClient mod() {
		return ChestSearchClient.get();
	}

	@Override
	protected void init() {
		super.init();
		panelWidth = Math.min(computeWidth(), width - 8);
		panelHeight = Math.min(computeHeight(), height - 8);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		buildLayout();
		addHeaderButtons();
	}

	/**
	 * Every window gets the same two header controls so nothing is ever unreachable: a settings
	 * shortcut and a close button. The settings window itself only gets the close button.
	 */
	private void addHeaderButtons() {
		int right = left + panelWidth - 20;
		addDrawableChild(new com.nort8985.chestsearch.gui.widget.SimpleButton(
				right, top + 3, 16, 16, Text.literal("\u2715"), this::close));
		if (!(this instanceof SettingsScreen)) {
			addDrawableChild(new com.nort8985.chestsearch.gui.widget.SimpleButton(
					right - 18, top + 3, 16, 16, Text.literal("\u2699"), () -> {
						if (minecraft != null) {
							minecraft.setScreen(new SettingsScreen(parentOrNull()));
						}
					}));
		}
	}

	/** The screen to return to when opening a sub-window from this one. */
	protected Screen parentOrNull() {
		return this;
	}

	/** Desired width of the window. */
	protected int computeWidth() {
		return 340;
	}

	/** Desired height of the window. */
	protected int computeHeight() {
		return 240;
	}

	/** Subclass builds its widgets here; {@link #left}, {@link #top}, sizes are already set. */
	protected abstract void buildLayout();

	@Override
	public boolean shouldPause() {
		// The inventory does not pause either; the search window is opened from the world.
		return false;
	}

	/** Draws the panel background, title bar and frame. */
	protected void drawFrame(DrawContext context, String title, String subtitle) {
		Draw.panel(context, left, top, panelWidth, panelHeight, Theme.PANEL_BACKGROUND, Theme.PANEL_BORDER);
		context.fill(left, top, left + panelWidth, top + TITLE_HEIGHT, Theme.HEADER_BACKGROUND);
		context.fill(left, top + TITLE_HEIGHT - 1, left + panelWidth, top + TITLE_HEIGHT, Theme.ACCENT_DIM);

		int titleArea = panelWidth - 56;
		context.drawTextWithShadow(textRenderer, title, left + 8, top + 7, Theme.TEXT_PRIMARY);
		if (subtitle != null && !subtitle.isEmpty()) {
			int titleWidth = textRenderer.getWidth(title);
			int available = titleArea - titleWidth - 6;
			if (available > 20) {
				Draw.text(context, textRenderer, subtitle, left + 8 + titleWidth + 6, top + 7,
						Theme.TEXT_MUTED, available);
			}
		}
	}

	/** Standard close button in the title bar. */
	protected void addCloseButton() {
		addDrawableChild(new com.nort8985.chestsearch.gui.widget.SimpleButton(
				left + panelWidth - 20, top + 3, 16, 16, Text.literal("✕"), this::close));
	}

	/** Creates a vanilla-styled button that still fits the theme. */
	protected ButtonWidget button(int x, int y, int w, int h, Text label, Runnable action) {
		return ButtonWidget.builder(label, b -> action.run()).dimensions(x, y, w, h).build();
	}

	/** Header chip text. */
	protected void chip(DrawContext context, String label, int x, int y, boolean active) {
		Draw.chip(context, textRenderer, label, x, y,
				active ? Theme.CHIP_BACKGROUND_ACTIVE : Theme.CHIP_BACKGROUND,
				active ? Theme.TEXT_ON_ACCENT : Theme.CHIP_TEXT);
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
		// Dim the game behind the window without the vanilla blur (keeps the world readable).
		context.fill(0, 0, width, height, 0x90101418);
	}

	/** Renders a scroll hint at the bottom of a list area. */
	protected void drawFooterHint(DrawContext context, String hint) {
		context.drawTextWithShadow(textRenderer, hint, left + 8, top + panelHeight - 12, Theme.TEXT_MUTED);
	}
}
