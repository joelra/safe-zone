package com.simpleforapanda.safezone.mixin;

import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.protection.ProtectionRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlowingFluid.class)
public abstract class FlowingFluidMixin {
	@Inject(method = "spreadTo", at = @At("HEAD"), cancellable = true)
	private void safezone$blockCrossClaimFluidSpread(LevelAccessor level, BlockPos targetPos, BlockState targetState,
		Direction direction, FluidState fluidState, CallbackInfo ci) {
		ClaimManager claimManager = ClaimManager.getInstance();
		if (!claimManager.isLoaded()) {
			return;
		}

		BlockPos sourcePos = targetPos.relative(direction.getOpposite());
		if (ProtectionRules.stopsFluid(claimManager.getClaimAt(level, sourcePos), claimManager.getClaimAt(level, targetPos))) {
			ci.cancel();
		}
	}
}
