package com.simpleforapanda.safezone.listener;

import com.simpleforapanda.safezone.data.PermissionResult;
import com.simpleforapanda.safezone.item.ClaimWandHandler;
import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.manager.ClaimVisualizationManager;
import com.simpleforapanda.safezone.manager.WandRaycast;
import com.simpleforapanda.safezone.protection.ProtectionRules;
import com.simpleforapanda.safezone.protection.RideableEntityClassifier;
import com.simpleforapanda.safezone.runtime.FabricAdminInspectService;
import com.simpleforapanda.safezone.runtime.FabricRuntime;
import com.simpleforapanda.safezone.screen.TrustMenu;
import com.simpleforapanda.safezone.text.FabricChat;
import com.simpleforapanda.safezone.text.PlayerMessages;
import com.simpleforapanda.safezone.text.RefusalLimiter;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.ItemEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;


public final class ProtectionListener {
	private static ProtectionListener instance;
	private final RefusalLimiter refusals = new RefusalLimiter();
	private final ClaimManager claimManager;
	private final ClaimVisualizationManager claimVisualizationManager;
	private final FabricAdminInspectService adminInspectService;
	private final ClaimWandHandler claimWandHandler;
	private final RideableEntityClassifier<Entity> rideableEntityClassifier;

	public ProtectionListener(FabricRuntime runtime) {
		instance = this;
		this.claimManager = runtime.services().claimManager();
		this.claimVisualizationManager = runtime.services().claimVisualizationManager();
		this.adminInspectService = runtime.services().adminInspectService();
		this.claimWandHandler = runtime.services().claimWandHandler();
		this.rideableEntityClassifier = runtime.services().rideableEntityClassifier();
	}

	public void register() {
		AttackBlockCallback.EVENT.register(this::onAttackBlock);
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> this.allowBuildAction(player, pos));
		UseBlockCallback.EVENT.register(this::onUseBlock);
		UseItemCallback.EVENT.register(this::onUseItem);
		UseEntityCallback.EVENT.register(this::onUseEntity);
		ItemEvents.USE_ON.register(this::onUseItemOnBlock);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> this.refusals.forget(handler.player.getUUID()));
	}

	private InteractionResult onAttackBlock(Player player, Level level, net.minecraft.world.InteractionHand hand, BlockPos pos, Direction direction) {
		this.redrawOutline(player);
		if (hand != net.minecraft.world.InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}

		if (this.claimWandHandler.isClaimWand(player.getItemInHand(hand)) && this.claimWandHandler.hasPendingState(player.getUUID())) {
			return InteractionResult.FAIL;
		}

		if (!player.isShiftKeyDown() || !this.claimWandHandler.isClaimWand(player.getItemInHand(hand))) {
			return InteractionResult.PASS;
		}

		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
			return InteractionResult.SUCCESS;
		}

		var claim = claimManager.getClaimAt(level, pos);
		if (claim.isEmpty()) {
			return InteractionResult.PASS;
		}
		TrustMenu.open(serverPlayer, claim.get().claimId, this.claimManager);
		return InteractionResult.FAIL;
	}

	/** Touching a block makes the server resend it, which wipes an outline marker at that spot. */
	private void redrawOutline(Player player) {
		if (player instanceof ServerPlayer serverPlayer) {
			this.claimVisualizationManager.requestRedraw(serverPlayer);
		}
	}

	private boolean allowBuildAction(Player player, BlockPos pos) {
		this.redrawOutline(player);
		if (!(player instanceof ServerPlayer serverPlayer)) {
			return true;
		}

		if (this.claimWandHandler.isClaimWand(serverPlayer.getMainHandItem()) && this.claimWandHandler.hasPendingState(serverPlayer.getUUID())) {
			return false;
		}

		if (this.claimManager.canBuild(serverPlayer, pos) == PermissionResult.DENIED) {
			this.sendBlockedMessage(serverPlayer);
			return false;
		}

		return true;
	}

	private InteractionResult onUseBlock(Player player, Level level, net.minecraft.world.InteractionHand hand, BlockHitResult hitResult) {
		ItemStack heldItem = player.getItemInHand(hand);
		BlockPos pos = hitResult.getBlockPos();
		if (hand == net.minecraft.world.InteractionHand.MAIN_HAND && this.claimWandHandler.isClaimWand(heldItem)) {
			if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
				return InteractionResult.PASS;
			}

			InteractionResult result = this.claimWandHandler.handleUseOn(serverPlayer, (net.minecraft.server.level.ServerLevel) level, pos);
			if (result == InteractionResult.SUCCESS) {
				this.claimVisualizationManager.refreshPlayer(serverPlayer);
			}
			this.redrawOutline(player);
			return result;
		}

		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
			return InteractionResult.PASS;
		}
		this.redrawOutline(player);

		if (hand == net.minecraft.world.InteractionHand.MAIN_HAND
			&& this.adminInspectService.tryInspectClaim(this.claimManager, serverPlayer, heldItem, pos)) {
			return InteractionResult.FAIL;
		}

		boolean places = usesPlacementTarget(heldItem);
		if (places && isBlockedPlacement(serverPlayer, new UseOnContext(serverPlayer, hand, hitResult))) {
			this.handleDenyItemUse(serverPlayer);
			return InteractionResult.FAIL;
		}

		boolean clickedDenied = this.claimManager.canBuild(serverPlayer, pos) == PermissionResult.DENIED
			|| isOtherChestHalfDenied(serverPlayer, pos, level.getBlockState(pos));
		return switch (ProtectionRules.click(clickedDenied, places, serverPlayer.isSecondaryUseActive())) {
			case ALLOW -> InteractionResult.PASS;
			case ITEM_ONLY -> useHeldItemOnly(serverPlayer, hand, heldItem, hitResult);
			case DENY -> {
				this.handleDenyItemUse(serverPlayer);
				yield InteractionResult.FAIL;
			}
		};
	}

	private static InteractionResult useHeldItemOnly(ServerPlayer player, net.minecraft.world.InteractionHand hand, ItemStack heldItem,
		BlockHitResult hitResult) {
		int count = heldItem.getCount();
		InteractionResult result = heldItem.useOn(new UseOnContext(player, hand, hitResult));
		if (player.hasInfiniteMaterials()) {
			heldItem.setCount(count);
		}
		// PASS would let vanilla go on to use the clicked block.
		return result.consumesAction() ? result : InteractionResult.FAIL;
	}

	private InteractionResult onUseItem(Player player, Level level, net.minecraft.world.InteractionHand hand) {
		ItemStack heldItem = player.getItemInHand(hand);
		if (hand != net.minecraft.world.InteractionHand.MAIN_HAND || !this.claimWandHandler.isClaimWand(heldItem)) {
			if (player instanceof ServerPlayer serverPlayer && isBlockedBucketFill(serverPlayer, heldItem)) {
				this.handleDenyItemUse(serverPlayer);
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		}

		// UseItemCallback fires when the right-click produces no consumed block interaction.
		// For vanilla items like the golden hoe, the client sends both ServerboundUseItemOnPacket
		// (for blocks within reach) AND ServerboundUseItemPacket as a fallback when the block
		// interaction returns PASS — so this callback can fire even when a block IS within reach.
		// Guard against double-processing by skipping if a block is within the player's vanilla
		// interaction range; onUseBlock already handled that case.
		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
			return InteractionResult.SUCCESS;
		}

		double vanillaReach = player.blockInteractionRange();
		HitResult vanillaHit = player.pick(vanillaReach, 0.0F, false);
		if (vanillaHit.getType() == HitResult.Type.BLOCK) {
			// Block is within vanilla reach — onUseBlock already handled this click.
			return InteractionResult.SUCCESS;
		}

		int range = this.claimManager.getGameplayConfig().effectiveWandSelectionRange();
		var target = WandRaycast.findTarget(serverPlayer, range);
		if (target.isPresent()) {
			InteractionResult result = this.claimWandHandler.handleUseOn(serverPlayer, (net.minecraft.server.level.ServerLevel) level, target.get());
			if (result == InteractionResult.SUCCESS) {
				this.claimVisualizationManager.refreshPlayer(serverPlayer);
			}
		}

		// Always consume to prevent vanilla golden hoe behaviour when holding the wand.
		return InteractionResult.SUCCESS;
	}

	private InteractionResult onUseEntity(Player player, Level level, net.minecraft.world.InteractionHand hand, net.minecraft.world.entity.Entity entity,
		EntityHitResult hitResult) {
		if (hand != net.minecraft.world.InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}

		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
			return InteractionResult.PASS;
		}

		if (this.rideableEntityClassifier.isRideable(entity) && this.claimManager.canBuild(serverPlayer, entity.blockPosition()) == PermissionResult.DENIED) {
			this.sendBlockedMessage(serverPlayer);
			return InteractionResult.FAIL;
		}

		return InteractionResult.PASS;
	}

	private InteractionResult onUseItemOnBlock(UseOnContext context) {
		if (context.getLevel().isClientSide() || !(context.getPlayer() instanceof ServerPlayer player)) {
			return null;
		}

		if (this.claimWandHandler.isClaimWand(context.getItemInHand())) {
			return InteractionResult.FAIL;
		}

		if (isBlockedItemUse(player, context)) {
			this.handleDenyItemUse(player);
			return InteractionResult.FAIL;
		}

		return null;
	}

	/** Finds the fluid or powder snow an empty bucket would pick up, with the same ray vanilla uses. */
	private boolean isBlockedBucketFill(ServerPlayer player, ItemStack heldItem) {
		if (!heldItem.is(Items.BUCKET)) {
			return false;
		}

		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(player.blockInteractionRange()));
		BlockHitResult hit = player.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, player));
		return hit.getType() == HitResult.Type.BLOCK && this.claimManager.canBuild(player, hit.getBlockPos()) == PermissionResult.DENIED;
	}

	private boolean isBlockedItemUse(ServerPlayer player, UseOnContext context) {
		BlockPos clickedPos = context.getClickedPos();
		if (usesPlacementTarget(context.getItemInHand())) {
			return isBlockedPlacement(player, context);
		}

		return this.claimManager.canBuild(player, clickedPos) == PermissionResult.DENIED;
	}

	private boolean isBlockedPlacement(ServerPlayer player, UseOnContext context) {
		BlockPos targetPos = resolveInteractionTarget(context);
		if (this.claimManager.canBuild(player, targetPos) == PermissionResult.DENIED) {
			return true;
		}

		// A bed also fills the block next to the one it is placed on.
		if (context.getItemInHand().getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof BedBlock) {
			BlockPos headPos = targetPos.relative(context.getHorizontalDirection());
			return this.claimManager.canBuild(player, headPos) == PermissionResult.DENIED;
		}
		if (context.getItemInHand().getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ChestBlock chest) {
			return isOtherChestHalfDenied(player, targetPos, chest.getStateForPlacement(new BlockPlaceContext(context)));
		}
		return false;
	}

	/** Either half of a double chest gives access to all of it, so both must be allowed. */
	private boolean isOtherChestHalfDenied(ServerPlayer player, BlockPos pos, BlockState state) {
		return state != null
			&& state.getBlock() instanceof ChestBlock
			&& state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
			&& this.claimManager.canBuild(player, ChestBlock.getConnectedBlockPos(pos, state)) == PermissionResult.DENIED;
	}

	private static BlockPos resolveInteractionTarget(UseOnContext context) {
		if (context.getItemInHand().getItem() instanceof BlockItem) {
			return new BlockPlaceContext(context).getClickedPos();
		}

		if (context.getItemInHand().getItem() instanceof BucketItem) {
			return context.getClickedPos().relative(context.getClickedFace());
		}

		return context.getClickedPos();
	}

	private static boolean usesPlacementTarget(ItemStack heldItem) {
		return heldItem.getItem() instanceof BlockItem || heldItem.getItem() instanceof BucketItem;
	}

	private void sendBlockedMessage(ServerPlayer player) {
		if (this.refusals.shouldSend(player.getUUID(), PlayerMessages.blocked())) {
			FabricChat.send(player, PlayerMessages.blocked());
		}
	}

	public static void denyItemUse(ServerPlayer player) {
		if (instance != null) {
			instance.handleDenyItemUse(player);
		}
	}

	private void handleDenyItemUse(ServerPlayer player) {
		this.sendBlockedMessage(player);
		player.containerMenu.sendAllDataToRemote();
		if (player.containerMenu != player.inventoryMenu) {
			player.inventoryMenu.sendAllDataToRemote();
		}
	}
}
