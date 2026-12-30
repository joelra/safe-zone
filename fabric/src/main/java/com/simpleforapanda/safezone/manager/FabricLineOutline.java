package com.simpleforapanda.safezone.manager;

import com.mojang.math.Transformation;
import com.simpleforapanda.safezone.manager.ClaimOutline.Area;
import com.simpleforapanda.safezone.manager.ClaimOutline.Color;
import com.simpleforapanda.safezone.manager.ClaimOutline.Segment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Brightness;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Display;
//? if >=26.2 {
import net.minecraft.world.entity.EntityTypes;
//?} else {
/*import net.minecraft.world.entity.EntityType;
*///?}
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The glowing claim outline one player sees. Its displays only exist as packets to that player: they are
 * never added to the world.
 */
final class FabricLineOutline {
	/** Far enough for claims at the edge of the wand's range, near enough to keep large ones cheap. */
	private static final int MAX_DISTANCE = 256;
	/** Clients refuse bundles of more than 4096 packets. */
	private static final int MAX_BUNDLE_SIZE = 4000;
	/** Far above the ids the server gives real entities, which count up from 1. */
	private static final AtomicInteger NEXT_ENTITY_ID = new AtomicInteger(2_000_000_000);

	private final ServerPlayer player;
	private final ServerLevel level;
	private final List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
	private final List<Integer> hidden = new ArrayList<>();
	private final ShownOutline<Integer> shown = new ShownOutline<>(new ShownOutline.Displays<>() {
		@Override
		public Integer show(Segment segment) {
			return addDisplay(segment);
		}

		@Override
		public void hide(Integer entityId) {
			FabricLineOutline.this.hidden.add(entityId);
		}
	});

	FabricLineOutline(ServerPlayer player) {
		this.player = player;
		this.level = (ServerLevel) player.level();
	}

	/** Whether this still matches what the client has: a respawn or dimension change needs a new outline. */
	boolean isFor(ServerPlayer player) {
		return this.player == player && this.level == player.level();
	}

	void update(List<Area> areas) {
		this.shown.update(areas, this.player.getBlockX(), this.player.getBlockY(), this.player.getBlockZ(), MAX_DISTANCE,
			new LevelTerrain(this.level));
		send(this.player);
	}

	/** @param current the player's current entity, whose connection outlives a respawn */
	void clear(ServerPlayer current) {
		this.shown.clear();
		send(current);
	}

	boolean isEmpty() {
		return this.shown.isEmpty();
	}

	Set<Segment> segments() {
		return this.shown.segments();
	}

	private void send(ServerPlayer receiver) {
		if (!this.hidden.isEmpty()) {
			this.packets.add(new ClientboundRemoveEntitiesPacket(this.hidden.stream().mapToInt(Integer::intValue).toArray()));
			this.hidden.clear();
		}
		// Bundled, so clients apply the whole change in one frame.
		for (int start = 0; start < this.packets.size(); start += MAX_BUNDLE_SIZE) {
			receiver.connection.send(new ClientboundBundlePacket(
				List.copyOf(this.packets.subList(start, Math.min(this.packets.size(), start + MAX_BUNDLE_SIZE)))));
		}
		this.packets.clear();
	}

	private int addDisplay(Segment segment) {
		int entityId = NEXT_ENTITY_ID.getAndIncrement();
		double entityY = this.level.getMaxY() + ClaimOutline.DISPLAY_HEIGHT_ABOVE_WORLD;
		//? if >=26.2 {
		var type = EntityTypes.BLOCK_DISPLAY;
		//?} else {
		/*var type = EntityType.BLOCK_DISPLAY;
		*///?}
		Display.BlockDisplay display = new Display.BlockDisplay(type, this.level);
		// The setters are private, but the same values can be read from saved data.
		display.load(TagValueInput.create(ProblemReporter.DISCARDING, this.level.registryAccess(), displayData(segment, entityY)));
		this.packets.add(new ClientboundAddEntityPacket(entityId, UUID.randomUUID(), segment.x(), entityY, segment.z(),
			0, 0, type, 0, Vec3.ZERO, 0));
		this.packets.add(new ClientboundSetEntityDataPacket(entityId, display.getEntityData().getNonDefaultValues()));
		return entityId;
	}

	private static CompoundTag displayData(Segment segment, double entityY) {
		CompoundTag data = new CompoundTag();
		data.store(Display.BlockDisplay.TAG_BLOCK_STATE, BlockState.CODEC, blockState(segment.color()));
		data.store(Display.TAG_TRANSFORMATION, Transformation.EXTENDED_CODEC, new Transformation(
			new Vector3f((float) (-segment.sizeX() / 2), (float) (segment.y() - entityY), (float) (-segment.sizeZ() / 2)),
			new Quaternionf(),
			new Vector3f((float) segment.sizeX(), (float) segment.sizeY(), (float) segment.sizeZ()),
			new Quaternionf()));
		data.store(Display.TAG_BRIGHTNESS, Brightness.CODEC, new Brightness(15, 15));
		data.putFloat(Display.TAG_VIEW_RANGE, ClaimOutline.DISPLAY_VIEW_RANGE);
		data.putInt(Display.TAG_GLOW_COLOR_OVERRIDE, segment.color().glowRgb());
		data.putBoolean("Glowing", true);
		return data;
	}

	private static BlockState blockState(Color color) {
		return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(color.lineBlockId())).defaultBlockState();
	}

	/** Never loads chunks: unloaded ground is left out of the outline. */
	record LevelTerrain(ServerLevel level) implements ClaimOutline.Terrain {
		@Override
		public int surface(int x, int z) {
			return this.level.hasChunk(x >> 4, z >> 4)
				? this.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)
				: ClaimOutline.NOT_LOADED;
		}

		@Override
		public boolean isTreeOrOpen(int x, int y, int z) {
			if (y < this.level.getMinY()) {
				return false;
			}
			BlockState state = this.level.getBlockState(new BlockPos(x, y, z));
			return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)
				|| state.is(Blocks.MUSHROOM_STEM) || state.is(Blocks.RED_MUSHROOM_BLOCK) || state.is(Blocks.BROWN_MUSHROOM_BLOCK)
				|| state.getFluidState().isEmpty() && state.getCollisionShape(this.level, new BlockPos(x, y, z)).isEmpty();
		}

		@Override
		public boolean isSolid(int x, int y, int z) {
			return this.level.getBlockState(new BlockPos(x, y, z)).isSolidRender();
		}
	}
}
