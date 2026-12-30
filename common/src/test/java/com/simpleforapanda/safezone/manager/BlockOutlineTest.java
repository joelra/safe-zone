package com.simpleforapanda.safezone.manager;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockOutlineTest {
	private static List<String> markers(int minX, int maxX, int minZ, int maxZ, int step, int viewerX, int viewerZ) {
		List<String> result = new ArrayList<>();
		BlockOutline.forEachMarker(minX, maxX, minZ, maxZ, step, viewerX, viewerZ,
			(x, z, corner) -> result.add(x + "," + z + (corner ? "*" : "")));
		return result;
	}

	@Test
	void drawsTheWholeOutlineOfANearbyClaim() {
		assertEquals(
			Set.of("0,0", "4,0", "8,0", "0,8", "4,8", "8,8", "0,4", "8,4", "0,0*", "0,8*", "8,0*", "8,8*"),
			new HashSet<>(markers(0, 8, 0, 8, 4, 4, 4)));
	}

	@Test
	void hugeSelectionsOnlyVisitMarkersNearTheViewer() {
		int far = 29_000_000;
		List<String> near = markers(-far, far, -far, far, 4, far, far);

		assertTrue(near.size() < 600, "visited " + near.size());
		assertTrue(near.contains(far + "," + far + "*"));
		for (String marker : near) {
			String[] parts = marker.replace("*", "").split(",");
			assertTrue(far - Integer.parseInt(parts[0]) <= BlockOutline.MAX_VISIBLE_DISTANCE, marker);
			assertTrue(far - Integer.parseInt(parts[1]) <= BlockOutline.MAX_VISIBLE_DISTANCE, marker);
		}
	}

	@Test
	void markersDoNotShiftWhenTheViewerMoves() {
		Set<String> first = new HashSet<>(markers(0, 5000, 0, 10, 4, 2000, 0));
		Set<String> second = new HashSet<>(markers(0, 5000, 0, 10, 4, 2003, 0));
		first.retainAll(second);
		assertTrue(first.size() > 450, "only " + first.size() + " markers stayed in place");
	}

	@Test
	void markersStayPutWhileTheOtherCornerMoves() {
		for (int direction : new int[] {1, -1}) {
			Set<String> smaller = new HashSet<>(markers(0, direction * 40, 0, direction * 40, 4, 0, 0));
			Set<String> larger = new HashSet<>(markers(0, direction * 41, 0, direction * 40, 4, 0, 0));
			int before = smaller.size();
			smaller.removeAll(larger);
			// Only the edge that moved may change: 11 markers and its 2 corners.
			assertTrue(smaller.size() <= 13, "direction " + direction + ": " + smaller.size() + " of " + before + " markers moved");
			assertTrue(larger.contains(direction * 41 + "," + direction * 40 + "*"));
		}
	}

	@Test
	void refreshesBetweenPassesSendChangesOnly() {
		Map<Integer, String> previous = new HashMap<>();
		for (int i = 0; i < 100; i++) {
			previous.put(i, "glass");
		}
		Map<Integer, String> desired = new HashMap<>(previous);
		desired.put(8, "gold");
		desired.remove(7);

		List<Integer> restored = new ArrayList<>();
		List<Integer> shown = new ArrayList<>();
		BlockOutline.sendUpdates(previous, desired, BlockOutline.CHANGES_ONLY, position -> position, false, restored::add,
			(position, state) -> shown.add(position));
		assertEquals(List.of(7), restored);
		assertEquals(List.of(8), shown);
	}

	@Test
	void sendsOnlyChangesAndResendsEverythingWithinOneCycle() {
		Map<Integer, String> previous = new HashMap<>();
		for (int i = 0; i < 100; i++) {
			previous.put(i, "glass");
		}
		Map<Integer, String> desired = new HashMap<>(previous);
		desired.remove(7);
		desired.put(8, "gold");
		desired.put(200, "glass");

		List<Integer> restored = new ArrayList<>();
		Set<Integer> shown = new HashSet<>();
		BlockOutline.sendUpdates(previous, desired, 1, position -> position, false, restored::add, (position, state) -> shown.add(position));
		assertEquals(List.of(7), restored);
		assertTrue(shown.contains(8) && shown.contains(200));
		assertTrue(shown.size() < 25, "sent " + shown.size());

		Set<Integer> cycle = new HashSet<>();
		int sent = 0;
		for (int pass = 0; pass < BlockOutline.RESEND_PASSES; pass++) {
			int before = cycle.size();
			BlockOutline.sendUpdates(desired, desired, pass, position -> position, false, restored::add, (position, state) -> cycle.add(position));
			sent += cycle.size() - before;
		}
		assertEquals(desired.keySet(), cycle);
		assertEquals(desired.size(), sent);
	}

	@Test
	void resendAllSendsEveryMarker() {
		Map<Integer, String> outline = Map.of(1, "glass", 2, "glass", 3, "gold");
		Set<Integer> shown = new HashSet<>();
		BlockOutline.sendUpdates(outline, outline, 0, position -> position, true, position -> { }, (position, state) -> shown.add(position));
		assertEquals(outline.keySet(), shown);
	}

	@Test
	void resendsAreSpreadEvenlyAlongBothAxes() {
		int[] alongX = new int[BlockOutline.RESEND_PASSES];
		int[] alongZ = new int[BlockOutline.RESEND_PASSES];
		for (int block = -400; block < 400; block++) {
			alongX[Math.floorMod(BlockOutline.resendGroup(block, 7), BlockOutline.RESEND_PASSES)]++;
			alongZ[Math.floorMod(BlockOutline.resendGroup(7, block), BlockOutline.RESEND_PASSES)]++;
		}
		for (int pass = 0; pass < BlockOutline.RESEND_PASSES; pass++) {
			assertEquals(160, alongX[pass]);
			assertEquals(160, alongZ[pass]);
		}
	}
}
