package com.simpleforapanda.safezone.manager;

import com.simpleforapanda.safezone.manager.ClaimOutline.Area;
import com.simpleforapanda.safezone.manager.ClaimOutline.Color;
import com.simpleforapanda.safezone.manager.ClaimOutline.Segment;
import com.simpleforapanda.safezone.manager.ClaimOutline.Terrain;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClaimOutlineTest {
	private static final int GROUND = 64;

	/** Columns of letters above the ground, bottom first: S solid, W water, T tree, L leaves, space open. */
	private static final class World implements Terrain {
		private final Map<String, String> columns = new HashMap<>();

		private World column(int x, int z, String blocks) {
			this.columns.put(x + "," + z, blocks);
			return this;
		}

		private char at(int x, int y, int z) {
			String column = this.columns.getOrDefault(x + "," + z, "");
			return y < GROUND ? 'S' : y - GROUND < column.length() ? column.charAt(y - GROUND) : ' ';
		}

		@Override
		public int surface(int x, int z) {
			int y = GROUND + this.columns.getOrDefault(x + "," + z, "").length();
			while ("L ".indexOf(at(x, y - 1, z)) >= 0) {
				y--;
			}
			return y;
		}

		@Override
		public boolean isTreeOrOpen(int x, int y, int z) {
			return "TL ".indexOf(at(x, y, z)) >= 0;
		}

		@Override
		public boolean isSolid(int x, int y, int z) {
			return "ST".indexOf(at(x, y, z)) >= 0;
		}
	}

	private static Set<Segment> layOut(World world, int distance, Area... areas) {
		return ClaimOutline.layOut(List.of(areas), 0, 0, distance, (x, z) -> ClaimOutline.surfaceTop(world, x, z),
			(x, z) -> ClaimOutline.floor(world, x, z, ClaimOutline.surfaceTop(world, x, z)));
	}

	private static Set<Segment> show(ShownOutline<Segment> outline, World world, int feetY) {
		outline.update(List.of(new Area(-2, -2, 2, 2, Color.OWNER)), 0, feetY, 0, 64, world);
		return outline.segments();
	}

	private static ShownOutline<Segment> outline(Set<Segment> visible) {
		return new ShownOutline<>(new ShownOutline.Displays<>() {
			@Override
			public Segment show(Segment segment) {
				assertTrue(visible.add(segment), "shown twice: " + segment);
				return segment;
			}

			@Override
			public void hide(Segment segment) {
				assertTrue(visible.remove(segment), "was not shown: " + segment);
			}
		});
	}

	@Test
	void flatClaimsHaveFourBeamsOnTheirExactEdgeAndFourPosts() {
		Set<Segment> segments = layOut(new World(), 64, new Area(8, 6, 0, 2, Color.OWNER));
		assertEquals(Set.of("4.5,2.0", "4.5,7.0", "0.0,4.5", "9.0,4.5"), segments.stream()
			.filter(segment -> segment.color() == Color.OWNER).map(segment -> segment.x() + "," + segment.z()).collect(Collectors.toSet()));
		assertEquals(Set.of("0.0,2.0", "9.0,2.0", "0.0,7.0", "9.0,7.0"), segments.stream()
			.filter(segment -> segment.color() == Color.CORNER).map(segment -> segment.x() + "," + segment.z()).collect(Collectors.toSet()));
		assertEquals(8, segments.size());
	}

	@Test
	void beamsFollowStepsInTheGround() {
		World hill = new World().column(3, 0, "SSS").column(4, 0, "SSS");
		Set<Segment> segments = layOut(hill, 64, new Area(0, 0, 8, 8, Color.OWNER));
		// Before, on top of, and after the step, plus an upright on each side of it.
		assertTrue(segments.contains(new Segment(4, GROUND + 3, 0, 2 + ClaimOutline.BEAM, ClaimOutline.BEAM, ClaimOutline.BEAM, Color.OWNER)));
		assertTrue(segments.contains(new Segment(3, GROUND, 0, ClaimOutline.BEAM, 3 + ClaimOutline.BEAM, ClaimOutline.BEAM, Color.OWNER)));
		assertTrue(segments.contains(new Segment(5, GROUND, 0, ClaimOutline.BEAM, 3 + ClaimOutline.BEAM, ClaimOutline.BEAM, Color.OWNER)));
		assertEquals(8 + 4, segments.size());
	}

	@Test
	void hugeSelectionsOnlyCoverTheGroundNearTheViewer() {
		int[] columns = {0};
		int far = 29_000_000;
		ClaimOutline.layOut(List.of(new Area(0, 0, far, -far, Color.SELECTION)), 0, 0, 100, (x, z) -> {
			columns[0]++;
			assertTrue(Math.abs(x) <= 100 && Math.abs(z) <= 100, x + "," + z);
			return GROUND;
		}, (x, z) -> GROUND);
		assertTrue(columns[0] > 200 && columns[0] < 210, "visited " + columns[0]);
	}

	@Test
	void unloadedGroundIsLeftOut() {
		Set<Segment> segments = ClaimOutline.layOut(List.of(new Area(0, 0, 9, 9, Color.OWNER)), 0, 0, 64,
			(x, z) -> x < 5 ? GROUND : ClaimOutline.NOT_LOADED, (x, z) -> GROUND);
		assertEquals(3 + 2, segments.size());
		assertTrue(segments.stream().allMatch(segment -> segment.y() == GROUND && segment.x() <= 5));
	}

	@Test
	void theFirstColorOfAnAreaWins() {
		Set<Segment> segments = layOut(new World(), 64, new Area(0, 0, 4, 4, Color.BLOCKED), new Area(4, 4, 0, 0, Color.OWNER));
		assertEquals(8, segments.size());
		assertTrue(segments.stream().allMatch(segment -> segment.color() == Color.BLOCKED));
	}

	@Test
	void treesStandOnTheOutline() {
		World world = new World().column(1, 0, "TTTTLL").column(2, 0, "  TLL").column(3, 0, "WWTT").column(4, 0, "SSS");
		assertEquals(GROUND, ClaimOutline.surfaceTop(world, 1, 0));
		assertEquals(GROUND, ClaimOutline.surfaceTop(world, 2, 0));
		assertEquals(GROUND + 2, ClaimOutline.surfaceTop(world, 3, 0));
		assertEquals(GROUND + 3, ClaimOutline.surfaceTop(world, 4, 0));
	}

	@Test
	void theOutlineStaysPutUnderWaterTreesAndRoofs() {
		ShownOutline<Segment> outline = outline(new HashSet<>());
		Set<Segment> open = show(outline, new World(), GROUND);
		assertEquals(open, show(outline, new World(), GROUND + 100));
		assertEquals(beams(open), beams(show(outline, new World().column(0, 0, "WWWWWWWWWW"), GROUND)));
		assertEquals(open, show(outline, new World().column(0, 0, "   LLLLLLLLL"), GROUND));
		assertEquals(open, show(outline, new World().column(0, 0, "   S   S"), GROUND));
		assertEquals(beams(open), beams(show(outline, new World(), GROUND - 4)));
	}

	@Test
	void deepUndergroundItIsLevelWithThePlayer() {
		ShownOutline<Segment> outline = outline(new HashSet<>());
		Set<Segment> cave = show(outline, new World(), 20);
		assertTrue(beams(cave).stream().allMatch(segment -> segment.y() == 20));
		assertEquals(Set.of("20.0-28.0"), posts(cave)); // Not through the floor.
		assertEquals(cave, show(outline, new World(), 21), "a jump moved the outline");
		assertTrue(beams(show(outline, new World(), 30)).stream().allMatch(segment -> segment.y() == 30));
		assertTrue(show(outline, new World(), GROUND).stream().allMatch(segment -> segment.y() == GROUND));
	}

	@Test
	void postsReachTheFloorUnderWaterAndThePlayerBelowGround() {
		ShownOutline<Segment> outline = outline(new HashSet<>());
		assertEquals(Set.of("64.0-72.0"), posts(show(outline, new World(), GROUND)));

		World sea = new World();
		for (int x : new int[] {-2, 2}) {
			for (int z : new int[] {-2, 2}) {
				sea.column(x, z, "SWWWWWWWWW");
			}
		}
		assertEquals(Set.of("65.0-82.0"), posts(show(outline, sea, GROUND + 20)));

		// In a cellar, down to the player, in steps so that walking around does not change them.
		assertEquals(Set.of("60.0-72.0"), posts(show(outline, new World(), GROUND - 2)));
		assertEquals(Set.of("60.0-72.0"), posts(show(outline, new World(), GROUND - 4)));
	}

	@Test
	void postsReachTheCaveFloor() {
		World hall = new World();
		for (int x : new int[] {-2, 2}) {
			for (int z : new int[] {-2, 2}) {
				hall.column(x, z, "S" + " ".repeat(20) + "SSSSSSSS");
			}
		}
		hall.column(0, 0, "S" + " ".repeat(20) + "SSSSSSSS");
		assertEquals(Set.of("65.0-73.0"), posts(show(outline(new HashSet<>()), hall, GROUND + 1)));
		assertEquals(Set.of("65.0-88.0"), posts(show(outline(new HashSet<>()), hall, GROUND + 16)));
	}

	private static Set<Segment> beams(Set<Segment> segments) {
		return segments.stream().filter(segment -> segment.color() != Color.CORNER).collect(Collectors.toSet());
	}

	/** The bottom and top of the corner posts. */
	private static Set<String> posts(Set<Segment> segments) {
		return segments.stream().filter(segment -> segment.color() == Color.CORNER)
			.map(segment -> segment.y() + "-" + (segment.y() + segment.sizeY())).collect(Collectors.toSet());
	}

	@Test
	void onlyChangesAreSentAndClearRemovesEverything() {
		Set<Segment> visible = new HashSet<>();
		ShownOutline<Segment> outline = outline(visible);
		show(outline, new World(), GROUND);
		assertFalse(visible.isEmpty());
		show(outline, new World(), GROUND); // Showing any segment again would fail in outline().
		assertEquals(outline.segments(), visible);
		show(outline, new World().column(0, 2, "S"), GROUND);
		assertEquals(outline.segments(), visible);
		outline.clear();
		assertTrue(visible.isEmpty() && outline.isEmpty());
	}
}
