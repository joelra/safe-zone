package com.simpleforapanda.safezone.gametest;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.screen.TrustMenu;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSourceStack;
//? if >=26.4 {
import net.minecraft.commands.ServerPlayerSuggestionContext;
//?}
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tests for the commands and the trust menu in a real server. What the commands say and decide is shared
 * with Paper and covered by the unit tests in {@code common}.
 */
public final class CommandGameTest {
	private static final Vec3 PLAYER_POS = new Vec3(3.5, 2.0, 3.5);
	private static final int CHEST_SLOTS = 54;
	private static final int PLAYER_SLOTS = 36;

	@GameTest
	public void adminCommandsRequireGamemaster(GameTestHelper helper) {
		CommandSourceStack source = helper.getLevel().getServer().createCommandSourceStack();

		for (String root : new String[] {"sz", "safezone"}) {
			assertCanUse(helper, root, source.withPermission(PermissionSet.NO_PERMISSIONS), false);
			assertCanUse(helper, root, source.withPermission(LevelBasedPermissionSet.MODERATOR), false);
			assertCanUse(helper, root, source.withPermission(LevelBasedPermissionSet.GAMEMASTER), true);
		}
		// Control: the player command stays open to everyone.
		assertCanUse(helper, "claim", source.withPermission(PermissionSet.NO_PERMISSIONS), true);
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void claimIdsAreSuggestedOnlyToTheirOwner(GameTestHelper helper) {
		ServerPlayer owner = SafeZoneGameTestSupport.playerAt(helper, PLAYER_POS);
		ServerPlayer stranger = SafeZoneGameTestSupport.playerAt(helper, PLAYER_POS);
		ClaimData claim = SafeZoneGameTestSupport.claimAround(helper, owner);

		if (!isSuggested(helper, owner, claim)) {
			throw new IllegalStateException("Expected " + claim.claimId + " to be suggested to its owner");
		}
		if (isSuggested(helper, stranger, claim)) {
			throw new IllegalStateException("Claim " + claim.claimId + " was suggested to an unrelated player");
		}
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void trustMenuLaysOutPlayerInventoryBelowTheChest(GameTestHelper helper) {
		ServerPlayer owner = SafeZoneGameTestSupport.playerAt(helper, PLAYER_POS);
		ClaimData claim = SafeZoneGameTestSupport.claimAround(helper, owner);

		TrustMenu menu = openTrustMenu(owner, claim);

		if (menu.slots.size() != CHEST_SLOTS + PLAYER_SLOTS) {
			throw new IllegalStateException("Unexpected trust menu slot count: " + menu.slots.size());
		}
		// Main inventory first (container slots 9-35), then the hotbar (0-8), as vanilla clients expect.
		assertSlot(menu.slots.get(CHEST_SLOTS), 9, 8, 140);
		assertSlot(menu.slots.get(CHEST_SLOTS + 27), 0, 8, 198);
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void trustMenuLetsPlayersInAndOut(GameTestHelper helper) {
		ServerPlayer owner = SafeZoneGameTestSupport.playerAt(helper, PLAYER_POS);
		ServerPlayer friend = SafeZoneGameTestSupport.playerAt(helper, PLAYER_POS);
		ClaimData claim = SafeZoneGameTestSupport.claimAround(helper, owner);
		// With nobody else online but mock players, everyone fits on one page.
		TrustMenu menu = openTrustMenu(owner, claim);

		menu.clicked(headOf(menu, friend), 0, ContainerInput.PICKUP, owner);
		check(claim.isTrusted(friend.getUUID()), "Clicking a head should let that player build");

		// The menu must stop working for someone who has lost the claim.
		int head = headOf(menu, friend);
		ClaimManager.getInstance().transferClaim(claim.claimId, java.util.UUID.randomUUID(), "Someone");
		menu.clicked(head, 0, ContainerInput.PICKUP, owner);
		check(claim.isTrusted(friend.getUUID()), "A former owner should not be able to change who can build");
		check(owner.containerMenu != menu, "The menu should close for a former owner");
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void playerCommandsWork(GameTestHelper helper) {
		ServerPlayer owner = SafeZoneGameTestSupport.playerAt(helper, PLAYER_POS);
		ClaimData claim = SafeZoneGameTestSupport.claimAround(helper, owner);
		CommandSourceStack source = owner.createCommandSourceStack().withPermission(PermissionSet.NO_PERMISSIONS);

		for (String command : new String[] {"claim", "claim status", "claim list", "claim list 1", "claim trusted", "claim here",
			"claim info", "claim info " + claim.claimId, "claim trust " + claim.claimId}) {
			check(run(helper, source, command), "/" + command + " should work");
		}
		owner.closeContainer();
		check(run(helper, source, "claim trust") && owner.containerMenu instanceof TrustMenu, "/claim trust should open the menu here");

		check(run(helper, source, "claim setname " + claim.claimId + " Sky Base") && "Sky Base".equals(claim.name), "/claim setname should name the claim");
		check(run(helper, source, "claim rename Old Town") && "Old Town".equals(claim.name), "/claim rename should name the claim you are in");
		check(run(helper, source, "claim rename clear") && claim.name == null, "/claim rename clear should remove the name");

		boolean shown = ClaimManager.getInstance().isClaimShowEnabled(owner.getUUID());
		check(run(helper, source, "claim show") && ClaimManager.getInstance().isClaimShowEnabled(owner.getUUID()) != shown,
			"/claim show should turn outlines on");

		check(!run(helper, source, "claim remove " + claim.claimId), "The first /claim remove should only ask");
		check(exists(claim), "The first /claim remove should not remove the claim");
		check(run(helper, source, "claim remove " + claim.claimId) && !exists(claim), "The second /claim remove should remove the claim");
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void adminCommandsWork(GameTestHelper helper) {
		ServerPlayer owner = SafeZoneGameTestSupport.playerAt(helper, PLAYER_POS);
		ClaimData claim = SafeZoneGameTestSupport.claimAround(helper, owner);
		ClaimManager claims = ClaimManager.getInstance();
		CommandSourceStack asOwner = owner.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER);
		// Mock players share one name, so pick them with @p from where they stand.
		CommandSourceStack console = helper.getLevel().getServer().createCommandSourceStack().withPosition(owner.position());

		for (String command : new String[] {"sz status", "sz list", "sz list owner @p", "sz list trusted @p", "sz info " + claim.claimId,
			"sz inspect " + claim.claimId, "sz notifications", "sz limits @p", "sz givewand @p"}) {
			check(run(helper, console, command), "/" + command + " should work from the console");
		}
		check(!run(helper, console, "sz here"), "/sz here should not work from the console");
		check(run(helper, asOwner, "sz here"), "/sz here should work in a claim");
		check(run(helper, asOwner, "sz inspect") && run(helper, asOwner, "sz inspect"), "/sz inspect should turn on and off");

		int defaultLimit = claims.getMaxClaims(owner.getUUID());
		check(run(helper, console, "sz limits @p " + (defaultLimit + 5)) && claims.getMaxClaims(owner.getUUID()) == defaultLimit + 5,
			"/sz limits should set the limit");
		check(run(helper, console, "sz limits @p clear") && claims.getMaxClaims(owner.getUUID()) == defaultLimit,
			"/sz limits clear should restore the default");

		check(run(helper, console, "sz setname " + claim.claimId + " Old Town") && "Old Town".equals(claim.name), "/sz setname should name the claim");
		String oldOwner = claim.ownerUuid;
		check(!run(helper, console, "sz transfer " + claim.claimId + " @p"), "Transferring to the owner should fail");
		claims.transferClaim(claim.claimId, java.util.UUID.randomUUID(), "Someone");
		check(run(helper, console, "sz trust " + claim.claimId + " @p") && claim.isTrusted(owner.getUUID()), "/sz trust should give access");
		check(run(helper, console, "sz untrust " + claim.claimId + " @p") && !claim.isTrusted(owner.getUUID()), "/sz untrust should take it back");
		check(run(helper, console, "sz transfer " + claim.claimId + " @p") && claim.ownerUuid.equals(oldOwner), "/sz transfer should move the claim");

		check(!run(helper, console, "sz removeall @p") && exists(claim), "/sz removeall should ask first");
		check(run(helper, console, "sz removeall @p confirm") && !exists(claim), "/sz removeall confirm should remove the claim");
		ClaimData another = SafeZoneGameTestSupport.claimAround(helper, owner);
		check(run(helper, console, "sz delete " + another.claimId) && !exists(another), "/sz delete should remove the claim");
		SafeZoneGameTestSupport.succeed(helper);
	}

	private static TrustMenu openTrustMenu(ServerPlayer player, ClaimData claim) {
		TrustMenu.open(player, claim.claimId, ClaimManager.getInstance());
		if (player.containerMenu instanceof TrustMenu menu) {
			return menu;
		}
		throw new IllegalStateException("The trust menu did not open");
	}

	private static int headOf(TrustMenu menu, ServerPlayer player) {
		for (int slot = 0; slot < CHEST_SLOTS; slot++) {
			ResolvableProfile profile = menu.slots.get(slot).getItem().get(DataComponents.PROFILE);
			if (profile != null && player.getUUID().equals(profile.partialProfile().id())) {
				return slot;
			}
		}
		throw new IllegalStateException("The trust menu does not show " + player.getUUID());
	}

	private static boolean exists(ClaimData claim) {
		return ClaimManager.getInstance().getClaim(claim.claimId).isPresent();
	}

	private static void check(boolean passed, String expectation) {
		if (!passed) {
			throw new IllegalStateException(expectation);
		}
	}

	private static boolean run(GameTestHelper helper, CommandSourceStack source, String command) {
		AtomicBoolean succeeded = new AtomicBoolean();
		helper.getLevel().getServer().getCommands().performPrefixedCommand(
			source.withSuppressedOutput().withCallback((success, result) -> succeeded.set(success && result > 0)), command);
		return succeeded.get();
	}

	/** Runs {@code /<root> help} for real and checks whether {@code source} was allowed to. */
	private static void assertCanUse(GameTestHelper helper, String root, CommandSourceStack source, boolean expected) {
		if (run(helper, source, root + " help") != expected) {
			throw new IllegalStateException("/" + root + " should " + (expected ? "" : "not ") + "be usable by " + source.permissions());
		}
	}

	private static boolean isSuggested(GameTestHelper helper, ServerPlayer player, ClaimData claim) {
		var commands = helper.getLevel().getServer().getCommands();
		//? if >=26.4 {
		var suggestions = commands.suggestionBox()
			.parse("claim info ", new ServerPlayerSuggestionContext(player)).computeSuggestions();
		//?} else {
		/*var suggestions = commands.getDispatcher().getCompletionSuggestions(
			commands.getDispatcher().parse("claim info ", player.createCommandSourceStack()));
		*///?}
		return suggestions.join().getList().stream()
			.anyMatch(suggestion -> suggestion.getText().equals(claim.claimId));
	}

	private static void assertSlot(Slot slot, int containerSlot, int x, int y) {
		if (slot.getContainerSlot() != containerSlot || slot.x != x || slot.y != y) {
			throw new IllegalStateException("Expected container slot " + containerSlot + " at " + x + "," + y
				+ " but got " + slot.getContainerSlot() + " at " + slot.x + "," + slot.y);
		}
	}
}
