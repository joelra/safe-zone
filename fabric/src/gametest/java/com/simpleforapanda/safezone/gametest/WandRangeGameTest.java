package com.simpleforapanda.safezone.gametest;

import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.item.ClaimWandHandler;
import com.simpleforapanda.safezone.item.ModItems;
import com.simpleforapanda.safezone.manager.BlockChangePackets;
import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.manager.ClaimVisualizationManager;
import com.simpleforapanda.safezone.manager.WandRaycast;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
			if (manager.getClaimAt(helper.getLevel(), cornerA).isPresent()) {
				throw new IllegalStateException("Control failed: default range reached " + TARGET_HEIGHT + " blocks");
			}

			var maximumRange = original.copy();
			maximumRange.wandSelectionRangeBlocks = 0;
			manager.updateGameplayConfig(maximumRange);
			clickAt(player, cornerA);
			clickAt(player, cornerB);
			if (manager.getClaimAt(helper.getLevel(), cornerA).isEmpty()) {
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

	@GameTest(skyAccess = true)
	public void outlineFollowsThePlayerWhileChoosingACorner(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		ServerPlayer player = SafeZoneGameTestSupport.playerAt(helper, new Vec3(3.5, 1, 6.5));
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLDEN_HOE));
		lookAt(player, player.getEyePosition().add(0, 1, 0)); // Nothing in range, so the corner is the player's own block.
		ClaimWandHandler wandHandler = new ClaimWandHandler(ClaimManager.getInstance());
		ClaimVisualizationManager visualization = new ClaimVisualizationManager(ClaimManager.getInstance(), wandHandler);
		wandHandler.handleUseOn(player, helper.getLevel(), helper.absolutePos(new BlockPos(1, 0, 1)));

		int[] ticks = {0};
		int[] changes = {0};
		Set<?>[] last = {Set.of()};
		helper.onEachTick(() -> {
			int tick = ticks[0]++;
			if (tick < 16) {
				Vec3 position = helper.absoluteVec(new Vec3(2.5 + tick % 5, 1, 6.5));
				player.setPos(position.x, position.y, position.z);
			} else if (tick == 16) {
				wandHandler.clearPlayer(player.getUUID());
			}
			visualization.tick(helper.getLevel().getServer());
			Set<?> outline = visualization.shownLines(player);
			if (!outline.equals(last[0])) {
				changes[0]++;
				last[0] = outline;
			}
		});
		helper.runAfterDelay(20, () -> {
			// The regular passes alone would change it 2 or 3 times in 16 ticks.
			if (changes[0] < 7) {
				throw new IllegalStateException("The outline only changed " + changes[0] + " times in 16 ticks");
			}
			if (!last[0].isEmpty()) {
				throw new IllegalStateException("The preview stayed after the selection was cancelled");
			}
			SafeZoneGameTestSupport.succeed(helper);
		});
	}

	@GameTest
	public void groupedBlockChangesKeepEveryPositionAndState(GameTestHelper helper) {
		Map<BlockPos, BlockState> changes = new HashMap<>();
		for (int i = 0; i < 40; i++) {
			changes.put(new BlockPos(-70 + i * 4, -61 + i % 3, 1_000_003), Blocks.GOLD_BLOCK.defaultBlockState());
			changes.put(new BlockPos(29_000_001, 300, -9 - i * 5), Blocks.STONE.defaultBlockState());
		}
		changes.put(new BlockPos(5000, 64, 5000), Blocks.DIRT.defaultBlockState()); // Alone in its section.

		Map<BlockPos, BlockState> received = new HashMap<>();
		List<Packet<?>> packets = BlockChangePackets.group(changes);
		for (Packet<?> packet : packets) {
			if (packet instanceof ClientboundSectionBlocksUpdatePacket section) {
				section.runUpdates((pos, state) -> received.put(pos.immutable(), state));
			} else if (packet instanceof ClientboundBlockUpdatePacket single) {
				received.put(single.getPos(), single.getBlockState());
			}
		}
		if (!received.equals(changes)) {
			throw new IllegalStateException("Grouped packets changed the blocks: sent " + changes + ", received " + received);
		}
		if (packets.size() > changes.size() / 2) {
			throw new IllegalStateException(changes.size() + " changes still needed " + packets.size() + " packets");
		}
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest(skyAccess = true)
	public void outlineStaysOnTopOfWaterAndAtTheFootOfTrees(GameTestHelper helper) {
		BlockPos ground = new BlockPos(3, 1, 3);
		helper.setBlock(ground, Blocks.STONE);
		helper.setBlock(ground.above(1), Blocks.OAK_LOG);
		helper.setBlock(ground.above(2), Blocks.MUSHROOM_STEM);
		helper.setBlock(ground.above(3), Blocks.OAK_LEAVES);
		requireTop(helper, ground, 1, "a tree");

		helper.setBlock(ground.above(1), Blocks.WATER);
		helper.setBlock(ground.above(2), Blocks.WATER);
		requireTop(helper, ground, 3, "water under leaves");

		helper.setBlock(ground.above(3), Blocks.OAK_PLANKS); // Control: a building is not a tree.
		requireTop(helper, ground, 4, "planks");
		for (int y = 1; y <= 3; y++) {
			helper.setBlock(ground.above(y), Blocks.AIR);
		}
		SafeZoneGameTestSupport.succeed(helper);
	}

	private static void requireTop(GameTestHelper helper, BlockPos ground, int expected, String what) {
		BlockPos position = helper.absolutePos(ground);
		int above = ClaimVisualizationManager.surfaceTop(helper.getLevel(), position.getX(), position.getZ()) - position.getY();
		if (above != expected) {
			throw new IllegalStateException("The outline is " + above + " blocks above the ground at " + what + ", not " + expected);
		}
	}

	@GameTest(skyAccess = true)
	public void outlineStyleSwitchesWithoutLeavingTheOldOneBehind(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		ServerPlayer player = SafeZoneGameTestSupport.playerAt(helper, new Vec3(3.5, 1, 6.5));
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLDEN_HOE));
		lookAt(player, player.getEyePosition().add(0, 1, 0));
		ClaimManager manager = ClaimManager.getInstance();
		ClaimWandHandler wandHandler = new ClaimWandHandler(manager);
		ClaimVisualizationManager visualization = new ClaimVisualizationManager(manager, wandHandler);
		wandHandler.handleUseOn(player, helper.getLevel(), helper.absolutePos(new BlockPos(1, 0, 1)));

		var original = manager.getGameplayConfig();
		try {
			for (String style : new String[] {GameplayConfig.OUTLINE_LINES, GameplayConfig.OUTLINE_BLOCKS, GameplayConfig.OUTLINE_LINES}) {
				var config = original.copy();
				config.outlineStyle = style;
				manager.updateGameplayConfig(config);
				visualization.refreshPlayer(player);
				boolean blocks = style.equals(GameplayConfig.OUTLINE_BLOCKS);
				if (visualization.shownBlocks(player).isEmpty() == blocks || visualization.shownLines(player).isEmpty() != blocks) {
					throw new IllegalStateException("Style " + style + " shows " + visualization.shownBlocks(player).size()
						+ " ghost blocks and " + visualization.shownLines(player).size() + " lines");
				}
			}
		} finally {
			manager.updateGameplayConfig(original);
		}
		visualization.clearPlayer(player);
		if (!visualization.shownLines(player).isEmpty()) {
			throw new IllegalStateException("Clearing the player left lines behind");
		}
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
