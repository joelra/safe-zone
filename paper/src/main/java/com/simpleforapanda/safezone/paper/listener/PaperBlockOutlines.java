package com.simpleforapanda.safezone.paper.listener;

import com.simpleforapanda.safezone.data.ClaimCoordinates;
import com.simpleforapanda.safezone.manager.BlockOutline;
import com.simpleforapanda.safezone.manager.ClaimOutline.Area;
import com.simpleforapanda.safezone.manager.ClaimOutline.Color;
import io.papermc.paper.math.Position;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Draws claim outlines as ghost blocks: block changes that only the viewing player is sent. */
final class PaperBlockOutlines {
	private static final int LOCAL_VERTICAL_SEARCH = 6;
	private static final Map<Color, BlockData> BLOCKS = new EnumMap<>(Color.class);

	static {
		for (Color color : Color.values()) {
			BLOCKS.put(color, Material.matchMaterial(color.ghostBlockId()).createBlockData());
		}
	}

	private final Map<UUID, Map<PreviewBlockPos, BlockData>> shown = new ConcurrentHashMap<>();
	private final Set<UUID> redrawRequests = ConcurrentHashMap.newKeySet();

	/** Resends the player's whole outline on the next pass. */
	void requestRedraw(Player player) {
		if (this.shown.containsKey(player.getUniqueId())) {
			this.redrawRequests.add(player.getUniqueId());
		}
	}

	void forget(UUID playerId) {
		this.shown.remove(playerId);
		this.redrawRequests.remove(playerId);
	}

	int count(Player player) {
		return this.shown.getOrDefault(player.getUniqueId(), Map.of()).size();
	}

	/**
	 * Replaces what the player sees with these areas.
	 *
	 * @param focus the block whose height the outline follows when it is not on the surface
	 */
	void update(Player player, List<Area> areas, ClaimCoordinates focus, int maxStep, long pass) {
		Map<PreviewBlockPos, BlockData> desired = new HashMap<>();
		if (!areas.isEmpty()) {
			World world = player.getWorld();
			PreviewContext context = createPreviewContext(player, focus);
			for (Area area : areas) {
				BlockData edge = BLOCKS.get(area.color());
				BlockData corner = BLOCKS.get(area.color().corner());
				BlockOutline.forEachMarker(area.fixedX(), area.otherX(), area.fixedZ(), area.otherZ(), maxStep,
					context.viewerX(), context.viewerZ(),
					(x, z, isCorner) -> addMarker(desired, world, context, x, z, isCorner ? corner : edge));
			}
		}
		send(player, desired, pass);
	}

	private static void addMarker(
		Map<PreviewBlockPos, BlockData> desired,
		World world,
		PreviewContext context,
		int x,
		int z,
		BlockData state
	) {
		if (!world.isChunkLoaded(x >> 4, z >> 4)) {
			return; // Never load chunks just to draw an outline.
		}
		PreviewBlockPos anchorPos = resolveAnchor(world, context, x, z);
		if (anchorPos != null) {
			desired.put(anchorPos, state);
		}
	}

	private void send(Player player, Map<PreviewBlockPos, BlockData> desired, long pass) {
		Map<PreviewBlockPos, BlockData> previous = this.shown.getOrDefault(player.getUniqueId(), Map.of());

		World world = player.getWorld();
		Map<Position, BlockData> changes = new HashMap<>();
		BlockOutline.sendUpdates(previous, desired, pass,
			pos -> BlockOutline.resendGroup(pos.x(), pos.z()), this.redrawRequests.remove(player.getUniqueId()),
			pos -> {
				// Clients forget markers in unloaded chunks and other worlds, so there is nothing to restore there.
				if (world.getUID().equals(pos.worldId()) && world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) {
					changes.put(pos.toPosition(), world.getBlockAt(pos.x(), pos.y(), pos.z()).getBlockData());
				}
			},
			(pos, data) -> changes.put(pos.toPosition(), data));
		if (!changes.isEmpty()) {
			player.sendMultiBlockChange(changes); // Nearby changes share a packet.
		}

		if (desired.isEmpty()) {
			this.shown.remove(player.getUniqueId());
		} else {
			this.shown.put(player.getUniqueId(), new HashMap<>(desired));
		}
	}

	private static PreviewContext createPreviewContext(Player player, ClaimCoordinates focusPos) {
		return new PreviewContext(shouldUseSurfaceAnchors(player.getWorld(), player, focusPos), focusPos.y(),
			player.getLocation().getBlockX(), player.getLocation().getBlockZ());
	}

	private static boolean shouldUseSurfaceAnchors(World world, Player player, ClaimCoordinates focusPos) {
		int playerSurfaceY = getSurfaceAnchorY(world, player.getLocation().getBlockX(), player.getLocation().getBlockZ());
		if (playerSurfaceY >= world.getMinHeight() && player.getLocation().getBlockY() >= playerSurfaceY + 4) {
			return true;
		}

		int focusSurfaceY = getSurfaceAnchorY(world, focusPos.x(), focusPos.z());
		return focusSurfaceY >= world.getMinHeight() && focusPos.y() >= focusSurfaceY + 4;
	}

	private static PreviewBlockPos resolveAnchor(World world, PreviewContext context, int x, int z) {
		if (context.useSurfaceAnchors()) {
			int surfaceY = getSurfaceAnchorY(world, x, z);
			if (surfaceY < world.getMinHeight()) {
				return null;
			}
			return resolveVisiblePreviewPos(world, x, surfaceY, z);
		}

		int baseY = Math.max(world.getMinHeight(), Math.min(context.referenceY(), world.getMaxHeight() - 1));
		for (int offset = 0; offset <= LOCAL_VERTICAL_SEARCH; offset++) {
			int belowY = baseY - offset;
			if (belowY >= world.getMinHeight() && isSolidAnchor(world.getBlockAt(x, belowY, z))) {
				return resolveVisiblePreviewPos(world, x, belowY, z);
			}

			if (offset == 0) {
				continue;
			}

			int aboveY = baseY + offset;
			if (aboveY < world.getMaxHeight() && isSolidAnchor(world.getBlockAt(x, aboveY, z))) {
				return resolveVisiblePreviewPos(world, x, aboveY, z);
			}
		}

		return null;
	}

	private static PreviewBlockPos resolveVisiblePreviewPos(World world, int x, int supportY, int z) {
		int coverY = supportY + 1;
		if (coverY >= world.getMaxHeight()) {
			return new PreviewBlockPos(world.getUID(), x, supportY, z);
		}

		Block coverBlock = world.getBlockAt(x, coverY, z);
		if (isSnowCover(coverBlock)) {
			return new PreviewBlockPos(world.getUID(), x, coverY, z);
		}

		return new PreviewBlockPos(world.getUID(), x, supportY, z);
	}

	private static boolean isSnowCover(Block block) {
		return block.getType() == Material.SNOW;
	}

	private static int getSurfaceAnchorY(World world, int x, int z) {
		return world.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES).getY();
	}

	private static boolean isSolidAnchor(Block block) {
		return !block.isEmpty() && block.getType().isSolid();
	}

	private record PreviewContext(boolean useSurfaceAnchors, int referenceY, int viewerX, int viewerZ) {
	}

	private record PreviewBlockPos(UUID worldId, int x, int y, int z) {
		private Position toPosition() {
			return Position.block(this.x, this.y, this.z);
		}
	}
}
