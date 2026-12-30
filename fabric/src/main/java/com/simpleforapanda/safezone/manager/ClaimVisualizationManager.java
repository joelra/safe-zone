package com.simpleforapanda.safezone.manager;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.data.PermissionResult;
import com.simpleforapanda.safezone.item.ClaimWandHandler;
import com.simpleforapanda.safezone.manager.ClaimOutline.Area;
import com.simpleforapanda.safezone.manager.ClaimOutline.Color;
import com.simpleforapanda.safezone.text.FabricChat;
import com.simpleforapanda.safezone.text.PlayerMessages;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ClaimVisualizationManager {
	private final ClaimManager claimManager;
	private final ClaimWandHandler claimWandHandler;
	private final Map<UUID, FabricLineOutline> lines = new HashMap<>();
	private final Map<UUID, ConfirmedClaim> activeConfirmations = new HashMap<>();
	private final FabricBlockOutlines blocks = new FabricBlockOutlines();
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
			refreshPlayer(player);
		}
	}

	public void clearPlayer(ServerPlayer player) {
		this.activeConfirmations.remove(player.getUUID());
		this.choosingCorner.remove(player.getUUID());
		showOutline(player, List.of(), player.blockPosition(), BlockOutline.CHANGES_ONLY);
	}

	/**
	 * Resends the player's ghost blocks on the next pass. Call this when the player touches a
	 * block, because the server then sends them the real block and wipes any marker there.
	 */
	public void requestRedraw(ServerPlayer player) {
		this.blocks.requestRedraw(player);
	}

	public void refreshPlayer(ServerPlayer player) {
		refreshPlayer(player, BlockOutline.CHANGES_ONLY);
	}

	private void refreshPlayer(ServerPlayer player, long pass) {
		BlockPos focus = player.blockPosition();
		List<Area> areas = new ArrayList<>();
		Component overlayMessage = null;
		boolean wandInMainHand = this.claimWandHandler.isClaimWand(player.getMainHandItem());
		boolean wandInOffhand = this.claimWandHandler.isClaimWand(player.getOffhandItem());
		boolean holdingWand = wandInMainHand || wandInOffhand;

		if (!wandInMainHand) {
			this.claimWandHandler.cancelIfNoLongerHoldingWand(player);
		}

		if (!holdingWand) {
			if (this.claimManager.isClaimShowEnabled(player.getUUID()) && player.level().dimension() == net.minecraft.world.level.Level.OVERWORLD) {
				addAlwaysShowOutlines(areas, player);
			}
			showOutline(player, areas, focus, pass);
			return;
		}

		var gameplayConfig = this.claimManager.getGameplayConfig();

		// Consume any just-completed claim so it shows immediately for wandConfirmDisplaySeconds
		this.claimWandHandler.takeConfirmation(player.getUUID()).ifPresent(claim ->
			this.activeConfirmations.put(player.getUUID(),
				new ConfirmedClaim(claim, System.currentTimeMillis() + gameplayConfig.wandConfirmDisplayMillis())));

		int selectionRange = gameplayConfig.effectiveWandSelectionRange();
		BlockPos lookTarget = resolvePreviewTarget(player, selectionRange);

		ServerLevel level = (ServerLevel) player.level();
		BlockPos playerPos = player.blockPosition();
		var resizeState = this.claimWandHandler.getResizeState(player.getUUID());
		var selectedFirstCorner = this.claimWandHandler.getFirstCorner(player.getUUID());
		if (resizeState.isPresent()) {
			var validation = this.claimManager.validateResizedClaim(resizeState.get().claimId(), player.level(), player.getUUID(),
				resizeState.get().fixedCorner(), lookTarget);
			focus = lookTarget;
			addSelection(areas, resizeState.get().fixedCorner(), lookTarget, validation.conflictingClaim());
			overlayMessage = buildResizePreviewMessage(resizeState.get(), lookTarget, validation);
		} else if (selectedFirstCorner.isPresent()) {
			var validation = this.claimManager.validateNewClaim(player.level(), player.getUUID(), selectedFirstCorner.get(), lookTarget);
			focus = lookTarget;
			addSelection(areas, selectedFirstCorner.get(), lookTarget, validation.conflictingClaim());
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
				areas.add(area(claim.get(), pendingRemoval ? Color.BLOCKED : permissionColor(permission)));
				overlayMessage = buildClaimOverlay(claim.get(), permission, pendingRemoval);
			}

			if (this.claimManager.isClaimShowEnabled(player.getUUID()) && level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
				addAlwaysShowOutlines(areas, player);
			}
		}

		showOutline(player, areas, focus, pass);
		if (overlayMessage != null) {
			player.connection.send(new ClientboundSetActionBarTextPacket(overlayMessage));
		}
	}

	private void addAlwaysShowOutlines(List<Area> areas, ServerPlayer player) {
		for (ClaimData claim : this.claimManager.getClaimsForOwner(player.getUUID())) {
			areas.add(area(claim, Color.OWNER));
		}
		for (ClaimData claim : this.claimManager.getClaimsTrustedFor(player.getUUID())) {
			areas.add(area(claim, Color.TRUSTED));
		}
	}

	private static void addSelection(List<Area> areas, BlockPos fixedCorner, BlockPos otherCorner, ClaimData conflictingClaim) {
		areas.add(new Area(fixedCorner.getX(), fixedCorner.getZ(), otherCorner.getX(), otherCorner.getZ(), Color.SELECTION));
		if (conflictingClaim != null) {
			areas.add(area(conflictingClaim, Color.BLOCKED));
		}
	}

	private static Area area(ClaimData claim, Color color) {
		return new Area(claim.getMinX(), claim.getMinZ(), claim.getMaxX(), claim.getMaxZ(), color);
	}

	/** Draws the areas in the configured style, and removes any outline left in the other one. */
	private void showOutline(ServerPlayer player, List<Area> areas, BlockPos focus, long pass) {
		GameplayConfig config = this.claimManager.getGameplayConfig();
		this.blocks.update(player, config.usesBlockOutlines() ? areas : List.of(), focus, config.wandOutlineStep, pass);
		showLines(player, config.usesBlockOutlines() ? List.of() : areas);
	}

	private void showLines(ServerPlayer player, List<Area> areas) {
		FabricLineOutline outline = this.lines.get(player.getUUID());
		if (outline != null && !outline.isFor(player)) {
			outline.clear(player);
			this.lines.remove(player.getUUID());
			outline = null;
		}
		if (outline == null) {
			if (areas.isEmpty()) {
				return;
			}
			outline = new FabricLineOutline(player);
			this.lines.put(player.getUUID(), outline);
		}
		outline.update(areas);
		if (outline.isEmpty()) {
			this.lines.remove(player.getUUID());
		}
	}

	/** The glowing lines the player currently sees, for tests. */
	public Set<ClaimOutline.Segment> shownLines(ServerPlayer player) {
		FabricLineOutline outline = this.lines.get(player.getUUID());
		return outline == null ? Set.of() : outline.segments();
	}

	/** The ghost blocks the player currently sees, for tests. */
	public Set<BlockPos> shownBlocks(ServerPlayer player) {
		return this.blocks.positions(player);
	}

	/** The height glowing lines are drawn at in this column, for tests. */
	public static int surfaceTop(ServerLevel level, int x, int z) {
		return ClaimOutline.surfaceTop(new FabricLineOutline.LevelTerrain(level), x, z);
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

	private static Color permissionColor(PermissionResult permission) {
		return switch (permission) {
			case OWNER -> Color.OWNER;
			case TRUSTED -> Color.TRUSTED;
			case ADMIN_BYPASS -> Color.ADMIN;
			case DENIED -> Color.BLOCKED;
		};
	}

	private record ConfirmedClaim(ClaimData claim, long expiresAt) {
	}
}
