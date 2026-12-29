package com.simpleforapanda.safezone.paper.ui;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.paper.runtime.PaperClaimStore;
import com.simpleforapanda.safezone.paper.text.PaperChat;
import com.simpleforapanda.safezone.text.ChatLine.Color;
import com.simpleforapanda.safezone.text.ChatLine;
import com.simpleforapanda.safezone.text.SafeZoneText;
import com.simpleforapanda.safezone.ui.TrustMenuView.KnownPlayer;
import com.simpleforapanda.safezone.ui.TrustMenuView;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static net.kyori.adventure.text.Component.text;

/** Draws the Build Access menu; {@link TrustMenuView} decides what is in it. */
public final class PaperTrustMenuService implements Listener {
	private final PaperClaimStore claimStore;

	public PaperTrustMenuService(PaperClaimStore claimStore) {
		this.claimStore = Objects.requireNonNull(claimStore, "claimStore");
	}

	/** Opens the menu, or tells the player why they may not use it. */
	public void open(Player player, String claimId) {
		Optional<ChatLine> refusal = TrustMenuView.refusal(this.claimStore.service(), claimId, player.getUniqueId(), PaperClaimStore.isAdmin(player));
		if (refusal.isPresent()) {
			PaperChat.send(player, refusal.get());
			return;
		}
		Menu menu = new Menu(claimId);
		menu.draw(this.claimStore.getClaim(claimId).orElseThrow(), 0);
		player.openInventory(menu.getInventory());
	}

	@EventHandler(ignoreCancelled = true)
	public void onInventoryClick(InventoryClickEvent event) {
		if (!(event.getWhoClicked() instanceof Player player) || !(event.getView().getTopInventory().getHolder() instanceof Menu menu)) {
			return;
		}

		event.setCancelled(true);
		int slot = event.getRawSlot();
		int page = menu.view.page();
		TrustMenuView.Entry entry = menu.view.heads().get(slot);
		if (slot == TrustMenuView.PREVIOUS_SLOT && menu.view.hasPrevious()) {
			page--;
		} else if (slot == TrustMenuView.NEXT_SLOT && menu.view.hasNext()) {
			page++;
		} else if (entry != null) {
			TrustMenuView.ClickResult result = TrustMenuView.toggle(this.claimStore.service(), menu.claimId, player.getUniqueId(),
				PaperClaimStore.isAdmin(player), entry);
			PaperChat.send(player, result.message());
			if (result.close()) {
				player.closeInventory();
				return;
			}
		} else {
			return;
		}

		Optional<ClaimData> claim = this.claimStore.getClaim(menu.claimId);
		if (claim.isEmpty()) {
			player.closeInventory();
			return;
		}
		menu.draw(claim.get(), page);
	}

	@EventHandler(ignoreCancelled = true)
	public void onInventoryDrag(InventoryDragEvent event) {
		if (event.getView().getTopInventory().getHolder() instanceof Menu) {
			event.setCancelled(true);
		}
	}

	private static ItemStack item(Material material, ChatLine name, List<ChatLine> lore) {
		ItemStack stack = new ItemStack(material);
		ItemMeta meta = stack.getItemMeta();
		meta.displayName(PaperChat.itemText(name));
		if (!lore.isEmpty()) {
			meta.lore(lore.stream().map(PaperChat::itemText).toList());
		}
		stack.setItemMeta(meta);
		return stack;
	}

	private static ItemStack head(TrustMenuView.Entry entry) {
		ItemStack stack = item(Material.PLAYER_HEAD, TrustMenuView.headName(entry), TrustMenuView.headLore(entry));
		SkullMeta meta = (SkullMeta) stack.getItemMeta();
		meta.setOwningPlayer(Bukkit.getOfflinePlayer(entry.id()));
		if (entry.trusted()) {
			meta.addEnchant(Enchantment.UNBREAKING, 1, true);
			meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
		}
		stack.setItemMeta(meta);
		return stack;
	}

	private static final class Menu implements InventoryHolder {
		private final String claimId;
		private final Inventory inventory = Bukkit.createInventory(this, TrustMenuView.SLOTS, text(SafeZoneText.TRUST_MENU_TITLE));
		/** Looked up once, when the menu opens. */
		private final List<KnownPlayer> offlinePlayers = Stream.of(Bukkit.getOfflinePlayers())
			.map(player -> new KnownPlayer(player.getUniqueId(), player.getName(), false))
			.toList();
		private TrustMenuView view;

		private Menu(String claimId) {
			this.claimId = claimId;
		}

		@Override
		public Inventory getInventory() {
			return this.inventory;
		}

		private void draw(ClaimData claim, int page) {
			Set<UUID> onlineIds = new HashSet<>();
			Bukkit.getOnlinePlayers().forEach(player -> onlineIds.add(player.getUniqueId()));
			this.view = TrustMenuView.create(claim, Stream.concat(
				Bukkit.getOnlinePlayers().stream().map(player -> new KnownPlayer(player.getUniqueId(), player.getName(), true)),
				this.offlinePlayers.stream().filter(player -> !onlineIds.contains(player.id()))).toList(), page);

			this.inventory.clear();
			drawHeader(0, Material.LIME_STAINED_GLASS_PANE, this.view.trustedLabel());
			drawHeader(this.view.otherHeader(), Material.GRAY_STAINED_GLASS_PANE, this.view.otherLabel());
			this.view.heads().forEach((slot, entry) -> this.inventory.setItem(slot, head(entry)));
			this.inventory.setItem(TrustMenuView.INFO_SLOT, item(Material.BOOK, TrustMenuView.infoTitle(), this.view.infoLore()));
			if (this.view.hasPrevious()) {
				this.inventory.setItem(TrustMenuView.PREVIOUS_SLOT, item(Material.ARROW, TrustMenuView.previousTitle(), List.of()));
			}
			if (this.view.hasNext()) {
				this.inventory.setItem(TrustMenuView.NEXT_SLOT, item(Material.ARROW, TrustMenuView.nextTitle(), List.of()));
			}
		}

		private void drawHeader(int startSlot, Material pane, ChatLine label) {
			for (int column = 0; column < TrustMenuView.ROW; column++) {
				boolean middle = column == TrustMenuView.ROW / 2;
				this.inventory.setItem(startSlot + column, item(pane, middle ? label : ChatLine.of(" ", Color.WHITE), List.of()));
			}
		}
	}
}
