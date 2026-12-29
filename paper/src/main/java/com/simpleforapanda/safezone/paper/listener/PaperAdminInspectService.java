package com.simpleforapanda.safezone.paper.listener;

import com.simpleforapanda.safezone.paper.runtime.PaperClaimStore;
import com.simpleforapanda.safezone.paper.runtime.PaperRuntime;
import com.simpleforapanda.safezone.paper.text.PaperChat;
import com.simpleforapanda.safezone.text.PlayerMessages;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;


public final class PaperAdminInspectService implements Listener {
	private final PaperRuntime runtime;
	private final Set<UUID> inspectingPlayers = ConcurrentHashMap.newKeySet();

	public PaperAdminInspectService(PaperRuntime runtime) {
		this.runtime = Objects.requireNonNull(runtime, "runtime");
	}

	public boolean toggle(UUID playerId) {
		Objects.requireNonNull(playerId, "playerId");
		if (this.inspectingPlayers.remove(playerId)) {
			return false;
		}

		this.inspectingPlayers.add(playerId);
		return true;
	}

	public void clear() {
		this.inspectingPlayers.clear();
	}

	@EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
	public void onPlayerInteract(PlayerInteractEvent event) {
		if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
			return;
		}
		if (event.getClickedBlock() == null) {
			return;
		}

		Player player = event.getPlayer();
		if (!player.isSneaking() || !PaperClaimStore.isAdmin(player) || !this.inspectingPlayers.contains(player.getUniqueId())) {
			return;
		}
		if (event.getItem() != null && event.getItem().getType() != Material.AIR) {
			return;
		}

		event.setUseInteractedBlock(Event.Result.DENY);
		event.setUseItemInHand(Event.Result.DENY);
		event.setCancelled(true);

		PaperChat.send(player, PlayerMessages.inspect(
			this.runtime.services().claimStore().getClaimAt(event.getClickedBlock().getLocation()).orElse(null)));
	}

	@EventHandler
	public void onPlayerQuit(PlayerQuitEvent event) {
		this.inspectingPlayers.remove(event.getPlayer().getUniqueId());
	}
}
