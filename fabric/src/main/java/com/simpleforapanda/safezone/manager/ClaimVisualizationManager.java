package com.simpleforapanda.safezone.manager;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.PermissionResult;
import com.simpleforapanda.safezone.item.ClaimWandHandler;
import com.simpleforapanda.safezone.text.FabricChat;
import com.simpleforapanda.safezone.text.PlayerMessages;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ClaimVisualizationManager {
	private static final int LOCAL_VERTICAL_SEARCH = 6;

	private static final BlockState PREVIEW_CORNER = Blocks.GOLD_BLOCK.defaultBlockState();
	// Colored blocks were flattened into ColorCollection accessors in 26.2; older versions use named fields.
	//? if >=26.2 {
	private static final BlockState PREVIEW_EDGE = Blocks.STAINED_GLASS.yellow().defaultBlockState();
	private static final BlockState OWNER_EDGE = Blocks.STAINED_GLASS.lime().defaultBlockState();
	private static final BlockState TRUSTED_EDGE = Blocks.STAINED_GLASS.lightBlue().defaultBlockState();
	private static final BlockState BLOCKED_EDGE = Blocks.STAINED_GLASS.red().defaultBlockState();
	private static final BlockState ADMIN_EDGE = Blocks.STAINED_GLASS.orange().defaultBlockState();
	//?} else {
	/*private static final BlockState PREVIEW_EDGE = Blocks.YELLOW_STAINED_GLASS.defaultBlockState();
	private static final BlockState OWNER_EDGE = Blocks.LIME_STAINED_GLASS.defaultBlockState();
	private static final BlockState TRUSTED_EDGE = Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
	private static final BlockState BLOCKED_EDGE = Blocks.RED_STAINED_GLASS.defaultBlockState();
	private static final BlockState ADMIN_EDGE = Blocks.ORANGE_STAINED_GLASS.defaultBlockState();
	*///?}

	private final ClaimManager claimManager;
	private final ClaimWandHandler claimWandHandler;
	private final Map<UUID, Map<BlockPos, BlockState>> activePreviews = new HashMap<>();
	private final Map<UUID, ConfirmedClaim> activeConfirmations = new HashMap<>();
	private final Set<UUID> redrawRequests = new HashSet<>();
	private final Set<UUID> choosingCorner = new HashSet<>();
	private long pass;

	public ClaimVisualizationManager(ClaimManager claimManager, ClaimWandHandler claimWandHandler) {
		this.claimManager = claimManager;
		this.claimWandHandler = claimWandHandler;
	}

	public void tick(MinecraftServer server) {
		if (server.getTickCount() % ClaimOutline.REFRESH_TICKS == 0) {
			this.pass++;
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				refreshPlayer(player, this.pass);
			}
		} else if (server.getTickCount() % ClaimOutline.SELECTION_REFRESH_TICKS == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				refreshSelection(player);
			}
		}
	}

	/** Keeps the outline close to the player's aim between passes, while they choose a corner. */
	private void refreshSelection(ServerPlayer player) {
		boolean choosing = this.claimWandHandler.isChoosingCorner(player.getUUID());
		boolean wasChoosing = choosing
			? !this.choosingCorner.add(player.getUUID())
			: this.choosingCorner.remove(player.getUUID());
		// One more refresh after they finish or cancel, so the preview does not linger.
		if (choosing || wasChoosing) {
			refreshPlayer(player, ClaimOutline.CHANGES_ONLY);
		}
	}

	public void clearPlayer(ServerPlayer player) {
		this.activeConfirmations.remove(player.getUUID());
		this.choosingCorner.remove(player.getUUID());
		applyPreview(player, Map.of(), ClaimOutline.CHANGES_ONLY);
	}

	/**
	 * Resends the player's whole outline on the next pass. Call this when the player touches a
	 * block, because the server then sends them the real block and wipes any marker there.
	 */
	public void requestRedraw(ServerPlayer player) {
		if (this.activePreviews.containsKey(player.getUUID())) {
			this.redrawRequests.add(player.getUUID());
		}
	}

	public void refreshPlayer(ServerPlayer player) {
		refreshPlayer(player, ClaimOutline.CHANGES_ONLY);
	}

	private void refreshPlayer(ServerPlayer player, long pass) {
		Map<BlockPos, BlockState> desiredPreview = new HashMap<>();
		Component overlayMessage = null;
		boolean wandInMainHand = this.claimWandHandler.isClaimWand(player.getMainHandItem());
		boolean wandInOffhand = this.claimWandHandler.isClaimWand(player.getOffhandItem());
		boolean holdingWand = wandInMainHand || wandInOffhand;

		if (!wandInMainHand) {
			this.claimWandHandler.cancelIfNoLongerHoldingWand(player);
		}

		if (!holdingWand) {
			if (this.claimManager.isClaimShowEnabled(player.getUUID()) && player.level().dimension() == net.minecraft.world.level.Level.OVERWORLD) {
				addAlwaysShowOutlines(desiredPreview, player, (ServerLevel) player.level());
			}
			applyPreview(player, desiredPreview, pass);
			return;
		}

		var gameplayConfig = this.claimManager.getGameplayConfig();

		// Consume any just-completed claim so it shows immediately for wandConfirmDisplaySeconds
		this.claimWandHandler.takeConfirmation(player.getUUID()).ifPresent(claim ->
			this.activeConfirmations.put(player.getUUID(),
				new ConfirmedClaim(claim, System.currentTimeMillis() + gameplayConfig.wandConfirmDisplayMillis())));

		int selectionRange = gameplayConfig.effectiveWandSelectionRange();
		int outlineStep = gameplayConfig.wandOutlineStep;
		BlockPos lookTarget = resolvePreviewTarget(player, selectionRange);

		ServerLevel level = (ServerLevel) player.level();
		BlockPos playerPos = player.blockPosition();
		var resizeState = this.claimWandHandler.getResizeState(player.getUUID());
		var selectedFirstCorner = this.claimWandHandler.getFirstCorner(player.getUUID());
		if (resizeState.isPresent()) {
			var validation = this.claimManager.validateResizedClaim(resizeState.get().claimId(), player.level(), player.getUUID(),
				resizeState.get().fixedCorner(), lookTarget);
			PreviewContext resizeContext = createPreviewContext(player, lookTarget);
			addPreview(desiredPreview,
				resizeState.get().fixedCorner(),
				lookTarget,
				PREVIEW_EDGE,
				PREVIEW_CORNER,
				level,
				resizeContext,
				outlineStep);
			addConflictingClaimPreview(desiredPreview, validation.conflictingClaim(), level, resizeContext, outlineStep);
			overlayMessage = buildResizePreviewMessage(resizeState.get(), lookTarget, validation);
		} else if (selectedFirstCorner.isPresent()) {
			var validation = this.claimManager.validateNewClaim(player.level(), player.getUUID(), selectedFirstCorner.get(), lookTarget);
			PreviewContext selectionContext = createPreviewContext(player, lookTarget);
			addPreview(desiredPreview,
				selectedFirstCorner.get(),
				lookTarget,
				PREVIEW_EDGE,
				PREVIEW_CORNER,
				level,
				selectionContext,
				outlineStep);
			addConflictingClaimPreview(desiredPreview, validation.conflictingClaim(), level, selectionContext, outlineStep);
			overlayMessage = buildPreviewMessage(selectedFirstCorner.get(), lookTarget, validation);
		} else {
			// Check active confirmation first (just created/resized a claim)
			ConfirmedClaim confirmation = this.activeConfirmations.get(player.getUUID());
			if (confirmation != null && System.currentTimeMillis() > confirmation.expiresAt()) {
				this.activeConfirmations.remove(player.getUUID());
				confirmation = null;
			}

			var claim = confirmation != null
				? java.util.Optional.of(confirmation.claim())
				: this.claimManager.getClaimAt(level, playerPos);

			// Fall back to the block the player is looking at (covers post-creation and wand-inspection)
			if (claim.isEmpty()) {
				claim = this.claimManager.getClaimAt(level, lookTarget);
			}

			if (claim.isPresent()) {
				// Use playerPos for the context anchor so corner heights are stable as the player looks around
				PreviewContext context = createPreviewContext(player, playerPos);
				// Check permission directly on the claim rather than via position lookup so the color
				// is correct even when the player is outside the claim boundary looking at it.
				boolean adminBypass = ClaimManager.isAdmin(player);
				PermissionResult permission = this.claimManager.getPermission(claim.get(), player.getUUID(), adminBypass);
				if (confirmation != null) {
					// Player just claimed this — they own it regardless of standing position
					permission = PermissionResult.OWNER;
				}
				boolean pendingRemoval = permission == PermissionResult.OWNER
					&& this.claimWandHandler.isPendingRemoval(player.getUUID(), claim.get().claimId);
				addPreview(desiredPreview,
					new BlockPos(claim.get().getMinX(), playerPos.getY(), claim.get().getMinZ()),
					new BlockPos(claim.get().getMaxX(), playerPos.getY(), claim.get().getMaxZ()),
					pendingRemoval ? BLOCKED_EDGE : permissionEdge(permission),
					PREVIEW_CORNER,
					level,
					context,
					outlineStep);
				overlayMessage = buildClaimOverlay(claim.get(), permission, pendingRemoval);
			}

			if (this.claimManager.isClaimShowEnabled(player.getUUID()) && level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
				addAlwaysShowOutlines(desiredPreview, player, level);
			}
		}

		applyPreview(player, desiredPreview, pass);
		if (overlayMessage != null) {
			player.connection.send(new ClientboundSetActionBarTextPacket(overlayMessage));
		}
	}

	private void addAlwaysShowOutlines(Map<BlockPos, BlockState> desiredPreview, ServerPlayer player, ServerLevel level) {
		int outlineStep = this.claimManager.getGameplayConfig().wandOutlineStep;
		BlockPos playerPos = player.blockPosition();
		PreviewContext context = createPreviewContext(player, playerPos);
		for (ClaimData claim : this.claimManager.getClaimsForOwner(player.getUUID())) {
			addPreview(desiredPreview,
				new BlockPos(claim.getMinX(), playerPos.getY(), claim.getMinZ()),
				new BlockPos(claim.getMaxX(), playerPos.getY(), claim.getMaxZ()),
				OWNER_EDGE,
				PREVIEW_CORNER,
				level,
				context,
				outlineStep);
		}
		for (ClaimData claim : this.claimManager.getClaimsTrustedFor(player.getUUID())) {
			addPreview(desiredPreview,
				new BlockPos(claim.getMinX(), playerPos.getY(), claim.getMinZ()),
				new BlockPos(claim.getMaxX(), playerPos.getY(), claim.getMaxZ()),
				TRUSTED_EDGE,
				PREVIEW_CORNER,
				level,
				context,
				outlineStep);
		}
	}

	/** Markers are spaced from {@code firstCorner}, so pass the corner that is not moving first. */
	private static void addPreview(Map<BlockPos, BlockState> desiredPreview, BlockPos firstCorner, BlockPos secondCorner,
		BlockState edgeState, BlockState cornerState, ServerLevel level, PreviewContext context, int maxOutlineStep) {
		ClaimOutline.forEachMarker(firstCorner.getX(), secondCorner.getX(), firstCorner.getZ(), secondCorner.getZ(), maxOutlineStep,
			context.viewerX(), context.viewerZ(),
			(x, z, corner) -> addMarker(desiredPreview, level, context, x, z, corner ? cornerState : edgeState));
	}

	private static void addMarker(Map<BlockPos, BlockState> desiredPreview, ServerLevel level, PreviewContext context,
		int x, int z, BlockState state) {
		if (!level.hasChunk(x >> 4, z >> 4)) {
			return; // Never load chunks just to draw an outline.
		}
		BlockPos anchorPos = resolveAnchor(level, context, x, z);
		if (anchorPos != null) {
			desiredPreview.put(anchorPos, state);
		}
	}

	private static void addConflictingClaimPreview(Map<BlockPos, BlockState> desiredPreview, ClaimData conflictingClaim,
		ServerLevel level, PreviewContext context, int maxOutlineStep) {
		if (conflictingClaim == null) {
			return;
		}

		addPreview(desiredPreview,
			new BlockPos(conflictingClaim.getMinX(), context.referenceY(), conflictingClaim.getMinZ()),
			new BlockPos(conflictingClaim.getMaxX(), context.referenceY(), conflictingClaim.getMaxZ()),
			BLOCKED_EDGE,
			BLOCKED_EDGE,
			level,
			context,
			maxOutlineStep);
	}

	private void applyPreview(ServerPlayer player, Map<BlockPos, BlockState> desiredPreview, long pass) {
		Map<BlockPos, BlockState> previousPreview = this.activePreviews.getOrDefault(player.getUUID(), Map.of());

		Map<BlockPos, BlockState> changes = new HashMap<>();
		ClaimOutline.sendUpdates(previousPreview, desiredPreview, pass,
			pos -> ClaimOutline.resendGroup(pos.getX(), pos.getZ()), this.redrawRequests.remove(player.getUUID()),
			pos -> {
				// Clients forget markers in unloaded chunks, so there is nothing to restore there.
				if (((ServerLevel) player.level()).hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
					changes.put(pos, player.level().getBlockState(pos));
				}
			},
			changes::put);
		BlockChangePackets.group(changes).forEach(player.connection::send);

		if (desiredPreview.isEmpty()) {
			this.activePreviews.remove(player.getUUID());
		} else {
			this.activePreviews.put(player.getUUID(), new HashMap<>(desiredPreview));
		}
	}

	private Component buildPreviewMessage(BlockPos firstCorner, BlockPos secondCorner, ClaimValidationResult validation) {
		return FabricChat.component(PlayerMessages.newAreaPreview(ClaimManager.coordinates(firstCorner),
			ClaimManager.coordinates(secondCorner), validation, this.claimManager.getGameplayConfig()));
	}

	private Component buildResizePreviewMessage(ClaimWandHandler.ResizeState resizeState, BlockPos newCorner,
		ClaimValidationResult validation) {
		return FabricChat.component(PlayerMessages.resizePreview(
			this.claimManager.getClaim(resizeState.claimId()).map(ClaimData::displayName).orElse(resizeState.claimId()),
			ClaimManager.coordinates(resizeState.fixedCorner()),
			ClaimManager.coordinates(newCorner), validation, this.claimManager.getGameplayConfig()));
	}

	private static Component buildClaimOverlay(ClaimData claim, PermissionResult permission, boolean pendingRemoval) {
		return FabricChat.component(PlayerMessages.claimOverlay(claim, permission, pendingRemoval));
	}

	private static BlockPos resolvePreviewTarget(ServerPlayer player, int rangeBlocks) {
		return WandRaycast.findTarget(player, rangeBlocks).orElseGet(player::blockPosition);
	}

	private static PreviewContext createPreviewContext(ServerPlayer player, BlockPos focusPos) {
		ServerLevel level = (ServerLevel) player.level();
		return new PreviewContext(shouldUseSurfaceAnchors(level, player, focusPos), focusPos.getY(),
			player.getBlockX(), player.getBlockZ());
	}

	private static boolean shouldUseSurfaceAnchors(ServerLevel level, ServerPlayer player, BlockPos focusPos) {
		if (level.canSeeSky(player.blockPosition().above()) || level.canSeeSky(focusPos.above())) {
			return true;
		}

		int surfaceAnchorY = getSurfaceAnchorY(level, player.getBlockX(), player.getBlockZ());
		return surfaceAnchorY >= level.getMinY() && player.getY() >= surfaceAnchorY + 4;
	}

	private static BlockPos resolveAnchor(ServerLevel level, PreviewContext context, int x, int z) {
		if (context.useSurfaceAnchors()) {
			int surfaceY = getSurfaceAnchorY(level, x, z);
			if (surfaceY < level.getMinY()) {
				return null;
			}
			return resolveVisiblePreviewPos(level, new BlockPos(x, surfaceY, z));
		}

		int baseY = Math.max(level.getMinY(), Math.min(context.referenceY(), level.getMaxY() - 1));
		for (int offset = 0; offset <= LOCAL_VERTICAL_SEARCH; offset++) {
			int belowY = baseY - offset;
			if (belowY >= level.getMinY()) {
				BlockPos belowPos = new BlockPos(x, belowY, z);
				if (isSolidAnchor(level, belowPos)) {
					return resolveVisiblePreviewPos(level, belowPos);
				}
			}

			if (offset == 0) {
				continue;
			}

			int aboveY = baseY + offset;
			if (aboveY < level.getMaxY()) {
				BlockPos abovePos = new BlockPos(x, aboveY, z);
				if (isSolidAnchor(level, abovePos)) {
					return resolveVisiblePreviewPos(level, abovePos);
				}
			}
		}

		return null;
	}

	private static BlockPos resolveVisiblePreviewPos(ServerLevel level, BlockPos supportPos) {
		BlockPos coverPos = supportPos.above();
		if (coverPos.getY() >= level.getMaxY()) {
			return supportPos;
		}

		BlockState coverState = level.getBlockState(coverPos);
		if (isSnowCover(coverState)) {
			return coverPos;
		}

		return supportPos;
	}

	private static boolean isSnowCover(BlockState state) {
		return state.is(Blocks.SNOW);
	}

	private static int getSurfaceAnchorY(ServerLevel level, int x, int z) {
		int height = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
		return Math.max(height, level.getMinY() - 1);
	}

	private static boolean isSolidAnchor(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return !state.isAir() && state.isSolidRender() && state.isFaceSturdy(level, pos, Direction.UP);
	}

	private static BlockState permissionEdge(PermissionResult permission) {
		return switch (permission) {
			case OWNER -> OWNER_EDGE;
			case TRUSTED -> TRUSTED_EDGE;
			case ADMIN_BYPASS -> ADMIN_EDGE;
			case DENIED -> BLOCKED_EDGE;
		};
	}

	private record PreviewContext(boolean useSurfaceAnchors, int referenceY, int viewerX, int viewerZ) {
	}

	private record ConfirmedClaim(ClaimData claim, long expiresAt) {
	}
}
