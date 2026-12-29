package com.simpleforapanda.safezone.gametest;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.screen.TrustMenu;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSourceStack;
//? if >=26.4 {
import net.minecraft.commands.ServerPlayerSuggestionContext;
//?}
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.atomic.AtomicBoolean;

/** Tests for the command permission gate, claim-ID suggestions, and the trust menu layout. */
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

		TrustMenu menu = new TrustMenu(1, owner.getInventory(), owner, claim.claimId, ClaimManager.getInstance());

		if (menu.slots.size() != CHEST_SLOTS + PLAYER_SLOTS) {
			throw new IllegalStateException("Unexpected trust menu slot count: " + menu.slots.size());
		}
		// Main inventory first (container slots 9-35), then the hotbar (0-8), as vanilla clients expect.
		assertSlot(menu.slots.get(CHEST_SLOTS), 9, 8, 140);
		assertSlot(menu.slots.get(CHEST_SLOTS + 27), 0, 8, 198);
		SafeZoneGameTestSupport.succeed(helper);
	}

	/** Runs {@code /<root> help} for real and checks whether {@code source} was allowed to. */
	private static void assertCanUse(GameTestHelper helper, String root, CommandSourceStack source, boolean expected) {
		AtomicBoolean succeeded = new AtomicBoolean();
		helper.getLevel().getServer().getCommands().performPrefixedCommand(
			source.withSuppressedOutput().withCallback((success, result) -> succeeded.set(success)), root + " help");
		if (succeeded.get() != expected) {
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
