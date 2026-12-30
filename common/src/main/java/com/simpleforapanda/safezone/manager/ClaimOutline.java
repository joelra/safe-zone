package com.simpleforapanda.safezone.manager;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntBinaryOperator;

/**
 * Loader-independent layout of the claim outlines: glowing beams along the exact edge of a claim,
 * following the ground, with a tall post on each corner. Loaders show each {@link Segment} as a
 * block display that only one player can see.
 */
public final class ClaimOutline {
	/** Ticks between passes that refresh every player. */
	public static final int REFRESH_TICKS = 8;
	/** Ticks between refreshes for players choosing a corner, so the outline follows their aim. */
	public static final int SELECTION_REFRESH_TICKS = 2;
	/** Returned by {@link Terrain#surface} for columns that are not loaded. */
	public static final int NOT_LOADED = Integer.MIN_VALUE;
	/**
	 * How far above the build limit loaders place the displays, which then draw far below themselves.
	 * Clients hide displays whose chunk section is still loading or fading in, except up there.
	 */
	public static final int DISPLAY_HEIGHT_ABOVE_WORLD = 16;
	/** Display view range, in units of 64 blocks: enough to see the lowest ground from anywhere. */
	public static final float DISPLAY_VIEW_RANGE = 16;

	static final double BEAM = 0.1;
	static final double POST = 0.16;
	static final double POST_HEIGHT = 8;
	/** Solid blocks overhead before the outline moves from the surface to the player's level. A roof has fewer. */
	static final int UNDERGROUND_COVER = 5;
	/** How far down the sea or cave floor below a corner is searched for. */
	private static final int MAX_FLOOR_DEPTH = 128;
	/** How far below the top of a tree its ground is searched for. */
	private static final int MAX_TREE_HEIGHT = 48;

	private ClaimOutline() {
	}

	public enum Color {
		SELECTION("yellow", 0xE5E533),
		OWNER("lime", 0x7FCC19),
		TRUSTED("light_blue", 0x6699D8),
		ADMIN("orange", 0xD87F33),
		BLOCKED("red", 0xFF4040),
		CORNER(null, 0xFFD700);

		private final String dye;
		private final int glowRgb;

		Color(String dye, int glowRgb) {
			this.dye = dye;
			this.glowRgb = glowRgb;
		}

		/** The vanilla block that glowing lines are made of, without its namespace. */
		public String lineBlockId() {
			return this.dye == null ? "gold_block" : this.dye + "_concrete";
		}

		/** The vanilla block shown as a ghost block, without its namespace. */
		public String ghostBlockId() {
			return this.dye == null ? "gold_block" : this.dye + "_stained_glass";
		}

		public int glowRgb() {
			return this.glowRgb;
		}

		/** The color for the corners of an area in this color. */
		public Color corner() {
			return this == BLOCKED ? BLOCKED : CORNER;
		}
	}

	/** A rectangle to outline, given by two opposite corner blocks. If one of them moves, it is the other one. */
	public record Area(int fixedX, int fixedZ, int otherX, int otherZ, Color color) {
		int minX() {
			return Math.min(this.fixedX, this.otherX);
		}

		int maxX() {
			return Math.max(this.fixedX, this.otherX);
		}

		int minZ() {
			return Math.min(this.fixedZ, this.otherZ);
		}

		int maxZ() {
			return Math.max(this.fixedZ, this.otherZ);
		}

		private boolean sameBlocks(Area other) {
			return minX() == other.minX() && minZ() == other.minZ() && maxX() == other.maxX() && maxZ() == other.maxZ();
		}
	}

	/** A box to draw: centered on {@code x} and {@code z}, standing on {@code y}. */
	public record Segment(double x, double y, double z, double sizeX, double sizeY, double sizeZ, Color color) {
	}

	/** What the layout needs to know about the world. */
	public interface Terrain {
		/** The first free height above the surface, counting water but not leaves, or {@link #NOT_LOADED}. */
		int surface(int x, int z);

		/** Whether this is part of a tree or giant mushroom, or empty enough to look through to the ground below one. */
		boolean isTreeOrOpen(int x, int y, int z);

		/** Whether this is a full, solid block. Water and leaves are not. */
		boolean isSolid(int x, int y, int z);
	}

	/** Whether there is so much solid ground overhead that the surface is no use as a reference. */
	static boolean isUnderground(Terrain terrain, int x, int feetY, int z) {
		int surface = terrain.surface(x, z);
		int cover = 0;
		for (int y = feetY + 1; y < surface; y++) {
			if (terrain.isSolid(x, y, z) && ++cover >= UNDERGROUND_COVER) {
				return true;
			}
		}
		return false;
	}

	/** The height to draw at on the surface: on top of water, but at the foot of trees. */
	static int surfaceTop(Terrain terrain, int x, int z) {
		int surface = terrain.surface(x, z);
		if (surface == NOT_LOADED) {
			return NOT_LOADED;
		}
		int top = surface;
		while (surface - top < MAX_TREE_HEIGHT && terrain.isTreeOrOpen(x, top - 1, z)) {
			top--;
		}
		return surface - top < MAX_TREE_HEIGHT ? top : surface;
	}

	/** The nearest solid ground at or below this height, such as the sea or cave floor. */
	static int floor(Terrain terrain, int x, int z, int top) {
		if (terrain.surface(x, z) == NOT_LOADED) {
			return top;
		}
		for (int floor = top; top - floor < MAX_FLOOR_DEPTH; floor--) {
			if (terrain.isSolid(x, floor - 1, z)) {
				return floor;
			}
		}
		return top;
	}

	/**
	 * Lays out the given areas. The work depends on {@code maxDistance}, not on the size of an area,
	 * which is unbounded while a player is still choosing the second corner. Where two areas cover
	 * the same blocks, the first one counts.
	 *
	 * @param tops the height of the beams in each column
	 * @param postBottoms the height the corner posts start at, at or below the beams
	 */
	static Set<Segment> layOut(List<Area> areas, int viewerX, int viewerZ, int maxDistance, IntBinaryOperator tops,
		IntBinaryOperator postBottoms) {
		Set<Segment> segments = new LinkedHashSet<>();
		List<Area> drawn = new ArrayList<>();
		for (Area area : areas) {
			if (drawn.stream().anyMatch(area::sameBlocks)) {
				continue;
			}
			drawn.add(area);

			int fromX = (int) Math.max(area.minX(), (long) viewerX - maxDistance);
			int toX = (int) Math.min(area.maxX(), (long) viewerX + maxDistance);
			int fromZ = (int) Math.max(area.minZ(), (long) viewerZ - maxDistance);
			int toZ = (int) Math.min(area.maxZ(), (long) viewerZ + maxDistance);
			for (boolean far : new boolean[] {false, true}) {
				int z = far ? area.maxZ() : area.minZ();
				if (Math.abs((long) z - viewerZ) <= maxDistance) {
					addSide(segments, fromX, toX, z, far ? 1 : 0, true, area.color, tops);
				}
				int x = far ? area.maxX() : area.minX();
				if (Math.abs((long) x - viewerX) <= maxDistance) {
					addSide(segments, fromZ, toZ, x, far ? 1 : 0, false, area.color, tops);
				}
			}

			for (int x : new int[] {area.minX(), area.maxX()}) {
				for (int z : new int[] {area.minZ(), area.maxZ()}) {
					if (x < fromX || x > toX || z < fromZ || z > toZ) {
						continue;
					}
					int top = tops.applyAsInt(x, z);
					if (top != NOT_LOADED) {
						addPost(segments, area, x, z, Math.min(top, postBottoms.applyAsInt(x, z)), top + POST_HEIGHT, area.color.corner());
					}
				}
			}
		}
		return segments;
	}

	/** An area one block wide has the posts of both its edges on the same block. */
	private static void addPost(Set<Segment> segments, Area area, int x, int z, int bottom, double top, Color color) {
		for (int edgeX : area.minX() == area.maxX() ? new int[] {x, x + 1} : new int[] {x == area.minX() ? x : x + 1}) {
			for (int edgeZ : area.minZ() == area.maxZ() ? new int[] {z, z + 1} : new int[] {z == area.minZ() ? z : z + 1}) {
				segments.add(new Segment(edgeX, bottom, edgeZ, POST, top - bottom, POST, color));
			}
		}
	}

	/**
	 * Adds the beams of one side, joining blocks of equal height, with uprights where the ground steps.
	 *
	 * @param line the block row the side runs along, and {@code edge} which edge of it: 0 or 1
	 */
	private static void addSide(Set<Segment> segments, int from, int to, int line, int edge, boolean alongX, Color color,
		IntBinaryOperator tops) {
		int start = from;
		int top = from > to ? NOT_LOADED : height(tops, from, line, alongX);
		for (int block = from + 1; block <= to + 1; block++) {
			int next = block > to ? NOT_LOADED : height(tops, block, line, alongX);
			if (next == top && block <= to) {
				continue;
			}
			if (top != NOT_LOADED) {
				double middle = (start + block) / 2.0;
				double length = block - start + BEAM;
				segments.add(alongX
					? new Segment(middle, top, line + edge, length, BEAM, BEAM, color)
					: new Segment(line + edge, top, middle, BEAM, BEAM, length, color));
				if (next != NOT_LOADED) {
					int bottom = Math.min(top, next);
					double height = Math.abs(top - next) + BEAM;
					segments.add(alongX
						? new Segment(block, bottom, line + edge, BEAM, height, BEAM, color)
						: new Segment(line + edge, bottom, block, BEAM, height, BEAM, color));
				}
			}
			start = block;
			top = next;
		}
	}

	private static int height(IntBinaryOperator tops, int block, int line, boolean alongX) {
		return alongX ? tops.applyAsInt(block, line) : tops.applyAsInt(line, block);
	}
}
