package com.simpleforapanda.safezone.screen;

import com.mojang.authlib.GameProfile;
import com.simpleforapanda.safezone.SafeZone;
import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.text.ChatLine.Color;
import com.simpleforapanda.safezone.text.ChatLine;
import com.simpleforapanda.safezone.text.FabricChat;
import com.simpleforapanda.safezone.text.SafeZoneText;
import com.simpleforapanda.safezone.ui.TrustMenuView.KnownPlayer;
import com.simpleforapanda.safezone.ui.TrustMenuView;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/** Draws the Build Access menu; {@link TrustMenuView} decides what is in it. */
public class TrustMenu extends AbstractContainerMenu {
	private static final String PLAYER_FILE_SUFFIX = ".dat";

	private final String claimId;
	private final ServerPlayer viewer;
	private final MinecraftServer server;
	private final ClaimManager claimManager;
	private final SimpleContainer container = new SimpleContainer(TrustMenuView.SLOTS);
	/** Read from disk once, when the menu opens. */
	private final List<KnownPlayer> offlinePlayers;
	private TrustMenuView view;

	private TrustMenu(int syncId, Inventory playerInventory, ServerPlayer viewer, ClaimData claim, ClaimManager claimManager) {
		super(MenuType.GENERIC_9x6, syncId);
		this.claimId = claim.claimId;
		this.viewer = viewer;
		this.claimManager = claimManager;
		this.server = claimManager.getServer();
		this.offlinePlayers = findPlayersWhoJoinedBefore(this.server);

		for (int slot = 0; slot < TrustMenuView.SLOTS; slot++) {
			int x = 8 + slot % TrustMenuView.ROW * 18;
			int y = 18 + slot / TrustMenuView.ROW * 18;
			// 26.4 added a Section argument describing which part of the menu a slot belongs to.
			//? if >=26.4 {
			this.addSlot(new Slot(this.container, slot, x, y, Slot.Section.CONTAINER) {
			//?} else {
			/*this.addSlot(new Slot(this.container, slot, x, y) {
			*///?}
				@Override
				public boolean mayPickup(Player player) {
					return false;
				}

				@Override
				public boolean mayPlace(ItemStack stack) {
					return false;
				}
			});
		}

		addStandardInventorySlots(playerInventory, 8, 140);
		draw(claim, 0);
	}

	/** Opens the menu, or tells the player why they may not use it. */
	public static void open(ServerPlayer player, String claimId, ClaimManager claimManager) {
		Optional<ChatLine> refusal = TrustMenuView.refusal(claimManager.service(), claimId, player.getUUID(), ClaimManager.isAdmin(player));
		if (refusal.isPresent()) {
			FabricChat.send(player, refusal.get());
			return;
		}
		ClaimData claim = claimManager.getClaim(claimId).orElseThrow();
		player.openMenu(new SimpleMenuProvider(
			(syncId, inventory, menuPlayer) -> new TrustMenu(syncId, inventory, player, claim, claimManager),
			Component.literal(SafeZoneText.TRUST_MENU_TITLE)));
	}

	@Override
	public void clicked(int slotIndex, int button, ContainerInput clickType, Player player) {
		if (clickType != ContainerInput.PICKUP || slotIndex < 0) {
			return;
		}

		int page = this.view.page();
		TrustMenuView.Entry entry = this.view.heads().get(slotIndex);
		if (slotIndex == TrustMenuView.PREVIOUS_SLOT && this.view.hasPrevious()) {
			page--;
		} else if (slotIndex == TrustMenuView.NEXT_SLOT && this.view.hasNext()) {
			page++;
		} else if (entry != null) {
			TrustMenuView.ClickResult result = TrustMenuView.toggle(this.claimManager.service(), this.claimId, this.viewer.getUUID(),
				ClaimManager.isAdmin(this.viewer), entry);
			FabricChat.send(this.viewer, result.message());
			if (result.close()) {
				this.viewer.closeContainer();
				return;
			}
		} else {
			return;
		}

		Optional<ClaimData> claim = this.claimManager.getClaim(this.claimId);
		if (claim.isEmpty()) {
			this.viewer.closeContainer();
			return;
		}
		draw(claim.get(), page);
		this.broadcastFullState();
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player player) {
		return true;
	}

	private void draw(ClaimData claim, int page) {
		Map<UUID, GameProfile> onlineProfiles = new LinkedHashMap<>();
		List<KnownPlayer> knownPlayers = new ArrayList<>();
		for (ServerPlayer player : this.server.getPlayerList().getPlayers()) {
			onlineProfiles.put(player.getUUID(), player.getGameProfile());
			knownPlayers.add(new KnownPlayer(player.getUUID(), player.getName().getString(), true));
		}
		this.offlinePlayers.stream().filter(player -> !onlineProfiles.containsKey(player.id())).forEach(knownPlayers::add);
		this.view = TrustMenuView.create(claim, knownPlayers, page);

		this.container.clearContent();
		//? if >=26.2 {
		drawHeader(0, Items.STAINED_GLASS_PANE.lime(), this.view.trustedLabel());
		drawHeader(this.view.otherHeader(), Items.STAINED_GLASS_PANE.gray(), this.view.otherLabel());
		//?} else {
		/*drawHeader(0, Items.LIME_STAINED_GLASS_PANE, this.view.trustedLabel());
		drawHeader(this.view.otherHeader(), Items.GRAY_STAINED_GLASS_PANE, this.view.otherLabel());
		*///?}
		this.view.heads().forEach((slot, entry) -> this.container.setItem(slot, head(entry, onlineProfiles.get(entry.id()))));
		this.container.setItem(TrustMenuView.INFO_SLOT, item(Items.BOOK, TrustMenuView.infoTitle(), this.view.infoLore()));
		if (this.view.hasPrevious()) {
			this.container.setItem(TrustMenuView.PREVIOUS_SLOT, item(Items.ARROW, TrustMenuView.previousTitle(), List.of()));
		}
		if (this.view.hasNext()) {
			this.container.setItem(TrustMenuView.NEXT_SLOT, item(Items.ARROW, TrustMenuView.nextTitle(), List.of()));
		}
	}

	private void drawHeader(int startSlot, Item pane, ChatLine label) {
		for (int column = 0; column < TrustMenuView.ROW; column++) {
			boolean middle = column == TrustMenuView.ROW / 2;
			this.container.setItem(startSlot + column, item(pane, middle ? label : ChatLine.of(" ", Color.WHITE), List.of()));
		}
	}

	private static ItemStack item(Item item, ChatLine name, List<ChatLine> lore) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.CUSTOM_NAME, FabricChat.component(name));
		if (!lore.isEmpty()) {
			stack.set(DataComponents.LORE, new ItemLore(lore.stream().<Component>map(FabricChat::component).toList()));
		}
		return stack;
	}

	/** @param onlineProfile carries the player's skin, or {@code null} if they are offline */
	private static ItemStack head(TrustMenuView.Entry entry, GameProfile onlineProfile) {
		ItemStack head = item(Items.PLAYER_HEAD, TrustMenuView.headName(entry), TrustMenuView.headLore(entry));
		head.set(DataComponents.PROFILE,
			ResolvableProfile.createResolved(onlineProfile != null ? onlineProfile : new GameProfile(entry.id(), entry.name())));
		if (entry.trusted()) {
			head.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		}
		return head;
	}

	/** Everyone with saved player data whose name the server still remembers. */
	private static List<KnownPlayer> findPlayersWhoJoinedBefore(MinecraftServer server) {
		Path directory = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
		if (!Files.isDirectory(directory)) {
			return List.of();
		}
		try (Stream<Path> files = Files.list(directory)) {
			return files.map(file -> file.getFileName().toString())
				.filter(name -> name.endsWith(PLAYER_FILE_SUFFIX))
				.map(name -> parsePlayerId(name.substring(0, name.length() - PLAYER_FILE_SUFFIX.length())))
				.flatMap(Optional::stream)
				.flatMap(playerId -> server.services().nameToIdCache().get(playerId).stream())
				.map(player -> new KnownPlayer(player.id(), player.name(), false))
				.toList();
		} catch (IOException exception) {
			SafeZone.LOGGER.warn("Could not list the players who joined before", exception);
			return List.of();
		}
	}

	private static Optional<UUID> parsePlayerId(String text) {
		try {
			return Optional.of(UUID.fromString(text));
		} catch (IllegalArgumentException ignored) {
			return Optional.empty(); // Some other file.
		}
	}
}
