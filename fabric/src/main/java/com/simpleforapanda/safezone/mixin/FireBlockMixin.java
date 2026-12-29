package com.simpleforapanda.safezone.mixin;

import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.protection.ProtectionRules;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FireBlock.class)
public abstract class FireBlockMixin {
	@Inject(method = "checkBurnOut", at = @At("HEAD"), cancellable = true)
	private void safezone$preventClaimBurn(Level level, BlockPos pos, int chance, RandomSource random, int age, CallbackInfo ci) {
		if (!level.isClientSide() && ClaimManager.getInstance().isLoaded()
			&& ProtectionRules.stopsFire(ClaimManager.getInstance().getClaimAt(level, pos))) {
			ci.cancel();
		}
	}

	/** Fire spreads into an air block only when that block has ignite odds. */
	@Inject(method = "getIgniteOdds(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)I", at = @At("HEAD"), cancellable = true)
	private void safezone$preventClaimFireSpread(LevelReader level, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
		ClaimManager claimManager = ClaimManager.getInstance();
		if (claimManager.isLoaded() && ProtectionRules.stopsFire(claimManager.getClaimAt(level, pos))) {
			cir.setReturnValue(0);
		}
	}
}
