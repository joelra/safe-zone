package com.simpleforapanda.safezone.paper.listener;

import com.simpleforapanda.safezone.data.ClaimCoordinates;
import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.PermissionResult;
import com.simpleforapanda.safezone.data.SafeZoneConfig;
import com.simpleforapanda.safezone.manager.ClaimOutline;
import com.simpleforapanda.safezone.manager.ClaimValidationResult;
import com.simpleforapanda.safezone.paper.runtime.PaperClaimStore;
import com.simpleforapanda.safezone.paper.runtime.PaperRuntime;
import com.simpleforapanda.safezone.paper.text.PaperChat;
import com.simpleforapanda.safezone.text.ChatLine;
import com.simpleforapanda.safezone.text.PlayerMessages;
import io.papermc.paper.math.Position;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;


public final class PaperClaimVisualizationService implements Listener {
	private static final int LOCAL_VERTICAL_SEARCH = 6;

	private static final BlockData PREVIEW_EDGE = Material.YELLOW_STAINED_GLASS.createBlockData();
	private static final BlockData PREVIEW_CORNER = Material.GOLD_BLOCK.createBlockData();
	private static final BlockData OWNER_EDGE = Material.LIME_STAINED_GLASS.createBlockData();
	private static final BlockData TRUSTED_EDGE = Material.LIGHT_BLUE_STAINED_GLASS.createBlockData();
	private static final BlockData BLOCKED_EDGE = Material.RED_STAINED_GLASS.createBlockData();
	private static final BlockData ADMIN_EDGE = Material.ORANGE_STAINED_GLASS.createBlockData();

	private final JavaPlugin plugin;
	private final PaperRuntime runtime;
	private final PaperClaimWandState wandState;
	private final Map<UUID, Map<PreviewBlockPos, BlockData>> activePreviews = new ConcurrentHashMap<>();
	private final Map<UUID, ConfirmedClaim> activeConfirmations = new ConcurrentHashMap<>();
	private final Set<UUID> redrawRequests = ConcurrentHashMap.newKeySet();
	private final Set<UUID> choosingCorner = ConcurrentHashMap.newKeySet();
	private int ticks;
	private long pass;
	private BukkitTask task;

	public PaperClaimVisualizationService(JavaPlugin plugin, PaperRuntime runtime, PaperClaimWandState wandState) {
		this.plugin = plugin;
		this.runtime = runtime;
		this.wandState = wandState;
	}

	public void start() {
		if (this.task != null) {
			return;
		}
		this.task = Bukkit.getScheduler().runTaskTimer(this.plugin, this::tick,
			ClaimOutline.SELECTION_REFRESH_TICKS, ClaimOutline.SELECTION_REFRESH_TICKS);
	}

	public void stop() {
		if (this.task != null) {
			this.task.cancel();
			this.task = null;
		}
		clearAll();
	}

	public void clearAll() {
		for (Player player : Bukkit.getOnlinePlayers()) {
			clearPlayer(player);
		}
		this.activePreviews.clear();
		this.activeConfirmations.clear();
		this.choosingCorner.clear();
	}

	public void clearPlayer(Player player) {
		this.activeConfirmations.remove(player.getUniqueId());
		this.choosingCorner.remove(player.getUniqueId());
		applyPreview(player, Map.of(), ClaimOutline.CHANGES_ONLY);
	}

	@EventHandler
	public void onPlayerQuit(PlayerQuitEvent event) {
		UUID playerId = event.getPlayer().getUniqueId();
		this.activePreviews.remove(playerId);
		this.activeConfirmations.remove(playerId);
		this.redrawRequests.remove(playerId);
		this.choosingCorner.remove(playerId);
	}

	// Touching a block makes the server resend it, which wipes an outline marker at that spot,
	// so the whole outline is resent on the next pass. This applies to denied actions too.
	@EventHandler(priority = EventPriority.MONITOR)
	public void onPlayerInteract(PlayerInteractEvent event) {
		requestRedraw(event.getPlayer());
	}

	@EventHandler(priority = EventPriority.MONITOR)
	public void onBlockBreak(BlockBreakEvent event) {
		requestRedraw(event.getPlayer());
	}

	private void requestRedraw(Player player) {
		if (this.activePreviews.containsKey(player.getUniqueId())) {
			this.redrawRequests.add(player.getUniqueId());
		}
	}

	private void tick() {
		SafeZoneConfig config = this.runtime.services().configService().current();
		PaperClaimStore claimStore = this.runtime.services().claimStore();
		this.ticks += ClaimOutline.SELECTION_REFRESH_TICKS;
		if (this.ticks % ClaimOutline.REFRESH_TICKS == 0) {
			this.ticks = 0;
			this.pass++;
			for (Player player : Bukkit.getOnlinePlayers()) {
				refreshPlayer(player, config, claimStore, this.pass);
			}
			return;
		}
		for (Player player : Bukkit.getOnlinePlayers()) {
			refreshSelection(player, config, claimStore);
		}
	}

	/** Keeps the outline close to the player's aim between passes, while they choose a corner. */
	private void refreshSelection(Player player, SafeZoneConfig config, PaperClaimStore claimStore) {
		boolean choosing = this.wandState.isChoosingCorner(player.getUniqueId());
		boolean wasChoosing = choosing
			? !this.choosingCorner.add(player.getUniqueId())
			: this.choosingCorner.remove(player.getUniqueId());
		// One more refresh after they finish or cancel, so the preview does not linger.
		if (choosing || wasChoosing) {
			refreshPlayer(player, config, claimStore, ClaimOutline.CHANGES_ONLY);
		}
	}

	public void refreshPlayer(Player player) {
		refreshPlayer(player, this.runtime.services().configService().current(), this.runtime.services().claimStore(),
			ClaimOutline.CHANGES_ONLY);
	}

	/** Markers are spaced from {@code firstCorner}, so pass the corner that is not moving first. */
	private static void addPreview(
		Map<PreviewBlockPos, BlockData> desiredPreview,
		ClaimCoordinates firstCorner,
		ClaimCoordinates secondCorner,
		BlockData edgeState,
		BlockData cornerState,
		World world,
		PreviewContext context,
		int maxOutlineStep
	) {
		ClaimOutline.forEachMarker(firstCorner.x(), secondCorner.x(), firstCorner.z(), secondCorner.z(), maxOutlineStep,
			context.viewerX(), context.viewerZ(),
			(x, z, corner) -> addMarker(desiredPreview, world, context, x, z, corner ? cornerState : edgeState));
	}

	private static void addMarker(
		Map<PreviewBlockPos, BlockData> desiredPreview,
		World world,
		PreviewContext context,
		int x,
		int z,
		BlockData state
	) {
		if (!world.isChunkLoaded(x >> 4, z >> 4)) {
			return; // Never load chunks just to draw an outline.
		}
		PreviewBlockPos anchorPos = resolveAnchor(world, context, x, z);
		if (anchorPos != null) {
			desiredPreview.put(anchorPos, state);
		}
	}

	private static void addConflictingClaimPreview(
		Map<PreviewBlockPos, BlockData> desiredPreview,
		ClaimData conflictingClaim,
		World world,
		PreviewContext context,
		int maxOutlineStep
	) {
		if (conflictingClaim == null) {
			return;
		}

		addPreview(desiredPreview,
			new ClaimCoordinates(conflictingClaim.getMinX(), context.referenceY(), conflictingClaim.getMinZ()),
			new ClaimCoordinates(conflictingClaim.getMaxX(), context.referenceY(), conflictingClaim.getMaxZ()),
			BLOCKED_EDGE,
			BLOCKED_EDGE,
			world,
			context,
			maxOutlineStep);
	}

	private void applyPreview(Player player, Map<PreviewBlockPos, BlockData> desiredPreview, long pass) {
		Map<PreviewBlockPos, BlockData> previousPreview = this.activePreviews.getOrDefault(player.getUniqueId(), Map.of());

		World world = player.getWorld();
		Map<Position, BlockData> changes = new HashMap<>();
		ClaimOutline.sendUpdates(previousPreview, desiredPreview, pass,
			pos -> ClaimOutline.resendGroup(pos.x(), pos.z()), this.redrawRequests.remove(player.getUniqueId()),
			pos -> {
				// Clients forget markers in unloaded chunks and other worlds, so there is nothing to restore there.
				if (world.getUID().equals(pos.worldId()) && world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) {
					changes.put(pos.toPosition(), world.getBlockAt(pos.x(), pos.y(), pos.z()).getBlockData());
				}
			},
			(pos, data) -> changes.put(pos.toPosition(), data));
		if (!changes.isEmpty()) {
			player.sendMultiBlockChange(changes); // Nearby changes share a packet.
		}

		if (desiredPreview.isEmpty()) {
			this.activePreviews.remove(player.getUniqueId());
		} else {
			this.activePreviews.put(player.getUniqueId(), new HashMap<>(desiredPreview));
		}
	}

	private static ClaimCoordinates resolvePreviewTarget(Player player, int rangeBlocks) {
		Block targetBlock = player.getTargetBlockExact(rangeBlocks);
		Block referenceBlock = targetBlock != null ? targetBlock : player.getLocation().getBlock();
		return new ClaimCoordinates(referenceBlock.getX(), referenceBlock.getY(), referenceBlock.getZ());
	}

	private static PreviewContext createPreviewContext(Player player, ClaimCoordinates focusPos) {
		return new PreviewContext(shouldUseSurfaceAnchors(player.getWorld(), player, focusPos), focusPos.y(),
			player.getLocation().getBlockX(), player.getLocation().getBlockZ());
	}

	private static boolean shouldUseSurfaceAnchors(World world, Player player, ClaimCoordinates focusPos) {
		int playerSurfaceY = getSurfaceAnchorY(world, player.getLocation().getBlockX(), player.getLocation().getBlockZ());
		if (playerSurfaceY >= world.getMinHeight() && player.getLocation().getBlockY() >= playerSurfaceY + 4) {
			return true;
		}

		int focusSurfaceY = getSurfaceAnchorY(world, focusPos.x(), focusPos.z());
		return focusSurfaceY >= world.getMinHeight() && focusPos.y() >= focusSurfaceY + 4;
	}

	private static PreviewBlockPos resolveAnchor(World world, PreviewContext context, int x, int z) {
		if (context.useSurfaceAnchors()) {
			int surfaceY = getSurfaceAnchorY(world, x, z);
			if (surfaceY < world.getMinHeight()) {
				return null;
			}
			return resolveVisiblePreviewPos(world, x, surfaceY, z);
		}

		int baseY = Math.max(world.getMinHeight(), Math.min(context.referenceY(), world.getMaxHeight() - 1));
		for (int offset = 0; offset <= LOCAL_VERTICAL_SEARCH; offset++) {
			int belowY = baseY - offset;
			if (belowY >= world.getMinHeight() && isSolidAnchor(world.getBlockAt(x, belowY, z))) {
				return resolveVisiblePreviewPos(world, x, belowY, z);
			}

			if (offset == 0) {
				continue;
			}

			int aboveY = baseY + offset;
			if (aboveY < world.getMaxHeight() && isSolidAnchor(world.getBlockAt(x, aboveY, z))) {
				return resolveVisiblePreviewPos(world, x, aboveY, z);
			}
		}

		return null;
	}

	private static PreviewBlockPos resolveVisiblePreviewPos(World world, int x, int supportY, int z) {
		int coverY = supportY + 1;
		if (coverY >= world.getMaxHeight()) {
			return new PreviewBlockPos(world.getUID(), x, supportY, z);
		}

		Block coverBlock = world.getBlockAt(x, coverY, z);
		if (isSnowCover(coverBlock)) {
			return new PreviewBlockPos(world.getUID(), x, coverY, z);
		}

		return new PreviewBlockPos(world.getUID(), x, supportY, z);
	}

	private static boolean isSnowCover(Block block) {
		return block.getType() == Material.SNOW;
	}

	private void refreshPlayer(Player player, SafeZoneConfig config, PaperClaimStore claimStore, long pass) {
		Map<PreviewBlockPos, BlockData> desiredPreview = new HashMap<>();
		ChatLine overlayMessage = null;
		boolean wandInMainHand = PaperClaimWandSupport.isClaimWand(player.getInventory().getItemInMainHand(), config.gameplay);
		boolean wandInOffhand = PaperClaimWandSupport.isClaimWand(player.getInventory().getItemInOffHand(), config.gameplay);
		boolean holdingWand = wandInMainHand || wandInOffhand;

		if (!wandInMainHand) {
			this.wandState.cancelIfNoLongerHoldingWand(player, config.gameplay);
		}

		if (!holdingWand) {
			if (claimStore.isClaimShowEnabled(player.getUniqueId()) && claimStore.isClaimWorld(player.getWorld())) {
				addAlwaysShowOutlines(desiredPreview, player, claimStore, config);
			}
			applyPreview(player, desiredPreview, pass);
			return;
		}

		// Consume any just-completed claim so it shows immediately for wandConfirmDisplaySeconds
		this.wandState.takeConfirmation(player.getUniqueId()).ifPresent(claim ->
			this.activeConfirmations.put(player.getUniqueId(),
				new ConfirmedClaim(claim, System.currentTimeMillis() + config.gameplay.wandConfirmDisplayMillis())));

		int selectionRange = config.gameplay.effectiveWandSelectionRange();
		int outlineStep = config.gameplay.wandOutlineStep;
		ClaimCoordinates lookTarget = resolvePreviewTarget(player, selectionRange);

		Optional<PaperClaimWandState.ResizeState> resizeState = this.wandState.getResizeState(player.getUniqueId());
		Optional<PaperClaimWandState.PendingSelection> firstSelection = this.wandState.getFirstCorner(player.getUniqueId());
		if (resizeState.isPresent()) {
			ClaimValidationResult validation = claimStore.validateResizedClaim(
				player.getWorld(),
				player.getUniqueId(),
				resizeState.get().claimId(),
				resizeState.get().fixedCorner(),
				lookTarget);
			PreviewContext resizeContext = createPreviewContext(player, lookTarget);
			addPreview(desiredPreview,
				resizeState.get().fixedCorner(),
				lookTarget,
				PREVIEW_EDGE,
				PREVIEW_CORNER,
				player.getWorld(),
				resizeContext,
				outlineStep);
			addConflictingClaimPreview(desiredPreview, validation.conflictingClaim(), player.getWorld(), resizeContext, outlineStep);
			overlayMessage = PlayerMessages.resizePreview(
				claimStore.getClaim(resizeState.get().claimId()).map(ClaimData::displayName).orElse(resizeState.get().claimId()),
				resizeState.get().fixedCorner(), lookTarget,
				validation, config.gameplay);
		} else if (firstSelection.isPresent()) {
			ClaimValidationResult validation = claimStore.validateNewClaim(
				player.getWorld(),
				player.getUniqueId(),
				firstSelection.get().corner(),
				lookTarget);
			PreviewContext selectionContext = createPreviewContext(player, lookTarget);
			addPreview(desiredPreview,
				firstSelection.get().corner(),
				lookTarget,
				PREVIEW_EDGE,
				PREVIEW_CORNER,
				player.getWorld(),
				selectionContext,
				outlineStep);
			addConflictingClaimPreview(desiredPreview, validation.conflictingClaim(), player.getWorld(), selectionContext, outlineStep);
			overlayMessage = PlayerMessages.newAreaPreview(firstSelection.get().corner(), lookTarget, validation, config.gameplay);
		} else {
			// Check active confirmation first (just created/resized a claim)
			ConfirmedClaim confirmation = this.activeConfirmations.get(player.getUniqueId());
			if (confirmation != null && System.currentTimeMillis() > confirmation.expiresAt()) {
				this.activeConfirmations.remove(player.getUniqueId());
				confirmation = null;
			}

			Optional<ClaimData> claim = confirmation != null
				? Optional.of(confirmation.claim())
				: claimStore.getClaimAt(player.getLocation());

			// Fall back to the block the player is looking at (covers post-creation and wand-inspection)
			if (claim.isEmpty()) {
				claim = claimStore.getClaimAt(new Location(player.getWorld(), lookTarget.x(), lookTarget.y(), lookTarget.z()));
			}

			if (claim.isPresent()) {
				// Use player's block position for the context anchor so corner heights are stable as the player looks around
				ClaimCoordinates playerCoords = new ClaimCoordinates(
					player.getLocation().getBlockX(),
					player.getLocation().getBlockY(),
					player.getLocation().getBlockZ());
				PreviewContext context = createPreviewContext(player, playerCoords);
				PermissionResult permission = claimStore.getPermission(
					claim.get(),
					player.getUniqueId(),
					PaperClaimStore.isAdmin(player));
				if (confirmation != null) {
					// Player just claimed this — they own it regardless of standing position
					permission = PermissionResult.OWNER;
				}
				boolean pendingRemoval = permission == PermissionResult.OWNER
					&& this.wandState.isPendingRemoval(player.getUniqueId(), claim.get().claimId);
				addPreview(desiredPreview,
					new ClaimCoordinates(claim.get().getMinX(), player.getLocation().getBlockY(), claim.get().getMinZ()),
					new ClaimCoordinates(claim.get().getMaxX(), player.getLocation().getBlockY(), claim.get().getMaxZ()),
					pendingRemoval ? BLOCKED_EDGE : permissionEdge(permission),
					PREVIEW_CORNER,
					player.getWorld(),
					context,
					outlineStep);
				overlayMessage = PlayerMessages.claimOverlay(claim.get(), permission, pendingRemoval);
			}

			if (claimStore.isClaimShowEnabled(player.getUniqueId()) && claimStore.isClaimWorld(player.getWorld())) {
				addAlwaysShowOutlines(desiredPreview, player, claimStore, config);
			}
		}

		applyPreview(player, desiredPreview, pass);
		if (overlayMessage != null) {
			player.sendActionBar(PaperChat.component(overlayMessage));
		}
	}

	private static void addAlwaysShowOutlines(
		Map<PreviewBlockPos, BlockData> desiredPreview,
		Player player,
		PaperClaimStore claimStore,
		SafeZoneConfig config
	) {
		int outlineStep = config.gameplay.wandOutlineStep;
		ClaimCoordinates playerCoords = new ClaimCoordinates(
			player.getLocation().getBlockX(),
			player.getLocation().getBlockY(),
			player.getLocation().getBlockZ());
		PreviewContext context = createPreviewContext(player, playerCoords);
		int y = player.getLocation().getBlockY();
		for (ClaimData claim : claimStore.getClaimsForOwner(player.getUniqueId())) {
			addPreview(desiredPreview,
				new ClaimCoordinates(claim.getMinX(), y, claim.getMinZ()),
				new ClaimCoordinates(claim.getMaxX(), y, claim.getMaxZ()),
				OWNER_EDGE,
				PREVIEW_CORNER,
				player.getWorld(),
				context,
				outlineStep);
		}
		for (ClaimData claim : claimStore.getClaimsTrustedFor(player.getUniqueId())) {
			addPreview(desiredPreview,
				new ClaimCoordinates(claim.getMinX(), y, claim.getMinZ()),
				new ClaimCoordinates(claim.getMaxX(), y, claim.getMaxZ()),
				TRUSTED_EDGE,
				PREVIEW_CORNER,
				player.getWorld(),
				context,
				outlineStep);
		}
	}

	private static int getSurfaceAnchorY(World world, int x, int z) {
		return world.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES).getY();
	}

	private static boolean isSolidAnchor(Block block) {
		return !block.isEmpty() && block.getType().isSolid();
	}

	private static BlockData permissionEdge(PermissionResult permission) {
		return switch (permission) {
			case OWNER -> OWNER_EDGE;
			case TRUSTED -> TRUSTED_EDGE;
			case ADMIN_BYPASS -> ADMIN_EDGE;
			case DENIED -> BLOCKED_EDGE;
		};
	}

	private record PreviewContext(boolean useSurfaceAnchors, int referenceY, int viewerX, int viewerZ) {
	}

	private record PreviewBlockPos(UUID worldId, int x, int y, int z) {
		private Position toPosition() {
			return Position.block(this.x, this.y, this.z);
		}
	}

	private record ConfirmedClaim(ClaimData claim, long expiresAt) {
	}
}
