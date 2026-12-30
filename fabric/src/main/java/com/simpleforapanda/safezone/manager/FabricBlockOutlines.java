package com.simpleforapanda.safezone.manager;

import com.simpleforapanda.safezone.manager.ClaimOutline.Area;
import com.simpleforapanda.safezone.manager.ClaimOutline.Color;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Draws claim outlines as ghost blocks: block changes that only the viewing player is sent. */
final class FabricBlockOutlines {
	private static final int LOCAL_VERTICAL_SEARCH = 6;

	private final Map<UUID, Map<BlockPos, BlockState>> shown = new HashMap<>();
	private final Set<UUID> redrawRequests = new HashSet<>();

	/** Resends the player's whole outline on the next pass. */
	void requestRedraw(ServerPlayer player) {
		if (this.shown.containsKey(player.getUUID())) {
			this.redrawRequests.add(player.getUUID());
		}
	}

	Set<BlockPos> positions(ServerPlayer player) {
		return Set.copyOf(this.shown.getOrDefault(player.getUUID(), Map.of()).keySet());
	}

	/**
	 * Replaces what the player sees with these areas.
	 *
	 * @param focus the block whose height the outline follows when it is not on the surface
	 */
	void update(ServerPlayer player, List<Area> areas, BlockPos focus, int maxStep, long pass) {
		Map<BlockPos, BlockState> desired = new HashMap<>();
		if (!areas.isEmpty()) {
			ServerLevel level = (ServerLevel) player.level();
			PreviewContext context = createPreviewContext(player, focus);
			for (Area area : areas) {
				BlockState edge = blockState(area.color());
				BlockState corner = blockState(area.color().corner());
				BlockOutline.forEachMarker(area.fixedX(), area.otherX(), area.fixedZ(), area.otherZ(), maxStep,
					context.viewerX(), context.viewerZ(),
					(x, z, isCorner) -> addMarker(desired, level, context, x, z, isCorner ? corner : edge));
			}
		}
		send(player, desired, pass);
	}

	private static BlockState blockState(Color color) {
		return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(color.ghostBlockId())).defaultBlockState();
	}

	private static void addMarker(Map<BlockPos, BlockState> desiredPreview, ServerLevel level, PreviewContext context,
		int x, int z, BlockState state) {
		if (!level.hasChunk(x >> 4, z >> 4)) {
			return; // Never load chunks just to draw an outline.
		}
		BlockPos anchorPos = resolveAnchor(level, context, x, z);
		if (anchorPos != null) {
			desiredPreview.put(anchorPos, state);
		}
	}

	private void send(ServerPlayer player, Map<BlockPos, BlockState> desired, long pass) {
		Map<BlockPos, BlockState> previous = this.shown.getOrDefault(player.getUUID(), Map.of());

		Map<BlockPos, BlockState> changes = new HashMap<>();
		BlockOutline.sendUpdates(previous, desired, pass,
			pos -> BlockOutline.resendGroup(pos.getX(), pos.getZ()), this.redrawRequests.remove(player.getUUID()),
			pos -> {
				// Clients forget markers in unloaded chunks, so there is nothing to restore there.
				if (((ServerLevel) player.level()).hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
					changes.put(pos, player.level().getBlockState(pos));
				}
			},
			changes::put);
		BlockChangePackets.group(changes).forEach(player.connection::send);

		if (desired.isEmpty()) {
			this.shown.remove(player.getUUID());
		} else {
			this.shown.put(player.getUUID(), new HashMap<>(desired));
		}
	}

	private static PreviewContext createPreviewContext(ServerPlayer player, BlockPos focusPos) {
		ServerLevel level = (ServerLevel) player.level();
		return new PreviewContext(shouldUseSurfaceAnchors(level, player, focusPos), focusPos.getY(),
			player.getBlockX(), player.getBlockZ());
	}

	private static boolean shouldUseSurfaceAnchors(ServerLevel level, ServerPlayer player, BlockPos focusPos) {
		if (level.canSeeSky(player.blockPosition().above()) || level.canSeeSky(focusPos.above())) {
			return true;
		}

		int surfaceAnchorY = getSurfaceAnchorY(level, player.getBlockX(), player.getBlockZ());
		return surfaceAnchorY >= level.getMinY() && player.getY() >= surfaceAnchorY + 4;
	}

	private static BlockPos resolveAnchor(ServerLevel level, PreviewContext context, int x, int z) {
		if (context.useSurfaceAnchors()) {
			int surfaceY = getSurfaceAnchorY(level, x, z);
			if (surfaceY < level.getMinY()) {
				return null;
			}
			return resolveVisiblePreviewPos(level, new BlockPos(x, surfaceY, z));
		}

		int baseY = Math.max(level.getMinY(), Math.min(context.referenceY(), level.getMaxY() - 1));
		for (int offset = 0; offset <= LOCAL_VERTICAL_SEARCH; offset++) {
			int belowY = baseY - offset;
			if (belowY >= level.getMinY()) {
				BlockPos belowPos = new BlockPos(x, belowY, z);
				if (isSolidAnchor(level, belowPos)) {
					return resolveVisiblePreviewPos(level, belowPos);
				}
			}

			if (offset == 0) {
				continue;
			}

			int aboveY = baseY + offset;
			if (aboveY < level.getMaxY()) {
				BlockPos abovePos = new BlockPos(x, aboveY, z);
				if (isSolidAnchor(level, abovePos)) {
					return resolveVisiblePreviewPos(level, abovePos);
				}
			}
		}

		return null;
	}

	private static BlockPos resolveVisiblePreviewPos(ServerLevel level, BlockPos supportPos) {
		BlockPos coverPos = supportPos.above();
		if (coverPos.getY() >= level.getMaxY()) {
			return supportPos;
		}

		BlockState coverState = level.getBlockState(coverPos);
		if (isSnowCover(coverState)) {
			return coverPos;
		}

		return supportPos;
	}

	private static boolean isSnowCover(BlockState state) {
		return state.is(Blocks.SNOW);
	}

	private static int getSurfaceAnchorY(ServerLevel level, int x, int z) {
		int height = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
		return Math.max(height, level.getMinY() - 1);
	}

	private static boolean isSolidAnchor(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return !state.isAir() && state.isSolidRender() && state.isFaceSturdy(level, pos, Direction.UP);
	}

	private record PreviewContext(boolean useSurfaceAnchors, int referenceY, int viewerX, int viewerZ) {
	}
}
