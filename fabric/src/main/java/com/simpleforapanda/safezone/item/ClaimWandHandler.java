package com.simpleforapanda.safezone.item;

import com.simpleforapanda.safezone.data.ClaimCoordinates;
import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.manager.ClaimCreationResult;
import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.manager.ClaimValidationFailure;
import com.simpleforapanda.safezone.manager.TitleMessageHelper;
import com.simpleforapanda.safezone.text.ChatLine;
import com.simpleforapanda.safezone.text.FabricChat;
import com.simpleforapanda.safezone.text.PlayerMessages;
import com.simpleforapanda.safezone.text.RefusalLimiter;
import com.simpleforapanda.safezone.text.SafeZoneText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ClaimWandHandler {
	private final ClaimManager claimManager;
	private final Map<UUID, BlockPos> firstCorners = new ConcurrentHashMap<>();
	private final Map<UUID, PendingRemoval> pendingRemovals = new ConcurrentHashMap<>();
	private final Map<UUID, ResizeState> resizeStates = new ConcurrentHashMap<>();
	private final Map<UUID, com.simpleforapanda.safezone.data.ClaimData> pendingConfirmations = new ConcurrentHashMap<>();
	private final RefusalLimiter refusals = new RefusalLimiter();

	public ClaimWandHandler(ClaimManager claimManager) {
		this.claimManager = claimManager;
	}

	public InteractionResult handleUseOn(ServerPlayer player, ServerLevel level, BlockPos clickedPos) {
		if (player.isShiftKeyDown()) {
			if (clearPendingResize(player)) {
				playFeedback(level, clickedPos, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.55F, 0.8F);
				return InteractionResult.SUCCESS;
			}

			if (tryHandleRemoval(player, level, clickedPos)) {
				return InteractionResult.SUCCESS;
			}

			if (clearPendingSelection(player)) {
				playFeedback(level, clickedPos, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.55F, 0.8F);
				return InteractionResult.SUCCESS;
			}
		}

		if (!hasWandAccess(player, clickedPos)) {
			refuse(player, PlayerMessages.wandForeignClaim());
			return InteractionResult.FAIL;
		}

		ResizeState resizeState = this.resizeStates.get(player.getUUID());
		if (resizeState != null) {
			ClaimCreationResult result = this.claimManager.resizeClaim(player, resizeState.claimId(), resizeState.fixedCorner(), clickedPos);
			if (!result.created()) {
				sendValidationFailure(player, result.failure(), result.conflictingClaim());
				return InteractionResult.FAIL;
			}

			this.resizeStates.remove(player.getUUID());
			this.pendingRemovals.remove(player.getUUID());
			this.pendingConfirmations.put(player.getUUID(), result.claim());
			spawnCornerParticles(level, clickedPos, false);
			playFeedback(level, clickedPos, SoundEvents.PLAYER_LEVELUP, 0.75F, 1.0F);
			FabricChat.send(player, PlayerMessages.resized(result.claim()));
			return InteractionResult.SUCCESS;
		}

		var clickedClaim = this.claimManager.getClaimAt(player.level(), clickedPos);
		ClaimCoordinates clickedCoordinates = new ClaimCoordinates(clickedPos.getX(), clickedPos.getY(), clickedPos.getZ());
		if (clickedClaim.isPresent() && clickedClaim.get().owns(player.getUUID()) && clickedClaim.get().isCorner(clickedCoordinates)) {
			ClaimCoordinates oppositeCorner = clickedClaim.get().getOppositeCorner(clickedCoordinates);
			this.resizeStates.put(player.getUUID(),
				new ResizeState(clickedClaim.get().claimId, new BlockPos(oppositeCorner.x(), oppositeCorner.y(), oppositeCorner.z())));
			this.firstCorners.remove(player.getUUID());
			this.pendingRemovals.remove(player.getUUID());
			playFeedback(level, clickedPos, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7F, 1.05F);
			TitleMessageHelper.showHint(player, SafeZoneText.RESIZE_READY_TITLE, SafeZoneText.RESIZE_READY_SUBTITLE);
			FabricChat.send(player, PlayerMessages.resizePickedUp(clickedClaim.get(), wandName()));
			return InteractionResult.SUCCESS;
		}

		BlockPos firstCorner = this.firstCorners.get(player.getUUID());
		if (firstCorner == null) {
			this.firstCorners.put(player.getUUID(), clickedPos.immutable());
			this.pendingRemovals.remove(player.getUUID());
			spawnCornerParticles(level, clickedPos, true);
			playFeedback(level, clickedPos, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8F, 1.2F);
			TitleMessageHelper.showHint(player, SafeZoneText.CORNER_SAVED_TITLE, SafeZoneText.CORNER_SAVED_SUBTITLE);
			FabricChat.send(player, PlayerMessages.cornerSaved(wandName()));
			return InteractionResult.SUCCESS;
		}

		ClaimCreationResult result = this.claimManager.createClaim(player, firstCorner, clickedPos);
		if (!result.created()) {
			sendValidationFailure(player, result.failure(), result.conflictingClaim());
			return InteractionResult.FAIL;
		}

		this.firstCorners.remove(player.getUUID());
		this.pendingRemovals.remove(player.getUUID());
		this.pendingConfirmations.put(player.getUUID(), result.claim());
		spawnCornerParticles(level, clickedPos, false);
		playFeedback(level, clickedPos, SoundEvents.PLAYER_LEVELUP, 0.75F, 1.0F);
		FabricChat.send(player, PlayerMessages.claimed(result.claim(), wandName()));
		return InteractionResult.SUCCESS;
	}

	private boolean tryHandleRemoval(ServerPlayer player, ServerLevel level, BlockPos clickedPos) {
		var claim = this.claimManager.getClaimAt(player.level(), clickedPos);
		if (claim.isEmpty() || !claim.get().owns(player.getUUID())) {
			// Fallback: if the click landed outside the claim (e.g. extended wand reach while
			// looking horizontally), check whether the player is standing inside their own claim.
			claim = this.claimManager.getClaimAt(player.level(), player.blockPosition());
		}
		if (claim.isEmpty() || !claim.get().owns(player.getUUID())) {
			return false;
		}

		long now = System.currentTimeMillis();
		PendingRemoval pendingRemoval = this.pendingRemovals.get(player.getUUID());
		if (pendingRemoval != null && pendingRemoval.matches(claim.get().claimId, now)) {
			this.claimManager.removeClaim(claim.get().claimId);
			this.pendingRemovals.remove(player.getUUID());
			this.firstCorners.remove(player.getUUID());
			this.resizeStates.remove(player.getUUID());
			level.sendParticles(ParticleTypes.POOF, clickedPos.getX() + 0.5D, clickedPos.getY() + 1.0D, clickedPos.getZ() + 0.5D, 12, 0.45D, 0.35D, 0.45D, 0.02D);
			playFeedback(level, clickedPos, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.9F, 0.65F);
			FabricChat.send(player, PlayerMessages.removed(claim.get()));
			return true;
		}

		GameplayConfig gameplayConfig = this.claimManager.getGameplayConfig();
		this.pendingRemovals.put(player.getUUID(), new PendingRemoval(claim.get().claimId, now + gameplayConfig.wandRemoveConfirmWindowMillis()));
		TitleMessageHelper.showHint(player, SafeZoneText.REMOVE_AREA_TITLE, SafeZoneText.REMOVE_AREA_SUBTITLE);
		FabricChat.send(player, PlayerMessages.removePrompt(claim.get(), gameplayConfig.wandRemoveConfirmSeconds));
		playFeedback(level, clickedPos, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.65F, 0.5F);
		return true;
	}

	private boolean clearPendingSelection(ServerPlayer player) {
		BlockPos removed = this.firstCorners.remove(player.getUUID());
		if (removed == null) {
			return false;
		}

		this.pendingRemovals.remove(player.getUUID());
		FabricChat.send(player, PlayerMessages.selectionCancelled());
		return true;
	}

	private boolean clearPendingResize(ServerPlayer player) {
		ResizeState removed = this.resizeStates.remove(player.getUUID());
		if (removed == null) {
			return false;
		}

		this.pendingRemovals.remove(player.getUUID());
		FabricChat.send(player, PlayerMessages.resizeCancelled());
		return true;
	}

	private boolean hasWandAccess(ServerPlayer player, BlockPos pos) {
		var claim = this.claimManager.getClaimAt(player.level(), pos);
		return claim.isEmpty()
			|| claim.get().owns(player.getUUID())
			|| claim.get().isTrusted(player.getUUID())
			|| ClaimManager.isAdmin(player);
	}

	private void sendValidationFailure(ServerPlayer player, ClaimValidationFailure failure, com.simpleforapanda.safezone.data.ClaimData conflictingClaim) {
		refuse(player, PlayerMessages.cannotClaim(failure, conflictingClaim, this.claimManager.getGameplayConfig(),
			this.claimManager.getMaxClaims(player.getUUID())));
	}

	private void refuse(ServerPlayer player, ChatLine message) {
		if (this.refusals.shouldSend(player.getUUID(), message)) {
			FabricChat.send(player, message);
		}
	}

	public Optional<com.simpleforapanda.safezone.data.ClaimData> takeConfirmation(UUID playerId) {
		return Optional.ofNullable(this.pendingConfirmations.remove(playerId));
	}

	public Optional<BlockPos> getFirstCorner(UUID playerId) {
		return Optional.ofNullable(this.firstCorners.get(playerId));
	}

	/** Whether the player is choosing the second corner of a new claim or a new corner for a resize. */
	public boolean isChoosingCorner(UUID playerId) {
		return this.firstCorners.containsKey(playerId) || this.resizeStates.containsKey(playerId);
	}

	/** Whether the player is in the middle of selecting, resizing, or confirming a removal. */
	public boolean hasPendingState(UUID playerId) {
		PendingRemoval removal = this.pendingRemovals.get(playerId);
		return isChoosingCorner(playerId) || removal != null && System.currentTimeMillis() <= removal.expiresAt();
	}

	public boolean clearPlayer(UUID playerId) {
		boolean clearedSelection = this.firstCorners.remove(playerId) != null;
		boolean clearedResize = this.resizeStates.remove(playerId) != null;
		boolean clearedRemoval = this.pendingRemovals.remove(playerId) != null;
		this.pendingConfirmations.remove(playerId);
		this.refusals.forget(playerId);
		return clearedSelection || clearedResize || clearedRemoval;
	}

	public Optional<ResizeState> getResizeState(UUID playerId) {
		return Optional.ofNullable(this.resizeStates.get(playerId));
	}

	public boolean cancelIfNoLongerHoldingWand(ServerPlayer player) {
		boolean clearedSelection = this.firstCorners.remove(player.getUUID()) != null;
		boolean clearedResize = this.resizeStates.remove(player.getUUID()) != null;
		boolean clearedRemoval = this.pendingRemovals.remove(player.getUUID()) != null;
		if (!clearedSelection && !clearedResize && !clearedRemoval) {
			return false;
		}

		FabricChat.send(player, PlayerMessages.wandPutAway(wandName()));
		return true;
	}

	public boolean isPendingRemoval(UUID playerId, String claimId) {
		PendingRemoval pendingRemoval = this.pendingRemovals.get(playerId);
		if (pendingRemoval == null) {
			return false;
		}

		long now = System.currentTimeMillis();
		if (!pendingRemoval.matches(claimId, now)) {
			if (now > pendingRemoval.expiresAt()) {
				this.pendingRemovals.remove(playerId, pendingRemoval);
			}
			return false;
		}

		return true;
	}

	public boolean isClaimWand(ItemStack stack) {
		return ModItems.isClaimWand(stack, this.claimManager.getGameplayConfig());
	}

	public ItemStack createClaimWandStack() {
		return ModItems.createClaimWandStack(this.claimManager.getGameplayConfig());
	}

	/** Hands the player a wand and returns whether it fit; otherwise it drops at their feet. */
	public boolean giveWand(ServerPlayer player) {
		ItemStack claimWand = createClaimWandStack();
		if (player.getInventory().add(claimWand)) {
			return true;
		}
		// 26.3 added a Prediction argument; server-granted items are SERVER_ONLY (as for advancement rewards).
		//? if >=26.3 {
		player.drop(claimWand, false, net.minecraft.util.Prediction.SERVER_ONLY);
		//?} else {
		/*player.drop(claimWand, false);
		*///?}
		return false;
	}

	public String wandName() {
		return ModItems.claimWandName(this.claimManager.getGameplayConfig());
	}

	private static void spawnCornerParticles(ServerLevel level, BlockPos pos, boolean firstCorner) {
		level.sendParticles(firstCorner ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.ENCHANT,
			pos.getX() + 0.5D,
			pos.getY() + 1.0D,
			pos.getZ() + 0.5D,
			firstCorner ? 10 : 16,
			0.45D,
			0.35D,
			0.45D,
			0.02D);
	}

	private static void playFeedback(ServerLevel level, BlockPos pos, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, pos, sound, SoundSource.PLAYERS, volume, pitch);
	}

	private record PendingRemoval(String claimId, long expiresAt) {
		private boolean matches(String claimId, long now) {
			return this.claimId.equals(claimId) && now <= this.expiresAt;
		}
	}

	public record ResizeState(String claimId, BlockPos fixedCorner) {
	}
}
