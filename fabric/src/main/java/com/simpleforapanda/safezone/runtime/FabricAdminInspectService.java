package com.simpleforapanda.safezone.runtime;

import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.text.FabricChat;
import com.simpleforapanda.safezone.text.PlayerMessages;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class FabricAdminInspectService {
	private final Set<UUID> inspectingPlayers = ConcurrentHashMap.newKeySet();

	public boolean toggle(UUID playerId) {
		if (this.inspectingPlayers.remove(playerId)) {
			return false;
		}

		this.inspectingPlayers.add(playerId);
		return true;
	}

	public boolean isInspecting(UUID playerId) {
		return this.inspectingPlayers.contains(playerId);
	}

	public void clearPlayer(UUID playerId) {
		this.inspectingPlayers.remove(playerId);
	}

	public void clear() {
		this.inspectingPlayers.clear();
	}

	public boolean tryInspectClaim(ClaimManager claimManager, ServerPlayer player, ItemStack heldItem, BlockPos pos) {
		if (!isInspecting(player.getUUID()) || !ClaimManager.isAdmin(player)) {
			return false;
		}
		if (!player.isShiftKeyDown() || !heldItem.isEmpty()) {
			return false;
		}

		FabricChat.send(player, PlayerMessages.inspect(claimManager.getClaimAt(player.level(), pos).orElse(null)));
		return true;
	}
}
