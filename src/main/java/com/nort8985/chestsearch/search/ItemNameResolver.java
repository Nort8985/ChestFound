package com.nort8985.chestsearch.search;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves item ids to localized names.
 *
 * <p>The search index must be able to match Russian and English names, so every item id is stored
 * with three lowercase haystacks: the display name in the active language, the English name and the
 * id itself. Names are resolved through a pluggable {@link NameProvider}, which is backed by
 * Minecraft's language files in the game and by a fake provider in unit tests.
 */
public final class ItemNameResolver {
	/** Supplies names for an item id; must be called on the client thread. */
	public interface NameProvider {
		/** The name shown to the player, or {@code null} when unknown. */
		String displayName(String itemId);

		/** The English name, or {@code null} when unknown. */
		String englishName(String itemId);
	}

	private static final NameProvider NONE = new NameProvider() {
		@Override
		public String displayName(String itemId) {
			return null;
		}

		@Override
		public String englishName(String itemId) {
			return null;
		}
	};

	private final Map<String, ResolvedName> cache = new ConcurrentHashMap<>();
	private volatile NameProvider provider = NONE;
	private volatile long generation;

	public void setProvider(NameProvider provider) {
		this.provider = provider == null ? NONE : provider;
		// Names may have changed (language switch / resource reload).
		generation++;
		cache.clear();
	}

	public long getGeneration() {
		return generation;
	}

	/**
	 * Returns (and caches) the resolved name data for an item id. Unknown items fall back to a
	 * prettified id, so modded items without a translation still show up in the UI.
	 */
	public ResolvedName resolve(String itemId) {
		if (itemId == null) {
			return ResolvedName.EMPTY;
		}
		ResolvedName cached = cache.get(itemId);
		if (cached != null) {
			return cached;
		}
		NameProvider current = provider;
		String display = safe(current.displayName(itemId));
		String english = safe(current.englishName(itemId));
		if (display == null) {
			display = english;
		}
		if (english == null) {
			english = display;
		}
		boolean localized = display != null;
		if (display == null) {
			display = prettify(itemId);
		}
		if (english == null) {
			english = prettify(itemId);
		}
		ResolvedName resolved = new ResolvedName(itemId, display, english, localized);
		cache.put(itemId, resolved);
		return resolved;
	}

	private static String safe(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value;
	}

	/** "minecraft:redstone_lamp" -> "Redstone Lamp". */
	public static String prettify(String itemId) {
		if (itemId == null) {
			return "";
		}
		String path = itemId;
		int colon = path.indexOf(':');
		if (colon >= 0 && colon + 1 < path.length()) {
			path = path.substring(colon + 1);
		}
		String[] words = path.split("_");
		StringBuilder builder = new StringBuilder(path.length());
		for (String word : words) {
			if (word.isEmpty()) {
				continue;
			}
			if (!builder.isEmpty()) {
				builder.append(' ');
			}
			builder.append(Character.toUpperCase(word.charAt(0)));
			if (word.length() > 1) {
				builder.append(word, 1, word.length());
			}
		}
		return builder.isEmpty() ? itemId : builder.toString();
	}

	public Collection<String> cachedIds() {
		return Collections.unmodifiableSet(cache.keySet());
	}

	public void clear() {
		cache.clear();
	}

	/** Resolved, lowercase-ready name data for one item. */
	public record ResolvedName(String itemId, String displayName, String englishName, boolean localized) {
		public static final ResolvedName EMPTY = new ResolvedName("", "", "", false);

		public String searchHaystack() {
			return itemId + '\u0001' + displayName + '\u0001' + englishName;
		}
	}
}
