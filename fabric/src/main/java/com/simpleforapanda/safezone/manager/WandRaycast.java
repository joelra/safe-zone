package com.simpleforapanda.safezone.manager;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Long-range block targeting for the claim wand.
 *
 * <p>Vanilla's {@code Entity.pick} loads (and generates) every chunk the ray enters. The wand
 * preview casts a ray several times a second, so unloaded chunks are treated as empty instead,
 * matching how Paper raycasts.
 */
public final class WandRaycast {
	private WandRaycast() {
	}

	public static Optional<BlockPos> findTarget(ServerPlayer player, int rangeBlocks) {
		Vec3 start = player.getEyePosition(0.0F);
		Vec3 end = start.add(player.getViewVector(0.0F).scale(rangeBlocks));
		BlockHitResult hit = new LoadedChunksView((ServerLevel) player.level())
			.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.BLOCK ? Optional.of(hit.getBlockPos()) : Optional.empty();
	}

	private record LoadedChunksView(ServerLevel level) implements BlockGetter {
		private LevelChunk loadedChunk(BlockPos pos) {
			return this.level.getChunkSource().getChunkNow(
				SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
		}

		@Override
		public BlockState getBlockState(BlockPos pos) {
			LevelChunk chunk = this.level.isOutsideBuildHeight(pos) ? null : loadedChunk(pos);
			return chunk == null ? Blocks.VOID_AIR.defaultBlockState() : chunk.getBlockState(pos);
		}

		@Override
		public FluidState getFluidState(BlockPos pos) {
			return getBlockState(pos).getFluidState();
		}

		@Override
		public BlockEntity getBlockEntity(BlockPos pos) {
			LevelChunk chunk = loadedChunk(pos);
			return chunk == null ? null : chunk.getBlockEntity(pos);
		}

		@Override
		public int getHeight() {
			return this.level.getHeight();
		}

		@Override
		public int getMinY() {
			return this.level.getMinY();
		}
	}
}
