package com.simpleforapanda.safezone.paper.listener;

import com.simpleforapanda.safezone.data.ClaimCoordinates;
import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.data.PermissionResult;
import com.simpleforapanda.safezone.data.SafeZoneConfig;
import com.simpleforapanda.safezone.manager.BlockOutline;
import com.simpleforapanda.safezone.manager.ClaimOutline;
import com.simpleforapanda.safezone.manager.ClaimOutline.Area;
import com.simpleforapanda.safezone.manager.ClaimOutline.Color;
import com.simpleforapanda.safezone.manager.ClaimValidationResult;
import com.simpleforapanda.safezone.paper.runtime.PaperClaimStore;
import com.simpleforapanda.safezone.paper.runtime.PaperRuntime;
import com.simpleforapanda.safezone.paper.text.PaperChat;
import com.simpleforapanda.safezone.text.ChatLine;
import com.simpleforapanda.safezone.text.PlayerMessages;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;


public final class PaperClaimVisualizationService implements Listener {
	private final JavaPlugin plugin;
	private final PaperRuntime runtime;
	private final PaperClaimWandState wandState;
	private final PaperBlockOutlines blocks = new PaperBlockOutlines();
	private final Map<UUID, PaperLineOutline> lines = new ConcurrentHashMap<>();
	private final Map<UUID, ConfirmedClaim> activeConfirmations = new ConcurrentHashMap<>();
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
		List.copyOf(this.lines.keySet()).forEach(this::clearLines);
		this.activeConfirmations.clear();
		this.choosingCorner.clear();
	}

	public void clearPlayer(Player player) {
		this.activeConfirmations.remove(player.getUniqueId());
		this.choosingCorner.remove(player.getUniqueId());
		showOutline(player, List.of(), feet(player), this.runtime.services().configService().current().gameplay, BlockOutline.CHANGES_ONLY);
	}

	@EventHandler
	public void onPlayerQuit(PlayerQuitEvent event) {
		UUID playerId = event.getPlayer().getUniqueId();
		this.blocks.forget(playerId);
		clearLines(playerId);
		this.activeConfirmations.remove(playerId);
		this.choosingCorner.remove(playerId);
	}

	// Touching a block makes the server resend it, which wipes a ghost block at that spot,
	// so the whole outline is resent on the next pass. This applies to denied actions too.
	@EventHandler(priority = EventPriority.MONITOR)
	public void onPlayerInteract(PlayerInteractEvent event) {
		this.blocks.requestRedraw(event.getPlayer());
	}

	@EventHandler(priority = EventPriority.MONITOR)
	public void onBlockBreak(BlockBreakEvent event) {
		this.blocks.requestRedraw(event.getPlayer());
	}

	private void tick() {
		SafeZoneConfig config = this.runtime.services().configService().current();
		PaperClaimStore claimStore = this.runtime.services().claimStore();
		this.lines.values().forEach(PaperLineOutline::removeRetired);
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
			refreshPlayer(player, config, claimStore, BlockOutline.CHANGES_ONLY);
		}
	}

	public void refreshPlayer(Player player) {
		refreshPlayer(player, this.runtime.services().configService().current(), this.runtime.services().claimStore(),
			BlockOutline.CHANGES_ONLY);
	}

	private static ClaimCoordinates resolvePreviewTarget(Player player, int rangeBlocks) {
		Block targetBlock = player.getTargetBlockExact(rangeBlocks);
		Block referenceBlock = targetBlock != null ? targetBlock : player.getLocation().getBlock();
		return new ClaimCoordinates(referenceBlock.getX(), referenceBlock.getY(), referenceBlock.getZ());
	}

	private void refreshPlayer(Player player, SafeZoneConfig config, PaperClaimStore claimStore, long pass) {
		List<Area> areas = new ArrayList<>();
		ClaimCoordinates focus = feet(player);
		ChatLine overlayMessage = null;
		boolean wandInMainHand = PaperClaimWandSupport.isClaimWand(player.getInventory().getItemInMainHand(), config.gameplay);
		boolean wandInOffhand = PaperClaimWandSupport.isClaimWand(player.getInventory().getItemInOffHand(), config.gameplay);
		boolean holdingWand = wandInMainHand || wandInOffhand;

		if (!wandInMainHand) {
			this.wandState.cancelIfNoLongerHoldingWand(player, config.gameplay);
		}

		if (!holdingWand) {
			if (claimStore.isClaimShowEnabled(player.getUniqueId()) && claimStore.isClaimWorld(player.getWorld())) {
				addAlwaysShowOutlines(areas, player, claimStore);
			}
			showOutline(player, areas, focus, config.gameplay, pass);
			return;
		}

		// Consume any just-completed claim so it shows immediately for wandConfirmDisplaySeconds
		this.wandState.takeConfirmation(player.getUniqueId()).ifPresent(claim ->
			this.activeConfirmations.put(player.getUniqueId(),
				new ConfirmedClaim(claim, System.currentTimeMillis() + config.gameplay.wandConfirmDisplayMillis())));

		int selectionRange = config.gameplay.effectiveWandSelectionRange();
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
			focus = lookTarget;
			addSelection(areas, resizeState.get().fixedCorner(), lookTarget, validation.conflictingClaim());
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
			focus = lookTarget;
			addSelection(areas, firstSelection.get().corner(), lookTarget, validation.conflictingClaim());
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
				areas.add(area(claim.get(), pendingRemoval ? Color.BLOCKED : permissionColor(permission)));
				overlayMessage = PlayerMessages.claimOverlay(claim.get(), permission, pendingRemoval);
			}

			if (claimStore.isClaimShowEnabled(player.getUniqueId()) && claimStore.isClaimWorld(player.getWorld())) {
				addAlwaysShowOutlines(areas, player, claimStore);
			}
		}

		showOutline(player, areas, focus, config.gameplay, pass);
		if (overlayMessage != null) {
			player.sendActionBar(PaperChat.component(overlayMessage));
		}
	}

	private static void addAlwaysShowOutlines(List<Area> areas, Player player, PaperClaimStore claimStore) {
		for (ClaimData claim : claimStore.getClaimsForOwner(player.getUniqueId())) {
			areas.add(area(claim, Color.OWNER));
		}
		for (ClaimData claim : claimStore.getClaimsTrustedFor(player.getUniqueId())) {
			areas.add(area(claim, Color.TRUSTED));
		}
	}

	private static void addSelection(List<Area> areas, ClaimCoordinates fixedCorner, ClaimCoordinates otherCorner, ClaimData conflictingClaim) {
		areas.add(new Area(fixedCorner.x(), fixedCorner.z(), otherCorner.x(), otherCorner.z(), Color.SELECTION));
		if (conflictingClaim != null) {
			areas.add(area(conflictingClaim, Color.BLOCKED));
		}
	}

	private static Area area(ClaimData claim, Color color) {
		return new Area(claim.getMinX(), claim.getMinZ(), claim.getMaxX(), claim.getMaxZ(), color);
	}

	/** Draws the areas in the configured style, and removes any outline left in the other one. */
	private void showOutline(Player player, List<Area> areas, ClaimCoordinates focus, GameplayConfig config, long pass) {
		this.blocks.update(player, config.usesBlockOutlines() ? areas : List.of(), focus, config.wandOutlineStep, pass);
		showLines(player, config.usesBlockOutlines() ? List.of() : areas);
	}

	private void showLines(Player player, List<Area> areas) {
		PaperLineOutline outline = this.lines.get(player.getUniqueId());
		if (outline != null && (areas.isEmpty() || !outline.isFor(player))) {
			clearLines(player.getUniqueId());
			outline = null;
		}
		if (areas.isEmpty()) {
			return;
		}
		if (outline == null) {
			outline = new PaperLineOutline(this.plugin, player);
			this.lines.put(player.getUniqueId(), outline);
		}
		outline.update(areas);
	}

	private void clearLines(UUID playerId) {
		PaperLineOutline outline = this.lines.remove(playerId);
		if (outline != null) {
			outline.clear();
		}
	}

	/** How many glowing line segments the player currently sees, for tests. */
	public int shownLines(Player player) {
		PaperLineOutline outline = this.lines.get(player.getUniqueId());
		return outline == null ? 0 : outline.count();
	}

	/** How many ghost blocks the player currently sees, for tests. */
	public int shownBlocks(Player player) {
		return this.blocks.count(player);
	}

	private static ClaimCoordinates feet(Player player) {
		Location location = player.getLocation();
		return new ClaimCoordinates(location.getBlockX(), location.getBlockY(), location.getBlockZ());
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
