package com.nort8985.chestsearch.util;

import java.util.function.LongSupplier;

/**
 * Rate limiter for "this broke again" events.
 *
 * <p>Render code runs many times per second, so a broken path fails many times per second. Logging
 * every failure floods the log and, at hundreds of frames, slows the game down; logging only the very
 * first one hides a problem that came back later. This class allows one event per interval and keeps
 * counting what it swallowed, in the style of the guards the big client mods use.
 *
 * <p>Deliberately pure Java with an injectable clock and no logging dependency, so the behaviour is
 * unit tested; {@link RenderGuard} adds the logging on top.
 */
public final class RateLimiter {
	/** Default interval: at most one report per five seconds. */
	public static final long DEFAULT_INTERVAL_MILLIS = 5_000L;

	private final long intervalMillis;
	private final LongSupplier clock;

	private int totalEvents;
	private int suppressed;
	private long lastReport = Long.MIN_VALUE;

	public RateLimiter() {
		this(DEFAULT_INTERVAL_MILLIS, System::currentTimeMillis);
	}

	public RateLimiter(long intervalMillis, LongSupplier clock) {
		this.intervalMillis = Math.max(0L, intervalMillis);
		this.clock = clock == null ? System::currentTimeMillis : clock;
	}

	/**
	 * Counts one event and answers whether it has to be reported.
	 *
	 * @return {@code true} for the first event of the current interval, {@code false} while it lasts
	 */
	public boolean record() {
		totalEvents++;
		if (!shouldReport()) {
			suppressed++;
			return false;
		}
		lastReport = clock.getAsLong();
		return true;
	}

	/** Whether a report is due now. Does not count an event and does not consume the interval. */
	public boolean shouldReport() {
		if (lastReport == Long.MIN_VALUE) {
			return true;
		}
		return clock.getAsLong() - lastReport >= intervalMillis;
	}

	/** Number of events not reported because of the interval. Cleared when read. */
	public int takeSuppressed() {
		int count = suppressed;
		suppressed = 0;
		return count;
	}

	public int totalEvents() {
		return totalEvents;
	}

	public int suppressedEvents() {
		return suppressed;
	}

	public long intervalMillis() {
		return intervalMillis;
	}

	/** Forgets the history, e.g. after a world change or when the cause was fixed. */
	public void reset() {
		totalEvents = 0;
		suppressed = 0;
		lastReport = Long.MIN_VALUE;
	}
}
