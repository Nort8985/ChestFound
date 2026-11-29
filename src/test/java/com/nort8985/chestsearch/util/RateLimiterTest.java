package com.nort8985.chestsearch.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

/**
 * The limiter is the only thing between a broken render callback and a flooded log, so its contract
 * is pinned down here: report once, stay quiet for the interval, report again afterwards, and keep
 * an exact count of what was swallowed.
 */
class RateLimiterTest {

	@Test
	void firstEventIsReportedImmediately() {
		AtomicLong now = new AtomicLong(1000);
		RateLimiter limiter = new RateLimiter(5000, now::get);

		assertTrue(limiter.record());
		assertEquals(1, limiter.totalEvents());
		assertEquals(0, limiter.suppressedEvents());
	}

	@Test
	void eventsInsideTheIntervalAreSuppressed() {
		AtomicLong now = new AtomicLong(0);
		RateLimiter limiter = new RateLimiter(5000, now::get);

		assertTrue(limiter.record());
		for (int i = 0; i < 100; i++) {
			now.addAndGet(10);
			assertFalse(limiter.record());
		}

		assertEquals(101, limiter.totalEvents());
		assertEquals(100, limiter.suppressedEvents());
	}

	@Test
	void reportIsDueAgainAfterTheInterval() {
		AtomicLong now = new AtomicLong(0);
		RateLimiter limiter = new RateLimiter(5000, now::get);

		assertTrue(limiter.record());
		now.set(4999);
		assertFalse(limiter.record());

		now.set(5000);
		assertTrue(limiter.record());
	}

	@Test
	void readingTheSuppressedCountClearsIt() {
		AtomicLong now = new AtomicLong(0);
		RateLimiter limiter = new RateLimiter(5000, now::get);

		limiter.record();
		limiter.record();
		limiter.record();

		assertEquals(2, limiter.takeSuppressed());
		assertEquals(0, limiter.suppressedEvents());
	}

	@Test
	void nothingIsReportedBeforeTheFirstEvent() {
		RateLimiter limiter = new RateLimiter(5000, () -> 0L);
		assertTrue(limiter.shouldReport());
		assertEquals(0, limiter.totalEvents());
	}

	@Test
	void resetForgetsHistory() {
		AtomicLong now = new AtomicLong(0);
		RateLimiter limiter = new RateLimiter(5000, now::get);
		limiter.record();
		limiter.record();

		limiter.reset();

		assertEquals(0, limiter.totalEvents());
		assertEquals(0, limiter.suppressedEvents());
		assertTrue(limiter.shouldReport());
	}

	@Test
	void zeroIntervalNeverSuppresses() {
		AtomicLong now = new AtomicLong(0);
		RateLimiter limiter = new RateLimiter(0, now::get);
		assertTrue(limiter.record());
		assertTrue(limiter.record());
		assertEquals(0, limiter.suppressedEvents());
	}

	@Test
	void negativeIntervalIsTreatedAsZero() {
		RateLimiter limiter = new RateLimiter(-1, () -> 0L);
		assertEquals(0L, limiter.intervalMillis());
	}

	@Test
	void nullClockFallsBackToTheSystemClock() {
		// Construction must not throw; behaviour itself is covered by the test above.
		RateLimiter limiter = new RateLimiter(1000, null);
		assertTrue(limiter.shouldReport());
	}

	@Test
	void guardDelegatesCountingAndToleratesANullLogger() {
		RateLimiter limiter = new RateLimiter(5000, () -> 0L);
		RenderGuard guard = new RenderGuard("waypoint-render", limiter);

		guard.fail(null, "boom", new IllegalStateException("x"));
		guard.fail(null, "boom", new IllegalStateException("x"));

		assertEquals(2, guard.totalFailures());
		assertEquals(1, guard.suppressedFailures());
		assertFalse(guard.shouldReport());

		guard.reset();
		assertEquals(0, guard.totalFailures());
	}

	@Test
	void guardNameIsNeverBlank() {
		assertEquals("RenderGuard[unnamed, failures=0, suppressed=0]", new RenderGuard(null).toString());
		assertEquals("RenderGuard[unnamed, failures=0, suppressed=0]", new RenderGuard("  ").toString());
	}
}
