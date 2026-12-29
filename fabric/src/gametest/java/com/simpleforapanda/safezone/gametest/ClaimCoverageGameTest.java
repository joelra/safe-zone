package com.simpleforapanda.safezone.gametest;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.item.ClaimWandHandler;
import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.protection.FabricRideableEntityClassifier;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Ways a stranger could affect a claim other than plainly breaking or placing blocks. Each check first
 * runs without a claim, to prove the action works at all. The Paper suite in {@code paper/src/gametest}
 * covers the same cases, so keep the two in step.
 *
 * <p>The claim covers x and z 1 to 6 of the structure, so x = 0 is just outside it.
 */
public final class ClaimCoverageGameTest {
	private static final int FIRE_ATTEMPTS = 4000;
	private static final BlockPos INSIDE = new BlockPos(3, 2, 3);
	private static final BlockPos EDGE = new BlockPos(1, 2, 3);
	private static final BlockPos OUTSIDE = new BlockPos(0, 2, 3);

	@GameTest
	public void chestsStayShutWhateverIsHeld(GameTestHelper helper) {
		for (ItemStack held : new ItemStack[] {ItemStack.EMPTY, new ItemStack(Items.STICK), new ItemStack(Items.DIRT), new ItemStack(Items.BUCKET)}) {
			assertOnlyWorksOutsideClaims(helper, "opening a chest holding " + held, player -> {
				helper.setBlock(INSIDE, Blocks.CHEST);
				player.setItemInHand(InteractionHand.MAIN_HAND, held.copy());
				useOn(helper, player, INSIDE, Direction.NORTH);
				boolean opened = player.containerMenu != player.inventoryMenu;
				player.closeContainer();
				return opened;
			});
		}
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void edgeChestStaysShutButNeighboursCanBuildAgainstIt(GameTestHelper helper) {
		ServerPlayer stranger = stranger(helper);
		SafeZoneGameTestSupport.claimAround(helper, SafeZoneGameTestSupport.playerAt(helper, Vec3.atCenterOf(INSIDE)));
		helper.setBlock(EDGE, Blocks.CHEST);
		helper.setBlock(OUTSIDE, Blocks.AIR);
		stranger.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIRT, 5));

		useOn(helper, stranger, EDGE, Direction.WEST);

		check(stranger.containerMenu == stranger.inventoryMenu, "The chest on the claim's edge opened");
		helper.assertBlockPresent(Blocks.DIRT, OUTSIDE);
		check(stranger.getMainHandItem().getCount() == 4, "Placing should use up exactly one block");
		SafeZoneGameTestSupport.succeed(helper);
	}

	/** Both halves of a double chest open the whole chest, so a half outside must not reach one inside. */
	@GameTest
	public void chestsCannotBeJoinedFromOutside(GameTestHelper helper) {
		for (boolean sneaking : new boolean[] {true, false}) {
			assertOnlyWorksOutsideClaims(helper, "joining a chest on the edge, sneaking: " + sneaking, player -> {
				helper.setBlock(OUTSIDE.below(), Blocks.STONE);
				helper.setBlock(OUTSIDE, Blocks.AIR);
				helper.setBlock(EDGE, Blocks.CHEST);
				player.setYRot(Direction.SOUTH.toYRot());
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHEST));
				player.setShiftKeyDown(sneaking);
				if (sneaking) {
					useOn(helper, player, EDGE, Direction.WEST);
				} else {
					useOn(helper, player, OUTSIDE.below(), Direction.UP);
				}
				player.setShiftKeyDown(false);
				return helper.getBlockState(EDGE).getValue(ChestBlock.TYPE) != ChestType.SINGLE;
			});
		}
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void doubleChestsAcrossTheEdgeStayShut(GameTestHelper helper) {
		assertOnlyWorksOutsideClaims(helper, "opening the outer half of a double chest", player -> {
			helper.setBlock(EDGE, Blocks.AIR);
			helper.setBlock(OUTSIDE, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.LEFT));
			helper.setBlock(EDGE, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.RIGHT));
			check(helper.getBlockState(OUTSIDE).getValue(ChestBlock.TYPE) == ChestType.LEFT, "Control: the chests should be joined");
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			useOn(helper, player, OUTSIDE, Direction.NORTH);
			boolean opened = player.containerMenu != player.inventoryMenu;
			player.closeContainer();
			return opened;
		});
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void waterCannotBeScoopedUp(GameTestHelper helper) {
		assertOnlyWorksOutsideClaims(helper, "scooping up water", player -> {
			BlockPos water = INSIDE.below();
			helper.getLevel().setBlock(helper.absolutePos(water), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
			Vec3 above = helper.absoluteVec(Vec3.atBottomCenterOf(INSIDE));
			player.setPos(above.x, above.y, above.z);
			player.setXRot(90.0F);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
			player.gameMode.useItem(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
			return helper.getBlockState(water).isAir();
		});
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void bedCannotReachIntoClaim(GameTestHelper helper) {
		Block bed = BuiltInRegistries.BLOCK.getValue(Identifier.parse("red_bed"));
		assertOnlyWorksOutsideClaims(helper, "placing a bed that reaches inside", player -> {
			helper.setBlock(OUTSIDE.below(), Blocks.STONE);
			helper.setBlock(EDGE.below(), Blocks.STONE);
			helper.setBlock(OUTSIDE, Blocks.AIR);
			helper.setBlock(EDGE, Blocks.AIR);
			player.setYRot(Direction.EAST.toYRot());
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(bed));
			useOn(helper, player, OUTSIDE.below(), Direction.UP);
			return helper.getBlockState(EDGE).is(bed);
		});
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void fireDoesNotSpreadIn(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		assertOnlyWorksOutsideClaims(helper, "fire spreading in", player -> {
			fuel(helper, 1);
			helper.setBlock(OUTSIDE.below(), Blocks.NETHERRACK);
			return firesInside(helper, () -> {
				helper.setBlock(OUTSIDE, Blocks.FIRE);
				helper.getBlockState(OUTSIDE).tick(level, helper.absolutePos(OUTSIDE), level.getRandom());
			});
		});
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void lavaOutsideDoesNotStartFiresInside(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		assertOnlyWorksOutsideClaims(helper, "lava starting fires inside", player -> {
			fuel(helper, 4);
			return firesInside(helper, () -> {
				BlockPos lava = helper.absolutePos(OUTSIDE);
				level.setBlock(lava, Blocks.LAVA.defaultBlockState(), Block.UPDATE_CLIENTS);
				level.getFluidState(lava).randomTick(level, lava, level.getRandom());
			});
		});
		SafeZoneGameTestSupport.succeed(helper);
	}

	@GameTest
	public void claimsDoNotReachIntoTheNether(GameTestHelper helper) {
		ServerPlayer owner = SafeZoneGameTestSupport.playerAt(helper, Vec3.atCenterOf(INSIDE));
		ClaimData claim = SafeZoneGameTestSupport.claimAround(helper, owner);
		ServerPlayer stranger = stranger(helper);
		ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
		BlockPos claimed = helper.absolutePos(INSIDE);
		BlockPos target = new BlockPos(claimed.getX(), 64, claimed.getZ());
		check(ClaimManager.getInstance().getClaimAt(helper.getLevel(), target).isPresent(), "Expected a claim in the Overworld");

		nether.setBlockAndUpdate(target, Blocks.DIRT.defaultBlockState());
		stranger.teleportTo(nether, target.getX() + 0.5D, target.getY() + 1.0D, target.getZ() + 0.5D, Set.of(), 0.0F, 0.0F, false);
		stranger.gameMode.destroyBlock(target);
		check(nether.getBlockState(target).isAir(), "An Overworld claim stopped a player in the Nether");

		nether.setBlockAndUpdate(target, Blocks.DIRT.defaultBlockState());
		nether.explode(null, target.getX() + 0.5D, target.getY() + 1.5D, target.getZ() + 0.5D, 3.0F, Level.ExplosionInteraction.TNT);
		check(nether.getBlockState(target).isAir(), "An Overworld claim stopped an explosion in the Nether");

		// Teleporting to a claim must leave the Nether.
		stranger.level().getServer().getCommands().performPrefixedCommand(
			stranger.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER), "sz tp " + claim.claimId);
		check(stranger.level().dimension() == Level.OVERWORLD, "/sz tp left the admin in " + stranger.level().dimension());
		check(ClaimManager.getInstance().getClaimAt(stranger.level(), stranger.blockPosition()).isPresent(), "/sz tp missed the claim");
		SafeZoneGameTestSupport.succeed(helper);
	}

	/** Where nobody has been, the server does not know the surface until it loads the area. */
	@GameTest
	public void teleportLandsOnTheSurfaceOfFarClaims(GameTestHelper helper) {
		ServerPlayer admin = SafeZoneGameTestSupport.playerAt(helper, Vec3.atCenterOf(INSIDE));
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(INSIDE).offset(5000, 0, 5000);
		check(!level.hasChunkAt(corner), "Control: the far claim should not be loaded yet");
		ClaimData claim = ClaimManager.getInstance().createClaim(admin, corner, corner.offset(8, 0, 8)).claim();

		level.getServer().getCommands().performPrefixedCommand(
			admin.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER), "sz tp " + claim.claimId);
		BlockPos feet = admin.blockPosition();
		check(ClaimManager.getInstance().getClaimAt(level, feet).isPresent(), "/sz tp missed the far claim");
		check(level.getBlockState(feet).isAir(), "/sz tp put the admin inside a block at " + feet);
		check(!level.getBlockState(feet.below()).isAir(), "/sz tp left the admin above the ground at " + feet);

		// A hill under a tall tree's branches, then the same spot with a trunk up into the leaves.
		for (int y = 0; y < 10; y++) {
			level.setBlockAndUpdate(feet.above(y), Blocks.STONE.defaultBlockState());
		}
		BlockPos hilltop = feet.above(10);
		BlockPos leaves = hilltop.above(4);
		level.setBlockAndUpdate(leaves, Blocks.OAK_LEAVES.defaultBlockState());
		checkTeleportsTo(admin, claim, hilltop);
		for (int y = 0; y < 4; y++) {
			level.setBlockAndUpdate(hilltop.above(y), Blocks.OAK_LOG.defaultBlockState());
		}
		checkTeleportsTo(admin, claim, leaves.above());
		ClaimManager.getInstance().removeClaim(claim.claimId);
		SafeZoneGameTestSupport.succeed(helper);
	}

	private static void checkTeleportsTo(ServerPlayer admin, ClaimData claim, BlockPos expected) {
		admin.level().getServer().getCommands().performPrefixedCommand(
			admin.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER), "sz tp " + claim.claimId);
		check(admin.blockPosition().equals(expected), "/sz tp went to " + admin.blockPosition() + " instead of " + expected);
	}

	@GameTest
	public void repeatedRefusalsDoNotFloodChat(GameTestHelper helper) {
		ServerPlayer owner = SafeZoneGameTestSupport.playerAt(helper, Vec3.atCenterOf(INSIDE));
		SafeZoneGameTestSupport.claimAround(helper, owner);
		ServerPlayer stranger = stranger(helper);
		BlockPos claimed = helper.absolutePos(INSIDE);
		helper.getLevel().setBlockAndUpdate(claimed, Blocks.DIRT.defaultBlockState());

		int before = chatMessages(stranger);
		for (int i = 0; i < 20; i++) {
			stranger.gameMode.destroyBlock(claimed);
		}
		check(helper.getLevel().getBlockState(claimed).is(Blocks.DIRT), "Every attempt to break the block should be stopped");
		check(chatMessages(stranger) == before + 1, "20 blocked breaks sent " + (chatMessages(stranger) - before) + " messages");

		ClaimWandHandler wand = new ClaimWandHandler(ClaimManager.getInstance());
		before = chatMessages(stranger);
		for (int i = 0; i < 20; i++) {
			wand.handleUseOn(stranger, helper.getLevel(), claimed);
		}
		check(chatMessages(stranger) == before + 1, "20 blocked wand clicks sent " + (chatMessages(stranger) - before) + " messages");
		SafeZoneGameTestSupport.succeed(helper);
	}

	/** How many chat messages have been sent to a mock player, whose connection keeps everything it is sent. */
	private static int chatMessages(ServerPlayer player) {
		try {
			Field connectionField = ServerCommonPacketListenerImpl.class.getDeclaredField("connection");
			connectionField.setAccessible(true);
			Field channelField = Connection.class.getDeclaredField("channel");
			channelField.setAccessible(true);
			EmbeddedChannel channel = (EmbeddedChannel) channelField.get(connectionField.get(player.connection));
			channel.runPendingTasks();
			channel.flush();
			return (int) channel.outboundMessages().stream().filter(ClientboundSystemChatPacket.class::isInstance).count();
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException(exception);
		}
	}

	@GameTest
	public void everyMountCountsAsRideable(GameTestHelper helper) {
		FabricRideableEntityClassifier classifier = new FabricRideableEntityClassifier();
		for (String id : new String[] {"happy_ghast", "nautilus", "zombie_nautilus", "horse", "camel", "pig", "strider", "minecart", "oak_boat"}) {
			check(classifier.isRideable(create(helper, id)), id + " should count as rideable");
		}
		check(!classifier.isRideable(create(helper, "cow")), "Control: a cow is not rideable");
		SafeZoneGameTestSupport.succeed(helper);
	}

	private interface Attempt {
		boolean worked(ServerPlayer stranger);
	}

	private static void assertOnlyWorksOutsideClaims(GameTestHelper helper, String what, Attempt attempt) {
		ServerPlayer owner = SafeZoneGameTestSupport.playerAt(helper, Vec3.atCenterOf(INSIDE));
		check(attempt.worked(stranger(helper)), "Control: " + what + " should work without a claim");
		clear(helper);
		ClaimData claim = SafeZoneGameTestSupport.claimAround(helper, owner);
		check(!attempt.worked(stranger(helper)), "A stranger managed " + what);
		clear(helper);
		ClaimManager.getInstance().removeClaim(claim.claimId);
	}

	private static ServerPlayer stranger(GameTestHelper helper) {
		ServerPlayer player = SafeZoneGameTestSupport.playerAt(helper, new Vec3(3.5, 2.0, 1.5));
		player.setGameMode(GameType.SURVIVAL);
		return player;
	}

	private static void useOn(GameTestHelper helper, ServerPlayer player, BlockPos relativePos, Direction face) {
		BlockPos pos = helper.absolutePos(relativePos);
		Vec3 hit = Vec3.atCenterOf(pos).relative(face, 0.5D);
		player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
			new BlockHitResult(hit, face, pos, false));
	}

	private static void fuel(GameTestHelper helper, int y) {
		BlockPos.betweenClosed(1, y, 2, 3, y, 4).forEach(pos -> helper.setBlock(pos.immutable(), Blocks.OAK_PLANKS));
	}

	private static boolean firesInside(GameTestHelper helper, Runnable attempt) {
		BooleanSupplier burning = () -> BlockPos.betweenClosedStream(1, 1, 1, 6, 6, 6)
			.anyMatch(pos -> helper.getBlockState(pos).is(Blocks.FIRE));
		for (int i = 0; i < FIRE_ATTEMPTS; i++) {
			attempt.run();
			if (burning.getAsBoolean()) {
				return true;
			}
		}
		return false;
	}

	private static void clear(GameTestHelper helper) {
		BlockPos.betweenClosed(0, 1, 0, 7, 7, 7).forEach(pos ->
			helper.getLevel().setBlock(helper.absolutePos(pos), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
	}

	private static Entity create(GameTestHelper helper, String id) {
		return BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(id)).create(helper.getLevel(), EntitySpawnReason.COMMAND);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException(message);
		}
	}
}
