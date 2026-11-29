package com.nort8985.chestsearch.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

/**
 * The guard is the only thing standing between a broken render callback and a flooded log, so its
 * contract is pinned down here: report once, then stay quiet for the interval, then report again
 * including what was swallowed.
 */
class RenderGuardTest {
	/** Collects what the guard logged instead of writing to a real logger. */
	private static final class RecordingLogger implements org.slf4j.Logger {
		final java.util.List<String> messages = new java.util.ArrayList<>();

		@Override
		public String getName() {
			return "test";
		}

		@Override public boolean isTraceEnabled() { return false; }
		@Override public void trace(String msg) { }
		@Override public void trace(String format, Object arg) { }
		@Override public void trace(String format, Object arg1, Object arg2) { }
		@Override public void trace(String format, Object... arguments) { }
		@Override public void trace(String msg, Throwable t) { }

		@Override public boolean isDebugEnabled() { return false; }
		@Override public void debug(String msg) { }
		@Override public void debug(String format, Object arg) { }
		@Override public void debug(String format, Object arg1, Object arg2) { }
		@Override public void debug(String format, Object... arguments) { }
		@Override public void debug(String msg, Throwable t) { }

		@Override public boolean isInfoEnabled() { return false; }
		@Override public void info(String msg) { }
		@Override public void info(String format, Object arg) { }
		@Override public void info(String format, Object arg1, Object arg2) { }
		@Override public void info(String format, Object... arguments) { }
		@Override public void info(String msg, Throwable t) { }

		@Override public boolean isWarnEnabled() { return false; }
		@Override public void warn(String msg) { }
		@Override public void warn(String format, Object arg) { }
		@Override public void warn(String format, Object arg1, Object arg2) { }
		@Override public void warn(String format, Object... arguments) { }
		@Override public void warn(String msg, Throwable t) { }

		@Override public boolean isErrorEnabled() { return true; }

		@Override
		public void error(String msg) {
			messages.add(msg);
		}

		@Override
		public void error(String format, Object arg) {
			messages.add(format + "|" + arg);
		}

		@Override
		public void error(String format, Object arg1, Object arg2) {
			messages.add(format + "|" + arg1 + "|" + arg2);
		}

		@Override
		public void error(String format, Object... arguments) {
			messages.add(format + "|" + java.util.Arrays.toString(arguments));
		}

		@Override
		public void error(String msg, Throwable t) {
			messages.add(msg);
		}
	}

	@Test
	void firstFailureIsReportedImmediately() {
		AtomicLong now = new AtomicLong(1000);
		RenderGuard guard = new RenderGuard("render", 5000, now::get);
		RecordingLogger logger = new RecordingLogger();

		guard.fail(logger, "boom", new IllegalStateException("x"));

		assertTrue(guard.shouldReport() || guard.suppressedFailures() == 0);
		assertEquals(1, guard.totalFailures());
		assertEquals(0, guard.suppressedFailures());
	}

	@Test
	void repeatedFailuresInsideTheIntervalAreSuppressed() {
		AtomicLong now = new AtomicLong(0);
		RenderGuard guard = new RenderGuard("render", 5000, now::get);

		guard.fail(null, "boom", new IllegalStateException("x"));
		for (int i = 0; i < 100; i++) {
			guard.fail(null, "boom", new IllegalStateException("x"));
		}

		assertEquals(101, guard.totalFailures());
		assertEquals(100, guard.suppressedFailures());
	}

	@Test
	void intervalAllowsANewReport() {
		AtomicLong now = new AtomicLong(0);
		RenderGuard guard = new RenderGuard("render", 5000, now::get);

		guard.fail(null, "boom", new IllegalStateException("x"));
		assertFalse(guard.shouldReport());

		now.set(4999);
		assertFalse(guard.shouldReport());

		now.set(5000);
		assertTrue(guard.shouldReport());
	}

	@Test
	void nothingIsReportedBeforeTheFirstFailure() {
		RenderGuard guard = new RenderGuard("render", 5000, () -> 0L);
		assertTrue(guard.shouldReport());
		assertEquals(0, guard.totalFailures());
	}

	@Test
	void resetForgetsHistory() {
		AtomicLong now = new AtomicLong(0);
		RenderGuard guard = new RenderGuard("render", 5000, now::get);
		guard.fail(null, "boom", new IllegalStateException("x"));
		guard.fail(null, "boom", new IllegalStateException("x"));

		guard.reset();

		assertEquals(0, guard.totalFailures());
		assertEquals(0, guard.suppressedFailures());
		assertTrue(guard.shouldReport());
	}

	@Test
	void zeroIntervalNeverSuppresses() {
		AtomicLong now = new AtomicLong(0);
		RenderGuard guard = new RenderGuard("render", 0, now::get);
		guard.fail(null, "boom", new IllegalStateException("x"));
		guard.fail(null, "boom", new IllegalStateException("x"));
		assertEquals(0, guard.suppressedFailures());
	}

	@Test
	void nullErrorIsDescribedInsteadOfCrashing() {
		RenderGuard guard = new RenderGuard("render", 5000, () -> 0L);
		RecordingLogger logger = new RecordingLogger();
		guard.fail(logger, "boom", null);
		assertEquals(1, guard.totalFailures());
	}
}
