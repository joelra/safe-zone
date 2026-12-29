package com.simpleforapanda.safezone.paper.listener;

import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.data.SafeZoneConfig;
import com.simpleforapanda.safezone.manager.ClaimExpiryRefreshResult;
import com.simpleforapanda.safezone.paper.runtime.PaperClaimStore;
import com.simpleforapanda.safezone.paper.runtime.PaperRuntime;
import com.simpleforapanda.safezone.paper.text.PaperChat;
import com.simpleforapanda.safezone.text.PlayerMessages;
import com.simpleforapanda.safezone.text.SafeZoneText;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.Objects;


public final class PaperStarterKitListener implements Listener {
	private final PaperRuntime runtime;

	public PaperStarterKitListener(PaperRuntime runtime) {
		this.runtime = Objects.requireNonNull(runtime, "runtime");
	}

	@EventHandler
	public void onPlayerJoin(PlayerJoinEvent event) {
		Player player = event.getPlayer();
		SafeZoneConfig config = this.runtime.services().configService().current();
		PaperClaimStore claimStore = this.runtime.services().claimStore();
		ClaimExpiryRefreshResult expiryRefresh = claimStore.refreshOwnerClaimsOnLogin(player.getUniqueId());
		if (expiryRefresh.hasExpiredClaims()) {
			PaperChat.send(player, PlayerMessages.claimsExpired(expiryRefresh.expiredClaimIds().size()));
		}
		this.runtime.services().notificationStore().deliverPendingNotifications(player, config);
		if (!config.gameplay.starterKitEnabled || claimStore.hasReceivedStarterKit(player.getUniqueId())) {
			return;
		}

		grantStarterKit(player, config.gameplay, claimStore);
	}

	private void grantStarterKit(Player player, GameplayConfig gameplayConfig, PaperClaimStore claimStore) {
		ItemStack claimWand = PaperClaimWandSupport.createClaimWand(gameplayConfig);
		Map<Integer, ItemStack> leftovers = player.getInventory().addItem(claimWand);
		boolean addedToInventory = leftovers.isEmpty();
		String wandName = PaperClaimWandSupport.claimWandName(gameplayConfig);
		if (!addedToInventory) {
			if (!gameplayConfig.dropStarterKitWhenInventoryFull) {
				PaperChat.send(player, PlayerMessages.starterKitInventoryFull(wandName));
				return;
			}
			for (ItemStack leftover : leftovers.values()) {
				player.getWorld().dropItem(player.getLocation(), leftover);
			}
		}

		claimStore.markStarterKitReceived(player.getUniqueId());
		PaperTitleMessageHelper.showHint(player, SafeZoneText.STARTER_KIT_READY_TITLE, SafeZoneText.starterKitHoldSubtitle(wandName));
		PaperChat.send(player, PlayerMessages.starterKitReady(wandName, !addedToInventory));
	}
}
