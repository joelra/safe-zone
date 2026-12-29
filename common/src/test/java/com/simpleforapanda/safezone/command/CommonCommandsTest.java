package com.simpleforapanda.safezone.command;

import com.simpleforapanda.safezone.command.CommonAdminCommands.Target;
import com.simpleforapanda.safezone.data.AdminNotification;
import com.simpleforapanda.safezone.data.ClaimCoordinates;
import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.data.OpsSettings;
import com.simpleforapanda.safezone.manager.CommonAuditService;
import com.simpleforapanda.safezone.manager.CommonClaimService;
import com.simpleforapanda.safezone.manager.CommonNotificationService;
import com.simpleforapanda.safezone.manager.PersistentStateHelper;
import com.simpleforapanda.safezone.manager.TestPathLayout;
import com.simpleforapanda.safezone.port.CommandActor;
import com.simpleforapanda.safezone.port.CommandRuntimePort;
import com.simpleforapanda.safezone.text.ChatLine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommonCommandsTest {
	@TempDir
	Path directory;

	private Runtime runtime;
	private CommonPlayerCommands player;
	private CommonAdminCommands admin;
	private final Actor owner = new Actor("Owner", UUID.randomUUID(), false);
	private final Actor stranger = new Actor("Stranger", UUID.randomUUID(), false);
	private final Actor op = new Actor("Op", UUID.randomUUID(), true);
	private final Actor console = new Actor("Server", null, true);
	private ClaimData claim;

	@BeforeEach
	void setUp() {
		this.runtime = new Runtime(this.directory);
		this.player = new CommonPlayerCommands(this.runtime);
		this.admin = new CommonAdminCommands(this.runtime);
		this.claim = claim(this.owner, 0);
	}

	private ClaimData claim(Actor actor, int x) {
		var result = this.runtime.claims.createClaim(true, actor.id, actor.name, new ClaimCoordinates(x, 64, 0), new ClaimCoordinates(x + 8, 64, 8));
		assertTrue(result.created());
		return result.claim();
	}

	private static Target target(Actor actor) {
		return new Target(actor.id, actor.name);
	}

	private List<String> noticesFor(Actor actor) {
		return this.runtime.notifications.consumePendingNotifications(actor.id.toString()).stream()
			.map((AdminNotification notification) -> notification.message).toList();
	}

	private String auditLog() throws IOException {
		return Files.readString(new TestPathLayout(this.directory).auditLogFile());
	}

	@Test
	void removingYourClaimTakesTwoRuns() throws IOException {
		assertFalse(this.player.remove(this.owner, this.claim.claimId));
		assertEquals(1, this.runtime.claims.countClaims());
		assertTrue(this.player.remove(this.owner, this.claim.claimId));
		assertEquals(0, this.runtime.claims.countClaims());
		assertTrue(this.runtime.clearedWands.contains(this.owner.id));
		assertTrue(auditLog().contains("REMOVE"));
	}

	@Test
	void onlyTheOwnerCanRemoveWithClaim() {
		for (Actor actor : List.of(this.stranger, this.op)) {
			assertFalse(this.player.remove(actor, this.claim.claimId));
			assertFalse(this.player.remove(actor, this.claim.claimId));
		}
		assertEquals(1, this.runtime.claims.countClaims());
	}

	@Test
	void confirmingAnotherClaimDoesNotRemoveIt() {
		ClaimData other = claim(this.owner, 100);
		assertFalse(this.player.remove(this.owner, this.claim.claimId));
		assertFalse(this.player.remove(this.owner, other.claimId));
		assertEquals(2, this.runtime.claims.countClaims());
	}

	@Test
	void trustMenuUsesTheClaimYouStandInWhenNoneIsNamed() {
		assertFalse(this.player.trustMenu(this.owner, null));
		this.owner.position = new ClaimCoordinates(4, 70, 4);
		assertTrue(this.player.trustMenu(this.owner, null));
		assertEquals(this.claim.claimId, this.owner.openedMenu);

		this.stranger.position = this.owner.position;
		assertFalse(this.player.trustMenu(this.stranger, null));
		assertTrue(this.player.trustMenu(this.op, this.claim.claimId));
	}

	@Test
	void visitorsSeeOnlyHowManyAreTrusted() {
		this.runtime.claims.setPlayerTrusted(this.claim.claimId, UUID.randomUUID(), "Secret", true);
		this.stranger.position = new ClaimCoordinates(4, 70, 4);
		assertTrue(this.player.here(this.stranger));
		assertFalse(this.stranger.heard("Secret"));
		assertFalse(this.stranger.heard(this.claim.ownerUuid));
		assertFalse(this.player.info(this.stranger, this.claim.claimId));

		assertTrue(this.player.info(this.owner, this.claim.claimId));
		assertTrue(this.owner.heard("Secret"));
		assertTrue(this.admin.info(this.op, this.claim.claimId));
		assertTrue(this.op.heard(this.claim.ownerUuid));
	}

	@Test
	void ownersAndAdminsCanNameClaims() throws IOException {
		assertFalse(this.player.setName(this.stranger, this.claim.claimId, "Mine"));
		assertTrue(this.player.setName(this.owner, this.claim.claimId, "  Sky   §cBase\n "));
		assertEquals("Sky cBase", this.claim.name);
		assertTrue(auditLog().contains("RENAME"));

		assertTrue(this.player.list(this.owner, 1));
		assertTrue(this.owner.heard("Sky cBase (" + this.claim.claimId + ")"));

		var reloaded = new CommonClaimService(new TestPathLayout(this.directory), PersistentStateHelper.JsonOutput.PRETTY, message -> { }, "Test");
		reloaded.load(new GameplayConfig(), new OpsSettings());
		assertEquals("Sky cBase", reloaded.getClaim(this.claim.claimId).orElseThrow().name);

		assertTrue(this.admin.setName(this.console, this.claim.claimId, "Clear"));
		assertEquals(this.claim.claimId, this.claim.displayName());
		assertFalse(this.admin.setName(this.console, "missing", "Name"));
	}

	@Test
	void ownersCanNameTheClaimTheyStandIn() {
		assertFalse(this.player.rename(this.owner, "Home"));
		for (Actor actor : List.of(this.owner, this.stranger, this.op)) {
			actor.position = new ClaimCoordinates(4, 70, 4);
		}
		assertTrue(this.player.rename(this.owner, "Sky Base"));
		assertEquals("Sky Base", this.claim.name);
		assertFalse(this.player.rename(this.stranger, "Mine"));
		assertFalse(this.player.rename(this.op, "Mine"));
		assertFalse(this.player.rename(this.console, "Mine"));
		assertFalse(this.player.setName(this.owner, "missing", "Mine"));
		assertEquals("Sky Base", this.claim.name);
		assertTrue(this.player.rename(this.owner, "clear"));
		assertEquals(this.claim.claimId, this.claim.displayName());
	}

	@Test
	void claimNamesHaveALimitedLength() {
		assertTrue(this.player.setName(this.owner, this.claim.claimId, "x".repeat(32)));
		for (String name : List.of("x".repeat(33), "   ", "§")) {
			assertFalse(this.player.setName(this.owner, this.claim.claimId, name));
		}
		assertEquals("x".repeat(32), this.claim.name);
	}

	@Test
	void suggestionsFollowAccess() {
		List<String> ids = List.of(this.claim.claimId);
		assertEquals(ids, this.player.ownedClaimIds(this.owner));
		assertEquals(List.of(), this.player.ownedClaimIds(this.op));
		assertEquals(ids, this.player.manageableClaimIds(this.op));
		this.runtime.claims.setPlayerTrusted(this.claim.claimId, this.stranger.id, "Stranger", true);
		assertEquals(ids, this.player.visibleClaimIds(this.stranger));
		assertEquals(List.of(), this.player.manageableClaimIds(this.stranger));
	}

	@Test
	void listsArePagedByEight() {
		for (int i = 1; i <= 8; i++) {
			claim(this.owner, i * 100);
		}
		assertTrue(this.admin.list(this.op, 1));
		assertEquals(8, this.op.lines.stream().filter(line -> line.contains("center")).count());
		assertTrue(this.op.heard("Page 1/2"));
		this.op.lines.clear();
		assertTrue(this.admin.listOwnedBy(this.op, target(this.owner), 99));
		assertEquals(1, this.op.lines.stream().filter(line -> line.contains("center")).count());
	}

	@Test
	void consoleCannotUsePlayerOnlyCommands() {
		assertFalse(this.player.status(this.console));
		assertFalse(this.player.show(this.console));
		assertFalse(this.admin.here(this.console));
		assertFalse(this.admin.teleport(this.console, this.claim.claimId));
		assertFalse(this.admin.toggleInspect(this.console));
		assertFalse(this.admin.giveWand(this.console, null));
		assertTrue(this.admin.giveWand(this.console, this.stranger));
		assertTrue(this.stranger.gotWand);
		assertTrue(this.stranger.heard("claim wand"));
	}

	@Test
	void removeAllNeedsConfirmAndTellsTheOwner() {
		claim(this.owner, 100);
		assertFalse(this.admin.removeAll(this.console, target(this.owner), false));
		assertEquals(2, this.runtime.claims.countClaims());
		assertTrue(this.admin.removeAll(this.console, target(this.owner), true));
		assertEquals(0, this.runtime.claims.countClaims());
		assertEquals(2, noticesFor(this.owner).size());
		assertFalse(this.admin.removeAll(this.console, target(this.owner), true));
	}

	@Test
	void transferTellsBothPlayers() throws IOException {
		assertFalse(this.admin.transfer(this.op, this.claim.claimId, target(this.owner)));
		assertTrue(this.admin.transfer(this.op, this.claim.claimId, target(this.stranger)));
		assertTrue(this.runtime.claims.getClaim(this.claim.claimId).orElseThrow().owns(this.stranger.id));
		assertEquals(1, noticesFor(this.owner).size());
		assertEquals(1, noticesFor(this.stranger).size());
		assertTrue(this.runtime.clearedWands.contains(this.owner.id));
		assertTrue(auditLog().contains("old=Owner new=Stranger"));
	}

	@Test
	void trustReportsWhenNothingChanged() {
		assertFalse(this.admin.setTrusted(this.op, this.claim.claimId, target(this.owner), true));
		assertFalse(this.admin.setTrusted(this.op, this.claim.claimId, target(this.stranger), false));
		assertTrue(this.admin.setTrusted(this.op, this.claim.claimId, target(this.stranger), true));
		assertFalse(this.admin.setTrusted(this.op, this.claim.claimId, target(this.stranger), true));
	}

	@Test
	void limitsCanBeSetShownAndCleared() {
		int defaultLimit = this.runtime.claims.getMaxClaims(this.owner.id);
		assertTrue(this.admin.setLimit(this.op, target(this.owner), 42));
		assertEquals(42, this.runtime.claims.getMaxClaims(this.owner.id));
		assertTrue(this.admin.limits(this.op, target(this.owner)));
		assertTrue(this.op.heard("Limit: 42"));
		assertTrue(this.admin.clearLimit(this.op, target(this.owner)));
		assertEquals(defaultLimit, this.runtime.claims.getMaxClaims(this.owner.id));
		assertFalse(this.admin.setLimit(this.op, target(this.owner), 0));
	}

	@Test
	void purgingNoticesNeedsConfirm() {
		this.runtime.notifications.queueMessage(this.owner.id.toString(), "Owner", "Op", "Hello");
		assertFalse(this.admin.purgeNotifications(this.op, false));
		assertEquals(1, this.runtime.notifications.pendingNotificationCount());
		assertTrue(this.admin.purgeNotifications(this.op, true));
		assertEquals(0, this.runtime.notifications.pendingNotificationCount());
	}

	@Test
	void failedReloadIsReported() {
		assertTrue(this.admin.reload(this.op));
		this.runtime.reloadFailure = new IllegalStateException("broken file");
		assertFalse(this.admin.reload(this.op));
		assertTrue(this.op.heard("Reload failed"));
	}

	@Test
	void everythingElseAnswers() {
		assertTrue(this.player.help(this.owner));
		assertTrue(this.player.status(this.owner));
		assertTrue(this.player.list(this.owner, 1));
		assertTrue(this.player.trusted(this.owner, 1));
		assertTrue(this.player.show(this.owner));
		assertTrue(this.runtime.claims.isClaimShowEnabled(this.owner.id));
		assertTrue(this.admin.help(this.console));
		assertTrue(this.admin.status(this.console));
		assertTrue(this.admin.listTrusting(this.console, target(this.owner), 1));
		assertTrue(this.admin.notifications(this.console));
		assertTrue(this.admin.teleport(this.op, this.claim.claimId));
		assertEquals(this.claim.getCenter(), this.op.teleportedTo);
		assertFalse(this.admin.remove(this.op, "missing"));
		assertTrue(this.admin.remove(this.op, this.claim.claimId));
		assertEquals(1, noticesFor(this.owner).size());
	}

	private static final class Actor implements CommandActor {
		private final String name;
		private final UUID id;
		private final boolean admin;
		private final List<String> lines = new ArrayList<>();
		private ClaimCoordinates position;
		private ClaimCoordinates teleportedTo;
		private String openedMenu;
		private boolean gotWand;

		private Actor(String name, UUID id, boolean admin) {
			this.name = name;
			this.id = id;
			this.admin = admin;
		}

		private boolean heard(String text) {
			return this.lines.stream().anyMatch(line -> line.contains(text));
		}

		@Override
		public String name() {
			return this.name;
		}

		@Override
		public Optional<UUID> playerId() {
			return Optional.ofNullable(this.id);
		}

		@Override
		public boolean isAdmin() {
			return this.admin;
		}

		@Override
		public Optional<ClaimCoordinates> claimPosition() {
			return Optional.ofNullable(this.position);
		}

		@Override
		public void send(ChatLine line) {
			this.lines.add(line.plainText());
		}

		@Override
		public void sendFailure(ChatLine line) {
			send(line);
		}

		@Override
		public void announce(ChatLine line) {
			send(line);
		}

		@Override
		public void teleport(ClaimCoordinates column) {
			this.teleportedTo = column;
		}

		@Override
		public void openTrustMenu(String claimId) {
			this.openedMenu = claimId;
		}

		@Override
		public void giveWand() {
			this.gotWand = true;
		}
	}

	private static final class Runtime implements CommandRuntimePort {
		private final Path directory;
		private final CommonClaimService claims;
		private final CommonNotificationService notifications;
		private final CommonAuditService audit;
		private final Set<UUID> clearedWands = new HashSet<>();
		private final Set<UUID> inspecting = new HashSet<>();
		private RuntimeException reloadFailure;

		private Runtime(Path directory) {
			this.directory = directory;
			TestPathLayout paths = new TestPathLayout(directory);
			GameplayConfig config = new GameplayConfig();
			config.defaultMaxClaims = 20;
			this.claims = new CommonClaimService(paths, PersistentStateHelper.JsonOutput.PRETTY, message -> { }, "Test");
			this.claims.load(config, new OpsSettings());
			this.notifications = new CommonNotificationService(paths, System::currentTimeMillis, message -> { }, "Test");
			this.notifications.load(config, new OpsSettings());
			OpsSettings opsSettings = new OpsSettings();
			opsSettings.auditLogEnabled = true;
			this.audit = new CommonAuditService(paths, () -> opsSettings, message -> { }, message -> { }, message -> { });
			this.audit.load();
		}

		@Override
		public CommonClaimService claims() {
			return this.claims;
		}

		@Override
		public CommonNotificationService notifications() {
			return this.notifications;
		}

		@Override
		public CommonAuditService audit() {
			return this.audit;
		}

		@Override
		public Path dataDirectory() {
			return this.directory;
		}

		@Override
		public String wandName() {
			return "Golden Hoe";
		}

		@Override
		public void clearWandState(UUID playerId) {
			this.clearedWands.add(playerId);
		}

		@Override
		public boolean toggleInspect(UUID playerId) {
			return this.inspecting.add(playerId) || !this.inspecting.remove(playerId);
		}

		@Override
		public Optional<String> onlinePlayerName(UUID playerId) {
			return Optional.empty();
		}

		@Override
		public void reload() {
			if (this.reloadFailure != null) {
				throw this.reloadFailure;
			}
		}

		@Override
		public void logError(String message, Throwable error) {
			assertEquals(this.reloadFailure, error);
		}
	}
}
