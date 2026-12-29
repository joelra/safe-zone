package com.simpleforapanda.safezone.mixin;

import com.simpleforapanda.safezone.manager.ClaimEntityProtection;
import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.protection.ProtectionRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
//? if <26.4
/*import net.minecraft.world.entity.player.Player;*/
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.AbstractWindCharge;
import net.minecraft.world.level.ServerExplosion;
//? if <26.4
/*import net.minecraft.world.phys.Vec3;*/
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
//? if <26.4
/*import java.util.Map;*/

@Mixin(ServerExplosion.class)
public abstract class ServerExplosionMixin {
	@Inject(method = "interactWithBlocks", at = @At("HEAD"))
	private void safezone$filterClaimBlocks(List<BlockPos> explodedPositions, CallbackInfo ci) {
		if (!ClaimManager.getInstance().isLoaded()) {
			return;
		}

		explodedPositions.removeIf(pos -> ProtectionRules.stopsExplodedBlock(
			ClaimManager.getInstance().getClaimAt(((ServerExplosion) (Object) this).level(), pos)));
	}

	@Inject(method = "createFire", at = @At("HEAD"))
	private void safezone$filterClaimFire(List<BlockPos> explodedPositions, CallbackInfo ci) {
		if (!ClaimManager.getInstance().isLoaded()) {
			return;
		}

		explodedPositions.removeIf(pos -> ProtectionRules.stopsFire(
			ClaimManager.getInstance().getClaimAt(((ServerExplosion) (Object) this).level(), pos)));
	}

	@Redirect(
		method = "hurtEntities",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z"
		)
	)
	private boolean safezone$protectClaimExplosionDamage(Entity entity, ServerLevel level, DamageSource damageSource, float damage) {
		if (ClaimEntityProtection.shouldBlockExplosionDamage(entity, damageSource)) {
			return false;
		}

		return entity.hurtServer(level, damageSource, damage);
	}

	// Knockback hooks differ per version, but all decide per affected entity:
	// - 26.4+ gates both the server-side push and the player's knockback packet on isPushedByExplosions.
	// - 26.3 pushes through Entity.pushFromExplosion, older versions through Entity.push; both
	//   collect player knockback in the hitPlayers map instead.
	//? if >=26.4 {
	@Redirect(
		method = "hurtEntities",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;isPushedByExplosions()Z"
		)
	)
	private boolean safezone$blockClaimExplosionMovement(Entity entity) {
		return entity.isPushedByExplosions() && !safezone$shouldBlockMovement(entity);
	}
	//?} else if >=26.3 {
	/*@Redirect(
		method = "hurtEntities",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;pushFromExplosion(Lnet/minecraft/world/phys/Vec3;)V"
		)
	)
	private void safezone$blockClaimExplosionMovement(Entity entity, Vec3 pushVector) {
		if (safezone$shouldBlockMovement(entity)) {
			return;
		}

		entity.pushFromExplosion(pushVector);
	}
	*///?} else {
	/*@Redirect(
		method = "hurtEntities",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;push(Lnet/minecraft/world/phys/Vec3;)V"
		)
	)
	private void safezone$blockClaimExplosionMovement(Entity entity, Vec3 pushVector) {
		if (safezone$shouldBlockMovement(entity)) {
			return;
		}

		entity.push(pushVector);
	}
	*///?}

	//? if <26.4 {
	/*@Redirect(
		method = "hurtEntities",
		at = @At(
			value = "INVOKE",
			target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"
		)
	)
	private Object safezone$blockClaimPlayerExplosionKnockback(Map<Player, Vec3> hitPlayers, Object player, Object pushVector) {
		if (!(player instanceof Player targetPlayer)) {
			throw new IllegalStateException("Expected Player in explosion knockback redirect but got " + player);
		}
		if (!(pushVector instanceof Vec3 knockbackVector)) {
			throw new IllegalStateException("Expected Vec3 in explosion knockback redirect but got " + pushVector);
		}
		if (safezone$shouldBlockMovement(targetPlayer)) {
			return null;
		}

		return hitPlayers.put(targetPlayer, knockbackVector);
	}
	*///?}

	// Wind charges (and Breeze wind bursts) are a movement mechanic, not block griefing —
	// by default their knockback is never suppressed (issues #5 and #6); admins can opt
	// into suppressing it inside claims via windChargeKnockbackInClaims=false. They are
	// distinguished from TNT/creeper explosions by their damage type / source projectile.
	@Unique
	private boolean safezone$shouldBlockMovement(Entity entity) {
		return safezone$isWindChargeExplosion()
			? ClaimEntityProtection.shouldBlockWindChargeMovement(entity)
			: ClaimEntityProtection.shouldBlockExplosionMovement(entity);
	}

	@Unique
	private boolean safezone$isWindChargeExplosion() {
		ServerExplosion self = (ServerExplosion) (Object) this;
		return self.getDirectSourceEntity() instanceof AbstractWindCharge
			|| self.getDamageSource().is(DamageTypes.WIND_CHARGE);
	}
}
