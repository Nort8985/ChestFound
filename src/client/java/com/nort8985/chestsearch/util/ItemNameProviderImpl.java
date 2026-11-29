package com.nort8985.chestsearch.util;

import com.nort8985.chestsearch.client.ChestSearchClient;
import com.nort8985.chestsearch.search.ItemNameResolver;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Resolves item names through Minecraft's registry and the active language.
 *
 * <p>Only client side state is used: {@code Registries.ITEM} plus the loaded translation table.
 * Modded items behave exactly like vanilla ones — if the client knows the id but has no
 * translation, the id is prettified and stays searchable by id.
 *
 * <p>Every item id is resolved once and then cached inside {@link ItemNameResolver}; this class only
 * provides the raw lookup. Results are cached in a small local map as well, because the item
 * registry lookup is a hash map access but the translation lookup is not free.
 */
public final class ItemNameProviderImpl implements ItemNameResolver.NameProvider {
	private final Map<String, Item> itemCache = new HashMap<>(8192);
	private final Map<String, String> displayCache = new HashMap<>(8192);

	public ItemNameProviderImpl() {
	}

	@Override
	public String displayName(String itemId) {
		String cached = displayCache.get(itemId);
		if (cached != null) {
			return cached;
		}
		Item item = item(itemId);
		if (item == null) {
			return "";
		}
		String name;
		try {
			name = new ItemStack(item).getName().getString();
		} catch (RuntimeException e) {
			ChestSearchClient.LOGGER.debug("Could not resolve name for {}", itemId, e);
			name = "";
		}
		displayCache.put(itemId, name);
		return name;
	}

	/**
	 * The English name is only readable through the active language table. The item id is indexed
	 * separately and already contains the English words ("diamond" for
	 * "minecraft:diamond"), so English searches work regardless of the selected language.
	 */
	@Override
	public String englishName(String itemId) {
		return "";
	}

	/** Human readable fallback name for English matching when the display name is localized. */
	public String fallbackEnglish(String itemId) {
		return ItemNameResolver.prettify(itemId);
	}

	/** Drops the caches; must be called after a language or resource reload. */
	public void invalidate() {
		displayCache.clear();
	}

	private Item item(String itemId) {
		if (itemId == null || itemId.isEmpty()) {
			return null;
		}
		Item cached = itemCache.get(itemId);
		if (cached != null) {
			return cached;
		}
		try {
			Identifier identifier = Identifier.tryParse(itemId.toLowerCase(Locale.ROOT));
			if (identifier == null) {
				return null;
			}
			Item item = Registries.ITEM.get(identifier);
			if (item == null) {
				return null;
			}
			itemCache.put(itemId, item);
			return item;
		} catch (RuntimeException e) {
			return null;
		}
	}
}
