package com.simpleforapanda.safezone.paper.command;

import com.simpleforapanda.safezone.data.ClaimCoordinates;
import com.simpleforapanda.safezone.paper.listener.PaperClaimWandSupport;
import com.simpleforapanda.safezone.paper.runtime.PaperClaimStore;
import com.simpleforapanda.safezone.paper.runtime.PaperRuntime;
import com.simpleforapanda.safezone.paper.text.PaperChat;
import com.simpleforapanda.safezone.port.CommandActor;
import com.simpleforapanda.safezone.text.ChatLine;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.UUID;

record PaperCommandActor(CommandSender sender, PaperRuntime runtime) implements CommandActor {
	@Override
	public String name() {
		return this.sender.getName();
	}

	@Override
	public Optional<UUID> playerId() {
		return this.sender instanceof Player player ? Optional.of(player.getUniqueId()) : Optional.empty();
	}

	@Override
	public boolean isAdmin() {
		return PaperClaimStore.isAdmin(this.sender);
	}

	@Override
	public Optional<ClaimCoordinates> claimPosition() {
		return this.sender instanceof Player player && claimStore().isClaimWorld(player.getWorld())
			? Optional.of(PaperClaimStore.coordinates(player.getLocation()))
			: Optional.empty();
	}

	@Override
	public void send(ChatLine line) {
		PaperChat.send(this.sender, line);
	}

	@Override
	public void sendFailure(ChatLine line) {
		send(line);
	}

	@Override
	public void announce(ChatLine line) {
		send(line);
	}

	@Override
	public void teleport(ClaimCoordinates column) {
		Player player = player();
		World world = claimStore().getClaimWorld().orElseThrow();
		int y = world.getHighestBlockYAt(column.x(), column.z(), HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1;
		if (!world.getBlockAt(column.x(), y, column.z()).isEmpty() || !world.getBlockAt(column.x(), y + 1, column.z()).isEmpty()) {
			// On top of a tree trunk or under low branches, so go above the leaves.
			y = world.getHighestBlockYAt(column.x(), column.z(), HeightMap.MOTION_BLOCKING) + 1;
		}
		player.teleport(new Location(world, column.x() + 0.5D, y, column.z() + 0.5D,
			player.getLocation().getYaw(), player.getLocation().getPitch()));
	}

	@Override
	public void openTrustMenu(String claimId) {
		this.runtime.services().trustMenuService().open(player(), claimId);
	}

	@Override
	public void giveWand() {
		PaperClaimWandSupport.giveWand(player(), this.runtime.services().configService().current().gameplay);
	}

	private PaperClaimStore claimStore() {
		return this.runtime.services().claimStore();
	}

	private Player player() {
		if (this.sender instanceof Player player) {
			return player;
		}
		throw new IllegalStateException("Only players can do this");
	}
}
