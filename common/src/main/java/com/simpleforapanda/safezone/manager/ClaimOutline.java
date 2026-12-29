package com.simpleforapanda.safezone.manager;

import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/** Loader-independent layout and update rules for the client-side claim outlines. */
public final class ClaimOutline {
	/** Markers further away than this are skipped: it is the largest vanilla view distance (32 chunks). */
	public static final int MAX_VISIBLE_DISTANCE = 512;
	/**
	 * Unchanged markers are resent once every this many passes. Clients drop them when a chunk
	 * reloads or the real block updates, and the server is not told.
	 */
	public static final int RESEND_PASSES = 5;
	/** Ticks between passes that refresh every player. */
	public static final int REFRESH_TICKS = 8;
	/** Ticks between refreshes for players choosing a corner, so the outline follows their aim. */
	public static final int SELECTION_REFRESH_TICKS = 2;
	/** Pass number for refreshes between the regular passes: sends changes only. */
	public static final long CHANGES_ONLY = -1;

	private ClaimOutline() {
	}

	@FunctionalInterface
	public interface MarkerConsumer {
		void accept(int x, int z, boolean corner);
	}

	/**
	 * Visits the outline markers of a rectangle that are near the viewer, corners last. The work
	 * depends on the visible distance, not on the size of the rectangle, which is unbounded while
	 * a player is still choosing the second corner.
	 *
	 * <p>Markers are spaced from the fixed corner, so they stay in place while the other one moves.
	 */
	public static void forEachMarker(int fixedX, int otherX, int fixedZ, int otherZ, int maxStep, int viewerX, int viewerZ,
		MarkerConsumer consumer) {
		int minX = Math.min(fixedX, otherX);
		int maxX = Math.max(fixedX, otherX);
		int minZ = Math.min(fixedZ, otherZ);
		int maxZ = Math.max(fixedZ, otherZ);
		// Scale the step so small claims show intermediate markers between corners
		int xStep = Math.max(1, Math.min(maxStep, (maxX - minX) / 2));
		int zStep = Math.max(1, Math.min(maxStep, (maxZ - minZ) / 2));
		int startX = fixedX == minX ? minX : minX + (maxX - minX) % xStep;
		int startZ = fixedZ == minZ ? minZ : minZ + (maxZ - minZ) % zStep;
		boolean minXVisible = isVisible(minX, viewerX);
		boolean maxXVisible = isVisible(maxX, viewerX);
		boolean minZVisible = isVisible(minZ, viewerZ);
		boolean maxZVisible = isVisible(maxZ, viewerZ);

		int lastX = Math.min(maxX, viewerX + MAX_VISIBLE_DISTANCE);
		for (int x = firstVisible(startX, xStep, viewerX); x <= lastX; x += xStep) {
			if (minZVisible) {
				consumer.accept(x, minZ, false);
			}
			if (maxZVisible) {
				consumer.accept(x, maxZ, false);
			}
		}
		int lastZ = Math.min(maxZ, viewerZ + MAX_VISIBLE_DISTANCE);
		for (int z = firstVisible(startZ, zStep, viewerZ); z <= lastZ; z += zStep) {
			if (minXVisible) {
				consumer.accept(minX, z, false);
			}
			if (maxXVisible) {
				consumer.accept(maxX, z, false);
			}
		}

		if (minXVisible && minZVisible) {
			consumer.accept(minX, minZ, true);
		}
		if (minXVisible && maxZVisible) {
			consumer.accept(minX, maxZ, true);
		}
		if (maxXVisible && minZVisible) {
			consumer.accept(maxX, minZ, true);
		}
		if (maxXVisible && maxZVisible) {
			consumer.accept(maxX, maxZ, true);
		}
	}

	/**
	 * Sends the difference between two outlines, plus a rotating share of the unchanged markers.
	 *
	 * @param pass a counter that advances by one per regular pass, or {@link #CHANGES_ONLY}
	 * @param resendGroup see {@link #resendGroup(int, int)}
	 * @param resendAll whether to send every marker now, for example after the player touched a block
	 */
	public static <P, S> void sendUpdates(Map<P, S> previous, Map<P, S> desired, long pass, ToIntFunction<P> resendGroup,
		boolean resendAll, Consumer<P> restore, BiConsumer<P, S> show) {
		for (P position : previous.keySet()) {
			if (!desired.containsKey(position)) {
				restore.accept(position);
			}
		}

		int share = pass == CHANGES_ONLY ? -1 : (int) Math.floorMod(pass, (long) RESEND_PASSES);
		for (Map.Entry<P, S> marker : desired.entrySet()) {
			P position = marker.getKey();
			if (resendAll
				|| !marker.getValue().equals(previous.get(position))
				|| Math.floorMod(resendGroup.applyAsInt(position), RESEND_PASSES) == share) {
				show.accept(position, marker.getValue());
			}
		}
	}

	/**
	 * Decides which pass resends a marker. Markers in one chunk go together so they can share a
	 * packet, and neighboring chunks along either axis take turns so each pass sends a similar amount.
	 */
	public static int resendGroup(int x, int z) {
		return (x >> 4) + 2 * (z >> 4);
	}

	private static boolean isVisible(int coordinate, int viewer) {
		return Math.abs((long) coordinate - viewer) <= MAX_VISIBLE_DISTANCE;
	}

	/** The first marker at or after the visible edge that is still aligned to the outline's step. */
	private static int firstVisible(int min, int step, int viewer) {
		int edge = viewer - MAX_VISIBLE_DISTANCE;
		return edge <= min ? min : min + Math.ceilDiv(edge - min, step) * step;
	}
}
