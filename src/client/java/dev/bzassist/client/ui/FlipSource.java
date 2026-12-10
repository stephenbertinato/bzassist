package dev.bzassist.client.ui;

import java.util.List;

/**
 * Where the panel gets its rows. The screen only ever sees this interface, so swapping the stub for
 * the live optimizer is a one-line change at the call site.
 */
public interface FlipSource {
	enum Status {
		LOADING,
		READY,
		EMPTY,
		ERROR
	}

	/**
	 * @param status  which state the panel should draw
	 * @param entries rows when the state is {@link Status#READY}
	 * @param message error text when the state is {@link Status#ERROR}
	 */
	record Snapshot(Status status, List<FlipEntry> entries, String message) {
		public static Snapshot loading() {
			return new Snapshot(Status.LOADING, List.of(), "");
		}

		public static Snapshot empty() {
			return new Snapshot(Status.EMPTY, List.of(), "");
		}

		public static Snapshot error(String message) {
			return new Snapshot(Status.ERROR, List.of(), message);
		}

		public static Snapshot ready(List<FlipEntry> entries) {
			return entries.isEmpty() ? empty() : new Snapshot(Status.READY, List.copyOf(entries), "");
		}
	}

	Snapshot snapshot();
}
