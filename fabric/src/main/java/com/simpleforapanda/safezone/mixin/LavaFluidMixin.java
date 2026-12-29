package com.simpleforapanda.safezone.mixin;

import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.protection.ProtectionRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LavaFluid.class)
public abstract class LavaFluidMixin {
	/** Lava's random tick only places blocks to start fires. */
	@Redirect(
		method = "randomTick",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerLevel;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"
		)
	)
	private boolean safezone$preventClaimLavaFire(ServerLevel level, BlockPos pos, BlockState state) {
		ClaimManager claimManager = ClaimManager.getInstance();
		if (claimManager.isLoaded() && ProtectionRules.stopsFire(claimManager.getClaimAt(level, pos))) {
			return false;
		}

		return level.setBlockAndUpdate(pos, state);
	}
}
