package com.simpleforapanda.safezone.paper.listener;

import com.simpleforapanda.safezone.data.ClaimCoordinates;
import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.data.PermissionResult;
import com.simpleforapanda.safezone.data.SafeZoneConfig;
import com.simpleforapanda.safezone.manager.ClaimCreationResult;
import com.simpleforapanda.safezone.paper.runtime.PaperClaimStore;
import com.simpleforapanda.safezone.paper.runtime.PaperRuntime;
import com.simpleforapanda.safezone.paper.text.PaperChat;
import com.simpleforapanda.safezone.text.ChatLine;
import com.simpleforapanda.safezone.text.PlayerMessages;
import com.simpleforapanda.safezone.text.RefusalLimiter;
import com.simpleforapanda.safezone.text.SafeZoneText;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;


public final class PaperClaimWandListener implements Listener {
	private final PaperRuntime runtime;
	private final PaperClaimWandState wandState;
	private final Map<UUID, Integer> lastBlockClickTicks = new HashMap<>();
	private final RefusalLimiter refusals = new RefusalLimiter();

	public PaperClaimWandListener(PaperRuntime runtime, PaperClaimWandState wandState) {
		this.runtime = runtime;
		this.wandState = wandState;
	}

	// Clicks beyond vanilla reach arrive as RIGHT_CLICK_AIR, which counts as cancelled from the start
	// because there is no block to use. ignoreCancelled would therefore drop every long-range click.
	@EventHandler(priority = EventPriority.HIGHEST)
	public void onPlayerInteract(PlayerInteractEvent event) {
		if (event.getHand() != EquipmentSlot.HAND || isDeniedByAnotherListener(event)) {
			return;
		}

		SafeZoneConfig config = this.runtime.services().configService().current();
		if (!PaperClaimWandSupport.isClaimWand(event.getItem(), config.gameplay)) {
			return;
		}

		Player player = event.getPlayer();
		Action action = event.getAction();

		if (action == Action.LEFT_CLICK_BLOCK) {
			Block clickedBlock = event.getClickedBlock();
			if (clickedBlock == null) {
				return;
			}
			if (hasPendingState(player)) {
				event.setUseInteractedBlock(Event.Result.DENY);
				event.setUseItemInHand(Event.Result.DENY);
				event.setCancelled(true);
				return;
			}
			if (player.isSneaking()) {
				event.setUseInteractedBlock(Event.Result.DENY);
				event.setUseItemInHand(Event.Result.DENY);
				event.setCancelled(true);
				tryOpenTrustMenu(player, clickedBlock, this.runtime.services().claimStore());
			}
			return;
		}

		// Resolve the target block: either from the direct interaction (within vanilla reach)
		// or from a server-side raycast for long-range selection beyond vanilla reach.
		Block clickedBlock;
		if (action == Action.RIGHT_CLICK_BLOCK) {
			clickedBlock = event.getClickedBlock();
			if (clickedBlock == null) {
				return;
			}
			this.lastBlockClickTicks.put(player.getUniqueId(), Bukkit.getCurrentTick());
		} else if (action == Action.RIGHT_CLICK_AIR) {
			if (followsBlockClick(player)) {
				event.setUseItemInHand(Event.Result.DENY);
				return;
			}
			clickedBlock = player.getTargetBlockExact(config.gameplay.effectiveWandSelectionRange());
			if (clickedBlock == null) {
				// Genuinely looking at nothing — suppress vanilla hoe but take no claim action.
				event.setUseItemInHand(Event.Result.DENY);
				event.setCancelled(true);
				return;
			}
		} else {
			return;
		}

		event.setUseInteractedBlock(Event.Result.DENY);
		event.setUseItemInHand(Event.Result.DENY);
		event.setCancelled(true);

		PaperClaimStore claimStore = this.runtime.services().claimStore();
		if (!claimStore.isClaimWorld(clickedBlock.getWorld())) {
			refuse(player, PlayerMessages.wandOverworldOnly());
			return;
		}

		if (player.isSneaking()) {
			if (clearPendingResize(player)) {
				playFeedback(clickedBlock, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.55F, 0.8F);
				return;
			}
			if (tryHandleRemoval(player, clickedBlock, claimStore, config.gameplay)) {
				return;
			}
			if (clearPendingSelection(player)) {
				playFeedback(clickedBlock, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.55F, 0.8F);
				return;
			}
		}

		if (claimStore.getPermission(player, clickedBlock.getLocation()) == PermissionResult.DENIED) {
			refuse(player, PlayerMessages.wandForeignClaim());
			return;
		}

		Optional<ClaimData> clickedClaim = claimStore.getClaimAt(clickedBlock.getLocation());
		ClaimCoordinates clickedCorner = PaperClaimStore.coordinates(clickedBlock.getLocation());
		PaperClaimWandState.ResizeState resizeState = this.wandState.getResizeState(player.getUniqueId()).orElse(null);
		if (resizeState != null) {
			ClaimCreationResult result = claimStore.resizeClaim(
				clickedBlock.getWorld(),
				player.getUniqueId(),
				resizeState.claimId(),
				resizeState.fixedCorner(),
				clickedCorner);
			if (!result.created()) {
				sendCannotClaim(player, result, config.gameplay);
				return;
			}

			this.wandState.clearPendingResize(player.getUniqueId());
			this.wandState.clearPendingRemoval(player.getUniqueId());
			this.wandState.storePendingConfirmation(player.getUniqueId(), result.claim());
			spawnCornerParticles(clickedBlock, false);
			playFeedback(clickedBlock, Sound.ENTITY_PLAYER_LEVELUP, 0.75F, 1.0F);
			PaperChat.send(player, PlayerMessages.resized(result.claim()));
			return;
		}

		if (clickedClaim.isPresent() && clickedClaim.get().owns(player.getUniqueId()) && clickedClaim.get().isCorner(clickedCorner)) {
			ClaimCoordinates oppositeCorner = clickedClaim.get().getOppositeCorner(clickedCorner);
			this.wandState.setResizeState(player.getUniqueId(), clickedBlock.getWorld().getUID(), clickedClaim.get().claimId, oppositeCorner);
			this.wandState.clearPendingSelection(player.getUniqueId());
			this.wandState.clearPendingRemoval(player.getUniqueId());
			playFeedback(clickedBlock, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7F, 1.05F);
			PaperTitleMessageHelper.showHint(player, SafeZoneText.RESIZE_READY_TITLE, SafeZoneText.RESIZE_READY_SUBTITLE);
			PaperChat.send(player, PlayerMessages.resizePickedUp(clickedClaim.get(), PaperClaimWandSupport.claimWandName(config.gameplay)));
			return;
		}

		PaperClaimWandState.PendingSelection firstSelection = this.wandState.getFirstCorner(player.getUniqueId()).orElse(null);
		if (firstSelection == null) {
			this.wandState.setFirstCorner(player.getUniqueId(), clickedBlock.getWorld().getUID(), clickedCorner);
			this.wandState.clearPendingRemoval(player.getUniqueId());
			spawnCornerParticles(clickedBlock, true);
			playFeedback(clickedBlock, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8F, 1.2F);
			PaperTitleMessageHelper.showHint(player, SafeZoneText.CORNER_SAVED_TITLE, SafeZoneText.CORNER_SAVED_SUBTITLE);
			PaperChat.send(player, PlayerMessages.cornerSaved(PaperClaimWandSupport.claimWandName(config.gameplay)));
			return;
		}

		ClaimCreationResult result = claimStore.createClaim(
			clickedBlock.getWorld(),
			player.getUniqueId(),
			player.getName(),
			firstSelection.corner(),
			clickedCorner);
		if (!result.created()) {
			sendCannotClaim(player, result, config.gameplay);
			return;
		}

		this.wandState.clearPendingSelection(player.getUniqueId());
		this.wandState.clearPendingRemoval(player.getUniqueId());
		this.wandState.storePendingConfirmation(player.getUniqueId(), result.claim());
		spawnCornerParticles(clickedBlock, false);
		playFeedback(clickedBlock, Sound.ENTITY_PLAYER_LEVELUP, 0.75F, 1.0F);
		PaperChat.send(player, PlayerMessages.claimed(result.claim(), PaperClaimWandSupport.claimWandName(config.gameplay)));
	}

	@EventHandler
	public void onPlayerQuit(PlayerQuitEvent event) {
		this.wandState.clearPlayer(event.getPlayer().getUniqueId());
		this.refusals.forget(event.getPlayer().getUniqueId());
		this.lastBlockClickTicks.remove(event.getPlayer().getUniqueId());
	}

	private static boolean isDeniedByAnotherListener(PlayerInteractEvent event) {
		return event.getAction() == Action.RIGHT_CLICK_AIR
			? event.useItemInHand() == Event.Result.DENY
			: event.useInteractedBlock() == Event.Result.DENY;
	}

	/** One click on a block near the edge of vanilla reach can also arrive as a click in the air. */
	private boolean followsBlockClick(Player player) {
		Integer lastBlockClick = this.lastBlockClickTicks.get(player.getUniqueId());
		return lastBlockClick != null && Bukkit.getCurrentTick() - lastBlockClick <= 1;
	}

	private boolean tryHandleRemoval(Player player, Block clickedBlock, PaperClaimStore claimStore, GameplayConfig gameplayConfig) {
		// A long-range click can land outside the claim the player is standing in, so try that one too.
		Optional<ClaimData> ownClaim = claimStore.getClaimAt(clickedBlock.getLocation()).filter(found -> found.owns(player.getUniqueId()))
			.or(() -> claimStore.getClaimAt(player.getLocation()).filter(found -> found.owns(player.getUniqueId())));
		if (ownClaim.isEmpty()) {
			return false;
		}

		ClaimData claim = ownClaim.get();
		long now = System.currentTimeMillis();
		if (this.wandState.isPendingRemoval(player.getUniqueId(), claim.claimId)) {
			this.wandState.clearPendingRemoval(player.getUniqueId());
			this.wandState.clearPendingSelection(player.getUniqueId());
			this.wandState.clearPendingResize(player.getUniqueId());
			if (!claimStore.removeClaim(claim.claimId)) {
				PaperChat.send(player, PlayerMessages.claimGone());
				return true;
			}
			spawnParticles(clickedBlock, Particle.POOF, 12);
			playFeedback(clickedBlock, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9F, 0.65F);
			PaperChat.send(player, PlayerMessages.removed(claim));
			return true;
		}

		this.wandState.setPendingRemoval(player.getUniqueId(), claim.claimId, now + gameplayConfig.wandRemoveConfirmWindowMillis());
		playFeedback(clickedBlock, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.65F, 0.5F);
		PaperTitleMessageHelper.showHint(player, SafeZoneText.REMOVE_AREA_TITLE, SafeZoneText.REMOVE_AREA_SUBTITLE);
		PaperChat.send(player, PlayerMessages.removePrompt(claim, gameplayConfig.wandRemoveConfirmSeconds));
		return true;
	}

	private boolean clearPendingSelection(Player player) {
		if (!this.wandState.clearPendingSelection(player.getUniqueId())) {
			return false;
		}

		this.wandState.clearPendingRemoval(player.getUniqueId());
		PaperChat.send(player, PlayerMessages.selectionCancelled());
		return true;
	}

	private boolean clearPendingResize(Player player) {
		if (!this.wandState.clearPendingResize(player.getUniqueId())) {
			return false;
		}

		this.wandState.clearPendingRemoval(player.getUniqueId());
		PaperChat.send(player, PlayerMessages.resizeCancelled());
		return true;
	}

	private void sendCannotClaim(Player player, ClaimCreationResult result, GameplayConfig gameplayConfig) {
		int maxClaims = this.runtime.services().claimStore().service().getMaxClaims(player.getUniqueId());
		refuse(player, PlayerMessages.cannotClaim(result.failure(), result.conflictingClaim(), gameplayConfig, maxClaims));
	}

	private void refuse(Player player, ChatLine message) {
		if (this.refusals.shouldSend(player.getUniqueId(), message)) {
			PaperChat.send(player, message);
		}
	}

	private static void spawnCornerParticles(Block block, boolean firstCorner) {
		spawnParticles(block, firstCorner ? Particle.HAPPY_VILLAGER : Particle.ENCHANT, firstCorner ? 10 : 16);
	}

	private static void spawnParticles(Block block, Particle particle, int count) {
		block.getWorld().spawnParticle(particle, block.getLocation().add(0.5D, 1.0D, 0.5D), count, 0.45D, 0.35D, 0.45D, 0.02D);
	}

	private static void playFeedback(Block block, Sound sound, float volume, float pitch) {
		block.getWorld().playSound(block.getLocation().add(0.5D, 0.5D, 0.5D), sound, SoundCategory.PLAYERS, volume, pitch);
	}

	private boolean hasPendingState(Player player) {
		return this.wandState.hasPendingState(player.getUniqueId());
	}

	private void tryOpenTrustMenu(Player player, Block clickedBlock, PaperClaimStore claimStore) {
		claimStore.getClaimAt(clickedBlock.getLocation())
			.ifPresent(claim -> this.runtime.services().trustMenuService().open(player, claim.claimId));
	}
}
