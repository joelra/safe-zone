package com.simpleforapanda.safezone.manager;

import com.simpleforapanda.safezone.manager.ClaimOutline.Area;
import com.simpleforapanda.safezone.manager.ClaimOutline.Segment;
import com.simpleforapanda.safezone.manager.ClaimOutline.Terrain;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntBinaryOperator;

/**
 * The outline one player currently sees, in one world. Unchanged segments are left alone, so an
 * outline that does not move costs no network traffic.
 *
 * @param <D> what the loader uses to refer to a display it has shown
 */
public final class ShownOutline<D> {
	/** Moves up to this high, such as jumps and stairs, do not shift the outline underground. */
	private static final int UNDERGROUND_STEP = 2;
	private static final int POST_STEP = 4;

	public interface Displays<D> {
		D show(Segment segment);

		void hide(D display);

		/** Whether the display still exists; if not, it is shown again. */
		default boolean exists(D display) {
			return true;
		}
	}

	private final Displays<D> displays;
	private final Map<Segment, D> shown = new HashMap<>();
	private int undergroundTop = ClaimOutline.NOT_LOADED;

	public ShownOutline(Displays<D> displays) {
		this.displays = displays;
	}

	/** Replaces what the player sees with these areas, drawn up to {@code maxDistance} blocks from them. */
	public void update(List<Area> areas, int feetX, int feetY, int feetZ, int maxDistance, Terrain terrain) {
		Set<Segment> desired = areas.isEmpty()
			? Set.of()
			: layOut(areas, feetX, feetY, feetZ, maxDistance, terrain);

		// New ones first, so there is no gap when a beam is replaced by a longer one.
		Map<Segment, D> previous = new HashMap<>(this.shown);
		this.shown.clear();
		for (Segment segment : desired) {
			D display = previous.get(segment);
			if (display != null && this.displays.exists(display)) {
				previous.remove(segment);
			} else {
				display = this.displays.show(segment);
			}
			this.shown.put(segment, display);
		}
		previous.values().forEach(this.displays::hide);
	}

	public void clear() {
		this.shown.values().forEach(this.displays::hide);
		this.shown.clear();
	}

	public boolean isEmpty() {
		return this.shown.isEmpty();
	}

	public Set<Segment> segments() {
		return Set.copyOf(this.shown.keySet());
	}

	/**
	 * The outline is on the surface wherever the player is, so it stays put when they dive or walk
	 * under trees. Only deep underground is it level with their feet instead. The corner posts reach
	 * down to the sea or cave floor, and to a player below the surface, so the outline does not float.
	 */
	private Set<Segment> layOut(List<Area> areas, int feetX, int feetY, int feetZ, int maxDistance, Terrain terrain) {
		if (ClaimOutline.isUnderground(terrain, feetX, feetY, feetZ)) {
			if (this.undergroundTop == ClaimOutline.NOT_LOADED || Math.abs(feetY - this.undergroundTop) > UNDERGROUND_STEP) {
				this.undergroundTop = feetY;
			}
			int top = this.undergroundTop;
			return ClaimOutline.layOut(areas, feetX, feetZ, maxDistance, (x, z) -> top,
				(x, z) -> ClaimOutline.floor(terrain, x, z, top));
		}

		this.undergroundTop = ClaimOutline.NOT_LOADED;
		IntBinaryOperator tops = (x, z) -> ClaimOutline.surfaceTop(terrain, x, z);
		// Rounded down, so the posts do not change with every step.
		int reach = feetY < tops.applyAsInt(feetX, feetZ) ? Math.floorDiv(feetY, POST_STEP) * POST_STEP : Integer.MAX_VALUE;
		return ClaimOutline.layOut(areas, feetX, feetZ, maxDistance, tops,
			(x, z) -> Math.min(reach, ClaimOutline.floor(terrain, x, z, tops.applyAsInt(x, z))));
	}
}
