package com.simpleforapanda.safezone.gametest;

import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.manager.WandRaycast;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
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
