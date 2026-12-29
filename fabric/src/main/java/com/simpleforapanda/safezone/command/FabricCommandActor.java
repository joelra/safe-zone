package com.simpleforapanda.safezone.command;

import com.simpleforapanda.safezone.data.ClaimCoordinates;
import com.simpleforapanda.safezone.manager.ClaimManager;
import com.simpleforapanda.safezone.port.CommandActor;
import com.simpleforapanda.safezone.runtime.FabricServices;
import com.simpleforapanda.safezone.screen.TrustMenu;
import com.simpleforapanda.safezone.text.ChatLine;
import com.simpleforapanda.safezone.text.FabricChat;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

record FabricCommandActor(CommandSourceStack source, FabricServices services) implements CommandActor {
	static FabricCommandActor of(ServerPlayer player, FabricServices services) {
		return new FabricCommandActor(player.createCommandSourceStack(), services);
	}

	@Override
	public String name() {
		return this.source.getTextName();
	}

	@Override
	public Optional<UUID> playerId() {
		return Optional.ofNullable(this.source.getPlayer()).map(Entity::getUUID);
	}

	@Override
	public boolean isAdmin() {
		return ClaimManager.isAdmin(this.source.permissions());
	}

	@Override
	public Optional<ClaimCoordinates> claimPosition() {
		return Optional.ofNullable(this.source.getPlayer())
			.filter(player -> player.level().dimension() == Level.OVERWORLD)
			.map(player -> ClaimManager.coordinates(player.blockPosition()));
	}

	@Override
	public void send(ChatLine line) {
		this.source.sendSuccess(() -> FabricChat.component(line), false);
	}

	@Override
	public void sendFailure(ChatLine line) {
		this.source.sendFailure(FabricChat.component(line));
	}

	@Override
	public void announce(ChatLine line) {
		this.source.sendSuccess(() -> FabricChat.component(line), true);
	}

	@Override
	public void teleport(ClaimCoordinates column) {
		ServerPlayer player = player();
		// Claims exist only in the Overworld, wherever the player is right now.
		ServerLevel level = this.source.getServer().overworld();
		// Ask the chunk, which loads it. The level answers with the bottom of the world for unloaded areas.
		ChunkAccess chunk = level.getChunk(column.x() >> 4, column.z() >> 4);
		int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.x(), column.z()) + 1;
		BlockPos feet = new BlockPos(column.x(), y, column.z());
		if (!chunk.getBlockState(feet).isAir() || !chunk.getBlockState(feet.above()).isAir()) {
			// On top of a tree trunk or under low branches, so go above the leaves.
			y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, column.x(), column.z()) + 1;
		}
		player.teleportTo(level, column.x() + 0.5D, y, column.z() + 0.5D, Set.<Relative>of(), player.getYRot(), player.getXRot(), false);
	}

	@Override
	public void openTrustMenu(String claimId) {
		TrustMenu.open(player(), claimId, this.services.claimManager());
	}

	@Override
	public void giveWand() {
		this.services.claimWandHandler().giveWand(player());
	}

	private ServerPlayer player() {
		ServerPlayer player = this.source.getPlayer();
		if (player == null) {
			throw new IllegalStateException("Only players can do this");
		}
		return player;
	}
}
