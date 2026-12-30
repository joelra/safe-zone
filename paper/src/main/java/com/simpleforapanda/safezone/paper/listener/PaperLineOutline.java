package com.simpleforapanda.safezone.paper.listener;

import com.simpleforapanda.safezone.manager.ClaimOutline;
import com.simpleforapanda.safezone.manager.ClaimOutline.Area;
import com.simpleforapanda.safezone.manager.ClaimOutline.Segment;
import com.simpleforapanda.safezone.manager.ShownOutline;
import org.bukkit.Color;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * The glowing claim outline one player sees. Paper's API cannot show an entity without adding it to
 * the world, so these are real displays that nobody else is sent and that are never saved.
 */
final class PaperLineOutline {
	/** The distance at which servers stop sending displays by default. */
	private static final int MAX_DISTANCE = 128;

	private final Plugin plugin;
	private final Player player;
	private final World world;
	/** Replaced displays, kept for one more update: new ones only appear on the client a tick later. */
	private List<BlockDisplay> retired = new ArrayList<>();
	private final ShownOutline<BlockDisplay> shown = new ShownOutline<>(new ShownOutline.Displays<>() {
		@Override
		public BlockDisplay show(Segment segment) {
			return spawn(segment);
		}

		@Override
		public void hide(BlockDisplay display) {
			PaperLineOutline.this.retired.add(display);
		}

		@Override
		public boolean exists(BlockDisplay display) {
			return display.isValid(); // Unloading a chunk or a command such as /kill removes them.
		}
	});

	PaperLineOutline(Plugin plugin, Player player) {
		this.plugin = plugin;
		this.player = player;
		this.world = player.getWorld();
	}

	/** Whether the player is still in the world this outline was made in. */
	boolean isFor(Player player) {
		return this.player == player && this.world.equals(player.getWorld());
	}

	void update(List<Area> areas) {
		removeRetired();
		Location feet = this.player.getLocation();
		this.shown.update(areas, feet.getBlockX(), feet.getBlockY(), feet.getBlockZ(), MAX_DISTANCE, new WorldTerrain(this.world));
	}

	/** Removes displays replaced by the last update. Call this every few ticks. */
	void removeRetired() {
		this.retired.forEach(BlockDisplay::remove);
		this.retired = new ArrayList<>();
	}

	void clear() {
		this.shown.clear();
		removeRetired();
	}

	int count() {
		return this.shown.segments().size();
	}

	private BlockDisplay spawn(Segment segment) {
		double entityY = this.world.getMaxHeight() + ClaimOutline.DISPLAY_HEIGHT_ABOVE_WORLD;
		BlockDisplay display = this.world.spawn(new Location(this.world, segment.x(), entityY, segment.z()), BlockDisplay.class, spawned -> {
			spawned.setVisibleByDefault(false);
			spawned.setPersistent(false);
			spawned.setBlock(Material.matchMaterial(segment.color().lineBlockId()).createBlockData());
			spawned.setTransformation(new Transformation(
				new Vector3f((float) (-segment.sizeX() / 2), (float) (segment.y() - entityY), (float) (-segment.sizeZ() / 2)),
				new Quaternionf(),
				new Vector3f((float) segment.sizeX(), (float) segment.sizeY(), (float) segment.sizeZ()),
				new Quaternionf()));
			spawned.setBrightness(new Display.Brightness(15, 15));
			spawned.setViewRange(ClaimOutline.DISPLAY_VIEW_RANGE);
			spawned.setGlowColorOverride(Color.fromRGB(segment.color().glowRgb()));
			spawned.setGlowing(true);
		});
		this.player.showEntity(this.plugin, display);
		return display;
	}

	/** Never loads chunks: unloaded ground is left out of the outline. */
	private record WorldTerrain(World world) implements ClaimOutline.Terrain {
		@Override
		public int surface(int x, int z) {
			return this.world.isChunkLoaded(x >> 4, z >> 4)
				? this.world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1
				: ClaimOutline.NOT_LOADED;
		}

		@Override
		public boolean isTreeOrOpen(int x, int y, int z) {
			if (y < this.world.getMinHeight()) {
				return false;
			}
			Block block = this.world.getBlockAt(x, y, z);
			Material type = block.getType();
			return Tag.LOGS.isTagged(type) || Tag.LEAVES.isTagged(type)
				|| type == Material.MUSHROOM_STEM || type == Material.RED_MUSHROOM_BLOCK || type == Material.BROWN_MUSHROOM_BLOCK
				|| block.isPassable() && !block.isLiquid();
		}

		@Override
		public boolean isSolid(int x, int y, int z) {
			return this.world.getBlockAt(x, y, z).getType().isOccluding();
		}
	}
}
