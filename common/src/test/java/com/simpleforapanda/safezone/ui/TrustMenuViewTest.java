package com.simpleforapanda.safezone.ui;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.ui.TrustMenuView.KnownPlayer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrustMenuViewTest {
	private static final UUID OWNER = new UUID(0L, 1L);

	private static ClaimData claim() {
		ClaimData claim = new ClaimData();
		claim.claimId = "test";
		claim.ownerUuid = OWNER.toString();
		claim.ownerName = "Owner";
		return claim;
	}

	private static List<KnownPlayer> players(int count) {
		List<KnownPlayer> players = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			players.add(new KnownPlayer(new UUID(1L, i), "Player%03d".formatted(i), false));
		}
		return players;
	}

	@Test
	void sortsOnlinePlayersFirstAndLeavesOutTheOwnerAndNamelessPlayers() {
		TrustMenuView view = TrustMenuView.create(claim(), List.of(
			new KnownPlayer(OWNER, "Owner", true),
			new KnownPlayer(new UUID(2L, 1L), "anna", false),
			new KnownPlayer(new UUID(2L, 2L), null, false),
			new KnownPlayer(new UUID(2L, 3L), "Zoe", true)), 0);

		assertEquals(18, view.otherHeader());
		assertEquals(2, view.heads().size());
		assertEquals("Zoe", view.heads().get(27).name());
		assertEquals("anna", view.heads().get(28).name());
	}

	@Test
	void showsTrustedPlayersTheServerDoesNotKnow() {
		ClaimData claim = claim();
		UUID stored = new UUID(3L, 1L);
		UUID nameless = new UUID(3L, 2L);
		claim.trusted.add(stored.toString());
		claim.trusted.add(nameless.toString());
		claim.trusted.add("not-a-uuid");
		claim.trustedNames.put(stored.toString(), "Stored");

		TrustMenuView view = TrustMenuView.create(claim, List.of(), 0);

		assertEquals(List.of(nameless.toString(), "Stored"), List.of(view.heads().get(9).name(), view.heads().get(10).name()));
		assertTrue(view.heads().get(9).trusted());
	}

	@Test
	void pagesThroughOtherPlayers() {
		TrustMenuView first = TrustMenuView.create(claim(), players(30), 0);
		assertEquals(2, first.pageCount());
		assertTrue(first.hasNext());
		assertFalse(first.hasPrevious());

		TrustMenuView last = TrustMenuView.create(claim(), players(30), 99);
		assertEquals(1, last.page());
		assertFalse(last.hasNext());
		assertEquals("Player018", last.heads().get(27).name());
		assertEquals(12, last.heads().size());
	}

	@Test
	void keepsRoomForOthersWhenManyAreTrusted() {
		ClaimData claim = claim();
		players(20).forEach(player -> claim.trusted.add(player.id().toString()));

		TrustMenuView view = TrustMenuView.create(claim, players(21), 0);

		assertEquals(27, view.otherHeader());
		assertEquals("Trusted Players (+2 more)", view.trustedLabel().plainText());
		assertEquals("Player020", view.heads().get(36).name());
		assertEquals(19, view.heads().size());
	}
}
