package com.simpleforapanda.safezone.paper.listener;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.PermissionResult;
import com.simpleforapanda.safezone.paper.runtime.PaperClaimStore;
import com.simpleforapanda.safezone.paper.runtime.PaperRuntime;
import com.simpleforapanda.safezone.paper.text.PaperChat;
import com.simpleforapanda.safezone.protection.ProtectionRules;
import com.simpleforapanda.safezone.text.PlayerMessages;
import com.simpleforapanda.safezone.text.RefusalLimiter;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.Optional;


public final class PaperProtectionListener implements Listener {
	private static final RefusalLimiter REFUSALS = new RefusalLimiter();

	private final PaperRuntime runtime;

	public PaperProtectionListener(PaperRuntime runtime) {
		this.runtime = runtime;
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onBlockBreak(BlockBreakEvent event) {
		if (!isDenied(event.getPlayer(), event.getBlock().getLocation())) {
			return;
		}

		event.setCancelled(true);
		sendBlockedMessage(event.getPlayer());
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onBlockPlace(BlockPlaceEvent event) {
		if (hasDeniedPlacement(event)) {
			event.setCancelled(true);
			denyItemUse(event.getPlayer());
		}
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onPlayerInteract(PlayerInteractEvent event) {
		if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
			return;
		}

		Block clickedBlock = event.getClickedBlock();
		if (clickedBlock == null) {
			return;
		}

		if (event.getHand() == EquipmentSlot.HAND
			&& PaperClaimWandSupport.isClaimWand(event.getItem(), this.runtime.services().configService().current().gameplay)) {
			return;
		}

		// Where a block or fluid ends up is checked by the place and bucket events.
		boolean allowed = switch (ProtectionRules.click(isDenied(event.getPlayer(), clickedBlock.getLocation()) || isOtherChestHalfDenied(event.getPlayer(), clickedBlock),
			event.getItem() != null && usesPlacementTarget(event.getMaterial()), event.getPlayer().isSneaking())) {
			case ALLOW -> true;
			// Bukkit cannot use the held item alone, so this only works on blocks that ignore clicks.
			case ITEM_ONLY -> !reactsToClick(clickedBlock.getType());
			case DENY -> false;
		};
		if (allowed) {
			return;
		}

		cancelInteraction(event);
		denyItemUse(event.getPlayer());
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onPlayerBucketEmpty(PlayerBucketEmptyEvent event) {
		if (!isDenied(event.getPlayer(), event.getBlock().getLocation())) {
			return;
		}

		event.setCancelled(true);
		denyItemUse(event.getPlayer());
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onPlayerBucketFill(PlayerBucketFillEvent event) {
		if (!isDenied(event.getPlayer(), event.getBlockClicked().getLocation())) {
			return;
		}

		event.setCancelled(true);
		denyItemUse(event.getPlayer());
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onBlockFromTo(BlockFromToEvent event) {
		if (!event.getBlock().isLiquid()) {
			return;
		}

		if (ProtectionRules.stopsFluid(claimAt(event.getBlock()), claimAt(event.getToBlock()))) {
			event.setCancelled(true);
		}
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onBlockIgnite(BlockIgniteEvent event) {
		if (!switch (event.getCause()) {
			case SPREAD, LAVA, EXPLOSION -> true;
			default -> false;
		}) {
			return;
		}

		if (ProtectionRules.stopsFire(claimAt(event.getBlock()))) {
			event.setCancelled(true);
		}
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onBlockSpread(BlockSpreadEvent event) {
		Material sourceType = event.getSource().getType();
		if (sourceType != Material.FIRE && sourceType != Material.SOUL_FIRE) {
			return;
		}

		if (ProtectionRules.stopsFire(claimAt(event.getBlock()))) {
			event.setCancelled(true);
		}
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onBlockBurn(BlockBurnEvent event) {
		if (ProtectionRules.stopsFire(claimAt(event.getBlock()))) {
			event.setCancelled(true);
		}
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onEntityExplode(EntityExplodeEvent event) {
		event.blockList().removeIf(block -> ProtectionRules.stopsExplodedBlock(claimAt(block)));
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onBlockExplode(BlockExplodeEvent event) {
		event.blockList().removeIf(block -> ProtectionRules.stopsExplodedBlock(claimAt(block)));
	}

	@EventHandler
	public void onPlayerQuit(PlayerQuitEvent event) {
		REFUSALS.forget(event.getPlayer().getUniqueId());
	}

	/** Bukkit counts fences as interactable, but only leads use them, and claims are often fenced in. */
	private static boolean reactsToClick(Material type) {
		return type.isInteractable() && !Tag.FENCES.isTagged(type);
	}

	private boolean hasDeniedPlacement(BlockPlaceEvent event) {
		if (event instanceof BlockMultiPlaceEvent multiPlaceEvent) {
			for (BlockState blockState : multiPlaceEvent.getReplacedBlockStates()) {
				if (isDenied(event.getPlayer(), blockState.getLocation())) {
					return true;
				}
			}
			return false;
		}

		return isDenied(event.getPlayer(), event.getBlockPlaced().getLocation())
			|| isOtherChestHalfDenied(event.getPlayer(), event.getBlockPlaced());
	}

	/** Either half of a double chest gives access to all of it, so both must be allowed. */
	private boolean isOtherChestHalfDenied(Player player, Block block) {
		if (!(block.getBlockData() instanceof Chest chest) || chest.getType() == Chest.Type.SINGLE) {
			return false;
		}
		BlockFace right = switch (chest.getFacing()) {
			case NORTH -> BlockFace.EAST;
			case EAST -> BlockFace.SOUTH;
			case SOUTH -> BlockFace.WEST;
			default -> BlockFace.NORTH;
		};
		BlockFace otherHalf = chest.getType() == Chest.Type.LEFT ? right : right.getOppositeFace();
		return isDenied(player, block.getRelative(otherHalf).getLocation());
	}

	private boolean isDenied(Player player, Location location) {
		return claimStore().getPermission(player, location) == PermissionResult.DENIED;
	}

	private Optional<ClaimData> claimAt(Block block) {
		return claimStore().getClaimAt(block.getLocation());
	}

	private PaperClaimStore claimStore() {
		return this.runtime.services().claimStore();
	}

	private static void cancelInteraction(PlayerInteractEvent event) {
		event.setUseInteractedBlock(Event.Result.DENY);
		event.setUseItemInHand(Event.Result.DENY);
		event.setCancelled(true);
	}

	private static boolean isBucket(Material material) {
		return material == Material.BUCKET || material.name().endsWith("_BUCKET");
	}

	private static boolean usesPlacementTarget(Material material) {
		return material.isBlock() || isBucket(material);
	}

	public static void sendBlockedMessage(Player player) {
		if (REFUSALS.shouldSend(player.getUniqueId(), PlayerMessages.blocked())) {
			PaperChat.send(player, PlayerMessages.blocked());
		}
	}

	private static void denyItemUse(Player player) {
		sendBlockedMessage(player);
		player.updateInventory();
	}
}
