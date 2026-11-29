package com.nort8985.chestsearch.util;

import org.slf4j.Logger;

/**
 * Rate limited failure reporting for render and tick callbacks.
 *
 * <p>Wraps a {@link RateLimiter} and turns a failure into one log line per interval:
 *
 * <ul>
 *     <li>the first failure is logged with its stack trace,</li>
 *     <li>failures inside the interval are only counted,</li>
 *     <li>the next failure after the interval is logged again, together with how many failures were
 *         swallowed — so a problem that returns is visible instead of being lost after the first
 *         line.</li>
 * </ul>
 *
 * <p>Nothing here may throw: it is called from {@code catch} blocks.
 */
public final class RenderGuard {
	private final String name;
	private final RateLimiter limiter;

	public RenderGuard(String name) {
		this(name, new RateLimiter());
	}

	public RenderGuard(String name, RateLimiter limiter) {
		this.name = name == null || name.isBlank() ? "unnamed" : name;
		this.limiter = limiter == null ? new RateLimiter() : limiter;
	}

	/** Records a failure and logs it at most once per interval. */
	public void fail(Logger logger, String message, Throwable error) {
		if (!limiter.record()) {
			return;
		}
		if (logger == null) {
			return;
		}
		int swallowed = limiter.takeSuppressed();
		String detail = error == null ? "unknown error" : error.toString();
		if (swallowed > 0) {
			logger.error("{} [{}] again, {} swallowed, {} in total: {}",
					message, name, swallowed, limiter.totalEvents(), detail);
		} else {
			logger.error("{} [{}], {} in total: {}", message, name, limiter.totalEvents(), detail);
		}
		logDetails(logger, error);
	}

	private static void logDetails(Logger logger, Throwable error) {
		if (error != null && logger.isDebugEnabled()) {
			logger.debug("Details of the guarded failure", error);
		}
	}

	/** How often the guarded code failed since construction or the last {@link #reset()}. */
	public int totalFailures() {
		return limiter.totalEvents();
	}

	/** How many failures were not logged because of the interval. */
	public int suppressedFailures() {
		return limiter.suppressedEvents();
	}

	/** Whether the next failure would be logged. */
	public boolean shouldReport() {
		return limiter.shouldReport();
	}

	/** Forgets the history, e.g. after a world change. */
	public void reset() {
		limiter.reset();
	}

	@Override
	public String toString() {
		return "RenderGuard[" + name + ", failures=" + limiter.totalEvents()
				+ ", suppressed=" + limiter.suppressedEvents() + "]";
	}
}
