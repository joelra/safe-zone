package com.simpleforapanda.safezone.gametest;

import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.item.ClaimWandHandler;
import com.simpleforapanda.safezone.item.ModItems;
import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.manager.ClaimVisualizationManager;
import com.simpleforapanda.safezone.manager.WandRaycast;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Tests the claim wand's long-range selection. */
public final class WandRangeGameTest {
	/** Beyond the default range of 64, well within the maximum of 512. */
	private static final int TARGET_HEIGHT = 100;

	@GameTest(skyAccess = true) // Otherwise a barrier ceiling blocks the view up.
	public void zeroRangeSelectsBeyondTheDefault(GameTestHelper helper) {
		ServerPlayer player = SafeZoneGameTestSupport.playerAt(helper, new Vec3(3.5, 1, 3.5));
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLDEN_HOE));
		BlockPos cornerA = helper.absolutePos(new BlockPos(1, TARGET_HEIGHT, 1));
		BlockPos cornerB = helper.absolutePos(new BlockPos(6, TARGET_HEIGHT, 6));
		ServerLevel level = helper.getLevel();
		ClaimManager manager = ClaimManager.getInstance();
		var original = manager.getGameplayConfig();

		level.setBlockAndUpdate(cornerA, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(cornerB, Blocks.STONE.defaultBlockState());
		try {
			// Control: at the default range the blocks are out of reach.
			clickAt(player, cornerA);
			clickAt(player, cornerB);
			if (manager.getClaimAt(cornerA).isPresent()) {
				throw new IllegalStateException("Control failed: default range reached " + TARGET_HEIGHT + " blocks");
			}

			var maximumRange = original.copy();
			maximumRange.wandSelectionRangeBlocks = 0;
			manager.updateGameplayConfig(maximumRange);
			clickAt(player, cornerA);
			clickAt(player, cornerB);
			if (manager.getClaimAt(cornerA).isEmpty()) {
				throw new IllegalStateException("wandSelectionRangeBlocks=0 did not select blocks " + TARGET_HEIGHT + " away");
			}
		} finally {
			manager.updateGameplayConfig(original);
			level.setBlockAndUpdate(cornerA, Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(cornerB, Blocks.AIR.defaultBlockState());
		}
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void wandRaycastDoesNotLoadChunks(GameTestHelper helper) {
		ServerPlayer player = SafeZoneGameTestSupport.playerAt(helper, new Vec3(3.5, 50, 3.5));
		ServerLevel level = helper.getLevel();
		int distance = 0;
		while (level.hasChunk((player.getBlockX() + distance) >> 4, player.getBlockZ() >> 4)) {
			distance += 16;
		}
		BlockPos unloaded = player.blockPosition().east(distance);
		lookAt(player, player.getEyePosition().add(1, 0, 0));

		WandRaycast.findTarget(player, 512);
		if (level.hasChunk(unloaded.getX() >> 4, unloaded.getZ() >> 4)) {
			throw new IllegalStateException("The wand raycast loaded a chunk " + distance + " blocks away");
		}

		// Control: vanilla's raycast along the same line does load it.
		player.pick(distance + 1, 0.0F, false);
		if (!level.hasChunk(unloaded.getX() >> 4, unloaded.getZ() >> 4)) {
			throw new IllegalStateException("Control failed: vanilla raycast did not reach the unloaded chunk");
		}
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void cornerLeftFarBehindDoesNotStallTheServer(GameTestHelper helper) {
		// Regression: every chunk between the first corner and the player was checked, several times
		// a second. This distance used to throw, and shorter ones froze the server.
		ServerPlayer player = SafeZoneGameTestSupport.playerAt(helper, new Vec3(3.5, 1, 3.5));
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLDEN_HOE));
		ClaimWandHandler wandHandler = new ClaimWandHandler(ClaimManager.getInstance());
		ClaimVisualizationManager visualization = new ClaimVisualizationManager(ClaimManager.getInstance(), wandHandler);
		wandHandler.handleUseOn(player, helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1)));
		if (wandHandler.getFirstCorner(player.getUUID()).isEmpty()) {
			throw new IllegalStateException("Test setup failed: first corner was not selected");
		}

		Vec3 start = player.position();
		double direction = start.x > 0 ? -1 : 1;
		player.setPos(start.x + direction * 2_000_000, start.y, start.z + (start.z > 0 ? -1 : 1) * 2_000_000);
		visualization.refreshPlayer(player);
		player.setPos(start);
		visualization.clearPlayer(player);
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void wandItemLookupMatchesConfiguredIds(GameTestHelper helper) {
		requireWandItem("minecraft:golden_hoe", "minecraft:golden_hoe");
		requireWandItem("minecraft:diamond_hoe", "minecraft:diamond_hoe");
		for (String invalid : new String[] {"minecraft:not_an_item", "diamond_hoe", "Not An Id", "", null}) {
			requireWandItem(invalid, "minecraft:golden_hoe");
		}
		SafeZoneGameTestSupport.succeed(helper);
	}

	private static void requireWandItem(String configured, String expected) {
		GameplayConfig config = new GameplayConfig();
		config.claimWandItemId = configured;
		String actual = BuiltInRegistries.ITEM.getKey(ModItems.createClaimWandStack(config).getItem()).toString();
		String normalized = ModItems.normalizeClaimWandItemId(configured);
		if (!actual.equals(expected) || !normalized.equals(expected)) {
			throw new IllegalStateException("Wand item '" + configured + "' resolved to " + actual + " / " + normalized);
		}
	}

	private static void clickAt(ServerPlayer player, BlockPos target) {
		lookAt(player, Vec3.atCenterOf(target));
		UseItemCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND);
	}

	private static void lookAt(ServerPlayer player, Vec3 target) {
		player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
		// Raycasts read the previous tick's position and rotation.
		player.setOldPosAndRot();
		player.yHeadRotO = player.yHeadRot;
	}
}
