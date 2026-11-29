package com.nort8985.chestsearch.util;

import java.util.function.LongSupplier;

import org.slf4j.Logger;

/**
 * Rate limited failure reporting for render callbacks.
 *
 * <p>Rendering happens many times per second. A broken path therefore fails many times per second,
 * and logging every failure would flood the log (and, at 200+ frames, slow the game down until it
 * is unplayable). This guard keeps the mod diagnosable without that cost:
 *
 * <ul>
 *     <li>the first failure is logged with the full stack trace,</li>
 *     <li>repeated failures inside the interval are only counted,</li>
 *     <li>after the interval has passed the next failure is logged again, together with how many
 *         failures were swallowed in the meantime.</li>
 * </ul>
 *
 * <p>Pure Java with an injectable clock, so the behaviour is unit tested.
 */
public final class RenderGuard {
	/** Default: at most one report per five seconds. */
	public static final long DEFAULT_INTERVAL_MILLIS = 5_000L;

	private final String name;
	private final long intervalMillis;
	private final LongSupplier clock;

	private int totalFailures;
	private int suppressed;
	private long lastReport = Long.MIN_VALUE;

	public RenderGuard(String name) {
		this(name, DEFAULT_INTERVAL_MILLIS, System::currentTimeMillis);
	}

	public RenderGuard(String name, long intervalMillis, LongSupplier clock) {
		this.name = name == null ? "unnamed" : name;
		this.intervalMillis = Math.max(0L, intervalMillis);
		this.clock = clock == null ? System::currentTimeMillis : clock;
	}

	/** Records a failure and logs it at most once per interval. */
	public void fail(Logger logger, String message, Throwable error) {
		totalFailures++;
		if (!shouldReport()) {
			suppressed++;
			return;
		}
		report(logger, message, error);
	}

	/** Whether a report is due right now. Does not consume the interval. */
	public boolean shouldReport() {
		long now = clock.getAsLong();
		if (lastReport == Long.MIN_VALUE) {
			return true;
		}
		return now - lastReport >= intervalMillis;
	}

	private void report(Logger logger, String message, Throwable error) {
		long now = clock.getAsLong();
		int swallowed = suppressed;
		suppressed = 0;
		lastReport = now;
		if (logger == null) {
			return;
		}
		if (totalFailures == 1) {
			logger.error("{} [{}]: {}", message, name, describe(error));
			logStackTrace(logger, error);
			return;
		}
		if (swallowed > 0) {
			logger.error("{} [{}] again after {} suppressed failure(s), {} in total: {}",
					message, name, swallowed, totalFailures, describe(error));
		} else {
			logger.error("{} [{}], {} in total: {}", message, name, totalFailures, describe(error));
		}
		logStackTrace(logger, error);
	}

	private static void logStackTrace(Logger logger, Throwable error) {
		if (logger != null && logger.isDebugEnabled() && error != null) {
			logger.debug("Details of the guarded failure", error);
		}
	}

	private static String describe(Throwable error) {
		return error == null ? "unknown error" : error.toString();
	}

	/** How often the guarded code failed since construction (or the last {@link #reset()}). */
	public int totalFailures() {
		return totalFailures;
	}

	/** How many failures were not logged because of the interval. */
	public int suppressedFailures() {
		return suppressed;
	}

	/** Forgets the history, e.g. after the player fixed the cause and retried. */
	public void reset() {
		totalFailures = 0;
		suppressed = 0;
		lastReport = Long.MIN_VALUE;
	}

	@Override
	public String toString() {
		return "RenderGuard[" + name + ", failures=" + totalFailures + ", suppressed=" + suppressed + "]";
	}
}
