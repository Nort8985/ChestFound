package com.nort8985.chestsearch.gui.theme;

/**
 * Central place for the look of the ChestSearch UI.
 *
 * <p>All colours are 0xAARRGGBB integers so they can be handed to {@code DrawContext.fill} without
 * conversions in the render loop. Changing the theme here updates every screen at once.
 */
public final class Theme {
	private Theme() {
	}

	// Base surfaces
	public static final int PANEL_BACKGROUND = 0xF01A1D25;
	public static final int PANEL_BACKGROUND_INNER = 0xFF20242E;
	public static final int PANEL_BORDER = 0xFF4C5666;
	public static final int PANEL_BORDER_LIGHT = 0xFF8FA3C0;
	public static final int HEADER_BACKGROUND = 0xFF2A3242;

	// Rows
	public static final int ROW_BACKGROUND = 0x6014181F;
	public static final int ROW_BACKGROUND_ALT = 0x3014181F;
	public static final int ROW_HOVER = 0x50A9C4F5;
	public static final int ROW_CARD = 0x8A1E232C;

	// Accents
	public static final int ACCENT = 0xFF6FA8DC;
	public static final int ACCENT_DIM = 0xFF4A7CB5;
	public static final int ACCENT_TEXT = 0xFFBFD8F5;
	public static final int SUCCESS = 0xFF74C365;
	public static final int WARNING = 0xFFE0A93B;
	public static final int DANGER = 0xFFE06C75;

	// Text
	public static final int TEXT_PRIMARY = 0xFFF2F4F8;
	public static final int TEXT_SECONDARY = 0xFFA8B2C1;
	public static final int TEXT_MUTED = 0xFF6E7787;
	public static final int TEXT_ON_ACCENT = 0xFFFFFFFF;
	public static final int TEXT_COUNT = 0xFFFFD86B;

	// Chips / badges
	public static final int CHIP_BACKGROUND = 0xFF39404F;
	public static final int CHIP_BACKGROUND_ACTIVE = 0xFF4E7AB5;
	public static final int CHIP_TEXT = 0xFFDCE2EC;

	// Dimensions
	public static final int DIMENSION_OVERWORLD = 0xFF74C365;
	public static final int DIMENSION_NETHER = 0xFFE06C75;
	public static final int DIMENSION_END = 0xFFB79CE8;

	public static final int PADDING = 6;
	public static final int ROW_HEIGHT = 26;

	/** Colour matching a dimension id. */
	public static int dimensionColor(String dimensionId) {
		if (dimensionId == null) {
			return TEXT_MUTED;
		}
		return switch (dimensionId) {
			case "minecraft:overworld" -> DIMENSION_OVERWORLD;
			case "minecraft:the_nether" -> DIMENSION_NETHER;
			case "minecraft:the_end" -> DIMENSION_END;
			default -> ACCENT_TEXT;
		};
	}

	/** Colour for an age in seconds (how long ago a storage was scanned). */
	public static int freshnessColor(long ageSeconds) {
		if (ageSeconds < 600) {
			return SUCCESS;
		}
		if (ageSeconds < 3600) {
			return WARNING;
		}
		return DANGER;
	}
}
