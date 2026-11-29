package com.nort8985.chestsearch.gui.widget;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.ColorHelper;

/**
 * Small drawing helpers shared by all ChestSearch screens.
 *
 * <p>Everything goes through the vanilla {@link DrawContext} API (plain coloured quads and the
 * built-in font) so the UI scales correctly with the GUI scale factor and needs no custom textures
 * or shaders.
 */
public final class Draw {
	private Draw() {
	}

	/** Filled panel with a 1px border. */
	public static void panel(DrawContext context, int x, int y, int width, int height, int fill, int border) {
		if (width <= 0 || height <= 0) {
			return;
		}
		context.fill(x - 1, y - 1, x + width + 1, y + height + 1, border);
		context.fill(x, y, x + width, y + height, fill);
	}

	/** Vertical gradient inside a rectangle (two stacked quads). */
	public static void gradientV(DrawContext context, int x, int y, int width, int height, int top, int bottom) {
		if (width <= 0 || height <= 0) {
			return;
		}
		int half = height / 2;
		context.fill(x, y, x + width, y + half, top);
		context.fill(x, y + half, x + width, y + height, bottom);
	}

	/** A rounded-looking "card" background (inset corners faked by a second quad). */
	public static void card(DrawContext context, int x, int y, int width, int height, int fill) {
		context.fill(x, y, x + width, y + height, fill);
		int accent = (fill & 0x00FFFFFF) | 0x20000000;
		context.fill(x + 1, y + 1, x + width - 1, y + 2, accent);
	}

	/** Text with a drop shadow, clipped to a maximum width using an ellipsis. */
	public static void text(DrawContext context, TextRenderer font, String value, int x, int y, int color,
			int maxWidth) {
		String text = value == null ? "" : value;
		if (maxWidth > 0 && font.getWidth(text) > maxWidth) {
			text = font.trimToWidth(text, Math.max(0, maxWidth - font.getWidth("…"))) + "…";
		}
		context.drawTextWithShadow(font, text, x, y, color);
	}

	/** Right aligned text. */
	public static void textRight(DrawContext context, TextRenderer font, String value, int rightX, int y,
			int color) {
		String text = value == null ? "" : value;
		context.drawTextWithShadow(font, text, rightX - font.getWidth(text), y, color);
	}

	/** Centered text. */
	public static void textCentered(DrawContext context, TextRenderer font, String value, int centerX, int y,
			int color) {
		String text = value == null ? "" : value;
		context.drawTextWithShadow(font, text, centerX - font.getWidth(text) / 2, y, color);
	}

	/** A small pill-shaped label. Returns the width it consumed. */
	public static int chip(DrawContext context, TextRenderer font, String label, int x, int y, int background,
			int textColor) {
		int width = font.getWidth(label) + 8;
		context.fill(x, y, x + width, y + 11, background);
		context.drawTextWithShadow(font, label, x + 4, y + 2, textColor);
		return width;
	}

	/** 1px horizontal separator. */
	public static void separator(DrawContext context, int x, int y, int width) {
		context.fill(x, y, x + width, y + 1, 0x554C5666);
	}

	/** Blends two ARGB colours. */
	public static int mix(int a, int b, float t) {
		return ColorHelper.lerp(t, a, b);
	}

	/** Draws a text line plus a second one in a muted colour for details. */
	public static void twoLine(DrawContext context, TextRenderer font, String first, String second,
			int x, int y, int firstColor, int secondColor, int maxWidth) {
		text(context, font, first, x, y, firstColor, maxWidth);
		if (second != null && !second.isEmpty()) {
			text(context, font, second, x, y + font.fontHeight + 1, secondColor, maxWidth);
		}
	}

	/** Applies an alpha factor to a colour. */
	public static int alpha(int color, float alpha) {
		int a = (int) (((color >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, alpha)));
		return (a << 24) | (color & 0x00FFFFFF);
	}
}
