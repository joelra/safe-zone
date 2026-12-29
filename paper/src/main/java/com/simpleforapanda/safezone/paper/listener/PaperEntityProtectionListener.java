package com.simpleforapanda.safezone.paper.listener;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.PermissionResult;
import com.simpleforapanda.safezone.paper.runtime.PaperClaimStore;
import com.simpleforapanda.safezone.paper.runtime.PaperRuntime;
import com.simpleforapanda.safezone.protection.ProtectionRules.Subject;
import com.simpleforapanda.safezone.protection.ProtectionRules;
import com.simpleforapanda.safezone.protection.RideableEntityClassifier;
import org.bukkit.entity.AbstractWindCharge;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityKnockbackByEntityEvent;
import org.bukkit.event.entity.EntityKnockbackEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.tag.DamageTypeTags;

import java.util.Optional;

public final class PaperEntityProtectionListener implements Listener {
	private final PaperRuntime runtime;
	private final RideableEntityClassifier<Entity> rideableEntityClassifier;

	public PaperEntityProtectionListener(PaperRuntime runtime) {
		this.runtime = runtime;
		this.rideableEntityClassifier = runtime.services().rideableEntityClassifier();
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onEntityDamage(EntityDamageEvent event) {
		if (!isExplosionDamage(event)) {
			return;
		}

		Entity entity = event.getEntity();
		if (ProtectionRules.stopsExplosionDamage(subject(entity), claimAt(entity), permission(entity))) {
			event.setCancelled(true);
		}
	}

	// The legacy Bukkit knockback event is deprecated for removal, but it is deliberately
	// used here: for explosion knockback Paper passes it the explosion's direct source
	// entity (the wind charge projectile), whereas the replacement Paper event only
	// carries the attacker (the throwing player/Breeze) — which cannot be distinguished
	// from e.g. a TNT igniter. Cancelling the legacy event propagates to the Paper event.
	// Revisit if a future Paper version removes the legacy event.
	@SuppressWarnings("removal")
	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onEntityKnockback(EntityKnockbackEvent event) {
		if (event.getCause() != EntityKnockbackEvent.KnockbackCause.EXPLOSION) {
			return;
		}

		Entity entity = event.getEntity();
		if (event instanceof EntityKnockbackByEntityEvent byEntity && byEntity.getSourceEntity() instanceof AbstractWindCharge) {
			boolean allowedInClaims = this.runtime.services().configService().current().gameplay.windChargeKnockbackInClaims;
			if (ProtectionRules.stopsWindCharge(subject(entity), claimAt(entity), allowedInClaims)) {
				event.setCancelled(true);
			}
			return;
		}

		if (ProtectionRules.stopsExplosionKnockback(subject(entity), claimAt(entity), permission(entity))) {
			event.setCancelled(true);
		}
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onHangingBreak(HangingBreakEvent event) {
		if (event.getCause() != HangingBreakEvent.RemoveCause.EXPLOSION) {
			return;
		}

		Entity entity = event.getEntity();
		if (ProtectionRules.stopsExplosionDamage(subject(entity), claimAt(entity), permission(entity))) {
			event.setCancelled(true);
		}
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
		handleRideableInteraction(event.getPlayer(), event.getRightClicked(), event.getHand(), event);
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onPlayerInteractAtEntity(PlayerInteractAtEntityEvent event) {
		handleRideableInteraction(event.getPlayer(), event.getRightClicked(), event.getHand(), event);
	}

	private static Subject subject(Entity entity) {
		if (entity instanceof Player) {
			return Subject.PLAYER;
		}
		return entity instanceof Hanging || entity instanceof ArmorStand || entity instanceof Boat || entity instanceof Minecart
			? Subject.DECORATION : Subject.OTHER;
	}

	private Optional<ClaimData> claimAt(Entity entity) {
		return claimStore().getClaimAt(entity.getLocation());
	}

	private PermissionResult permission(Entity entity) {
		return entity instanceof Player player ? claimStore().getPermission(player, player.getLocation()) : PermissionResult.DENIED;
	}

	private PaperClaimStore claimStore() {
		return this.runtime.services().claimStore();
	}

	private void handleRideableInteraction(Player player, Entity clicked, EquipmentSlot hand, Cancellable event) {
		if (hand != EquipmentSlot.HAND) {
			return;
		}
		if (!this.rideableEntityClassifier.isRideable(clicked)) {
			return;
		}
		if (claimStore().getPermission(player, clicked.getLocation()) != PermissionResult.DENIED) {
			return;
		}

		event.setCancelled(true);
		PaperProtectionListener.sendBlockedMessage(player);
	}

	/** The event's cause is not enough: explosions without a source entity are reported as CUSTOM. */
	private static boolean isExplosionDamage(EntityDamageEvent event) {
		return DamageTypeTags.IS_EXPLOSION.isTagged(event.getDamageSource().getDamageType());
	}
}
