package com.simpleforapanda.safezone.manager;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.PermissionResult;
import com.simpleforapanda.safezone.protection.ProtectionRules.Subject;
import com.simpleforapanda.safezone.protection.ProtectionRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;

import java.util.Optional;

public final class ClaimEntityProtection {
	private ClaimEntityProtection() {
	}

	public static boolean shouldBlockExplosionDamage(Entity entity, DamageSource damageSource) {
		return damageSource.is(DamageTypeTags.IS_EXPLOSION) && shouldIgnoreExplosion(entity);
	}

	public static boolean shouldIgnoreExplosion(Entity entity) {
		return ClaimManager.getInstance().isLoaded() && ProtectionRules.stopsExplosionDamage(subject(entity), claim(entity), permission(entity));
	}

	public static boolean shouldBlockExplosionMovement(Entity entity) {
		return ClaimManager.getInstance().isLoaded() && ProtectionRules.stopsExplosionKnockback(subject(entity), claim(entity), permission(entity));
	}

	public static boolean shouldBlockWindChargeMovement(Entity entity) {
		ClaimManager claimManager = ClaimManager.getInstance();
		return claimManager.isLoaded() && ProtectionRules.stopsWindCharge(subject(entity), claim(entity),
			claimManager.getGameplayConfig().windChargeKnockbackInClaims);
	}

	private static Subject subject(Entity entity) {
		if (entity instanceof ServerPlayer) {
			return Subject.PLAYER;
		}
		return entity instanceof BlockAttachedEntity || entity instanceof VehicleEntity || entity instanceof ArmorStand
			? Subject.DECORATION : Subject.OTHER;
	}

	private static Optional<ClaimData> claim(Entity entity) {
		BlockPos pos = entity instanceof BlockAttachedEntity attached ? attached.getPos() : entity.blockPosition();
		return ClaimManager.getInstance().getClaimAt(entity.level(), pos);
	}

	private static PermissionResult permission(Entity entity) {
		return entity instanceof ServerPlayer player
			? ClaimManager.getInstance().canBuild(player, player.blockPosition())
			: PermissionResult.DENIED;
	}
}
