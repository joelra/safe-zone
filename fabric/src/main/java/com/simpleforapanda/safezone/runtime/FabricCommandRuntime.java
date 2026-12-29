package com.simpleforapanda.safezone.runtime;

import com.simpleforapanda.safezone.SafeZone;
import com.simpleforapanda.safezone.manager.CommonAuditService;
import com.simpleforapanda.safezone.manager.CommonClaimService;
import com.simpleforapanda.safezone.manager.CommonNotificationService;
import com.simpleforapanda.safezone.manager.FabricPathLayout;
import com.simpleforapanda.safezone.port.CommandRuntimePort;
import net.minecraft.server.MinecraftServer;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

/** Gives the shared commands access to the running server. The services are replaced on every reload, so look them up each time. */
public record FabricCommandRuntime(FabricRuntime runtime) implements CommandRuntimePort {
	@Override
	public CommonClaimService claims() {
		return services().claimManager().service();
	}

	@Override
	public CommonNotificationService notifications() {
		return services().notificationManager().service();
	}

	@Override
	public CommonAuditService audit() {
		return services().auditLogger().service();
	}

	@Override
	public Path dataDirectory() {
		return FabricPathLayout.fromServer(server()).dataDirectory();
	}

	@Override
	public String wandName() {
		return services().claimWandHandler().wandName();
	}

	@Override
	public void clearWandState(UUID playerId) {
		services().claimWandHandler().clearPlayer(playerId);
	}

	@Override
	public boolean toggleInspect(UUID playerId) {
		return services().adminInspectService().toggle(playerId);
	}

	@Override
	public Optional<String> onlinePlayerName(UUID playerId) {
		return Optional.ofNullable(server().getPlayerList().getPlayer(playerId)).map(player -> player.getName().getString());
	}

	@Override
	public void reload() {
		this.runtime.reload(server());
	}

	@Override
	public void logError(String message, Throwable error) {
		SafeZone.LOGGER.error(message, error);
	}

	private FabricServices services() {
		return this.runtime.services();
	}

	private MinecraftServer server() {
		return services().claimManager().getServer();
	}
}
