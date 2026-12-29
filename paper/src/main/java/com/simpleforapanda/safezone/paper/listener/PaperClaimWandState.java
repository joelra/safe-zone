package com.simpleforapanda.safezone.paper.listener;

import com.simpleforapanda.safezone.data.ClaimCoordinates;
import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.paper.text.PaperChat;
import com.simpleforapanda.safezone.text.PlayerMessages;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;


public final class PaperClaimWandState {
	private final Map<UUID, PendingSelection> firstCorners = new ConcurrentHashMap<>();
	private final Map<UUID, PendingRemoval> pendingRemovals = new ConcurrentHashMap<>();
	private final Map<UUID, ResizeState> resizeStates = new ConcurrentHashMap<>();
	private final Map<UUID, ClaimData> pendingConfirmations = new ConcurrentHashMap<>();

	public Optional<PendingSelection> getFirstCorner(UUID playerId) {
		return Optional.ofNullable(this.firstCorners.get(playerId));
	}

	public void setFirstCorner(UUID playerId, UUID worldId, ClaimCoordinates corner) {
		this.firstCorners.put(playerId, new PendingSelection(worldId, corner));
	}

	public boolean clearPendingSelection(UUID playerId) {
		return this.firstCorners.remove(playerId) != null;
	}

	public Optional<ResizeState> getResizeState(UUID playerId) {
		return Optional.ofNullable(this.resizeStates.get(playerId));
	}

	public void setResizeState(UUID playerId, UUID worldId, String claimId, ClaimCoordinates fixedCorner) {
		this.resizeStates.put(playerId, new ResizeState(worldId, claimId, fixedCorner));
	}

	public boolean clearPendingResize(UUID playerId) {
		return this.resizeStates.remove(playerId) != null;
	}

	public void setPendingRemoval(UUID playerId, String claimId, long expiresAt) {
		this.pendingRemovals.put(playerId, new PendingRemoval(claimId, expiresAt));
	}

	public void clearPendingRemoval(UUID playerId) {
		this.pendingRemovals.remove(playerId);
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

	/** Whether the player is choosing the second corner of a new claim or a new corner for a resize. */
	public boolean isChoosingCorner(UUID playerId) {
		return this.firstCorners.containsKey(playerId) || this.resizeStates.containsKey(playerId);
	}

	/** Whether the player is in the middle of selecting, resizing, or confirming a removal. */
	public boolean hasPendingState(UUID playerId) {
		PendingRemoval removal = this.pendingRemovals.get(playerId);
		return isChoosingCorner(playerId) || removal != null && System.currentTimeMillis() <= removal.expiresAt();
	}

	public void storePendingConfirmation(UUID playerId, ClaimData claim) {
		this.pendingConfirmations.put(playerId, claim);
	}

	public Optional<ClaimData> takeConfirmation(UUID playerId) {
		return Optional.ofNullable(this.pendingConfirmations.remove(playerId));
	}

	public void clearPlayer(UUID playerId) {
		this.firstCorners.remove(playerId);
		this.pendingRemovals.remove(playerId);
		this.resizeStates.remove(playerId);
		this.pendingConfirmations.remove(playerId);
	}

	public boolean cancelIfNoLongerHoldingWand(Player player, GameplayConfig gameplayConfig) {
		UUID playerId = player.getUniqueId();
		boolean clearedSelection = this.firstCorners.remove(playerId) != null;
		boolean clearedResize = this.resizeStates.remove(playerId) != null;
		boolean clearedRemoval = this.pendingRemovals.remove(playerId) != null;
		if (!clearedSelection && !clearedResize && !clearedRemoval) {
			return false;
		}

		PaperChat.send(player, PlayerMessages.wandPutAway(PaperClaimWandSupport.claimWandName(gameplayConfig)));
		return true;
	}

	public record PendingSelection(UUID worldId, ClaimCoordinates corner) {
	}

	private record PendingRemoval(String claimId, long expiresAt) {
		private boolean matches(String claimId, long now) {
			return this.claimId.equals(claimId) && now <= this.expiresAt;
		}
	}

	public record ResizeState(UUID worldId, String claimId, ClaimCoordinates fixedCorner) {
	}
}
