package com.nort8985.chestsearch.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A parsed search query.
 *
 * <p>Supports:
 * <ul>
 *     <li>English item names: {@code diamond}</li>
 *     <li>Russian item names: {@code алмаз} (and partial forms like {@code алм})</li>
 *     <li>Item ids: {@code minecraft:diamond}, {@code diamond}, {@code modid:thing}</li>
 *     <li>Partial names: {@code diam}</li>
 *     <li>Several tokens: {@code iron ingot}, {@code алмаз блок}</li>
 * </ul>
 *
 * <p>Tokens are lowercased and normalised once per keystroke; matching itself is a simple
 * substring scan over precomputed, lowercased haystacks.
 */
public final class SearchQuery {
	private static final int MAX_TOKENS = 8;

	private final String raw;
	private final List<String> tokens;

	private SearchQuery(String raw, List<String> tokens) {
		this.raw = raw;
		this.tokens = tokens;
	}

	public static SearchQuery parse(String raw) {
		if (raw == null) {
			return new SearchQuery("", List.of());
		}
		String trimmed = raw.trim();
		if (trimmed.isEmpty()) {
			return new SearchQuery("", List.of());
		}
		String[] parts = trimmed.toLowerCase(Locale.ROOT).split("\\s+");
		List<String> tokens = new ArrayList<>(Math.min(parts.length, MAX_TOKENS));
		for (String part : parts) {
			String token = part.trim();
			if (token.isEmpty()) {
				continue;
			}
			tokens.add(token);
			if (tokens.size() >= MAX_TOKENS) {
				break;
			}
		}
		return new SearchQuery(trimmed, List.copyOf(tokens));
	}

	public static SearchQuery empty() {
		return new SearchQuery("", List.of());
	}

	/** The string the user typed. */
	public String raw() {
		return raw;
	}

	/** Lowercased tokens. */
	public List<String> tokens() {
		return tokens;
	}

	public boolean isEmpty() {
		return tokens.isEmpty();
	}

	/** The single token if the query has exactly one, else {@code null}. */
	public String singleToken() {
		return tokens.size() == 1 ? tokens.get(0) : null;
	}

	@Override
	public String toString() {
		return "SearchQuery[" + raw + "]";
	}
}
