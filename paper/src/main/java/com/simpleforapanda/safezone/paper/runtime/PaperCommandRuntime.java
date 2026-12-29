package com.simpleforapanda.safezone.paper.runtime;

import com.simpleforapanda.safezone.manager.CommonAuditService;
import com.simpleforapanda.safezone.manager.CommonClaimService;
import com.simpleforapanda.safezone.manager.CommonNotificationService;
import com.simpleforapanda.safezone.paper.listener.PaperClaimWandSupport;
import com.simpleforapanda.safezone.port.CommandRuntimePort;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;

/** Gives the shared commands access to the running plugin. */
record PaperCommandRuntime(PaperRuntime runtime, PaperPluginContext context) implements CommandRuntimePort {
	@Override
	public CommonClaimService claims() {
		return this.runtime.services().claimStore().service();
	}

	@Override
	public CommonNotificationService notifications() {
		return this.runtime.services().notificationStore().service();
	}

	@Override
	public CommonAuditService audit() {
		return this.runtime.services().auditLogger().service();
	}

	@Override
	public Path dataDirectory() {
		return this.context.paths().pluginDirectory();
	}

	@Override
	public String wandName() {
		return PaperClaimWandSupport.claimWandName(this.runtime.services().configService().current().gameplay);
	}

	@Override
	public void clearWandState(UUID playerId) {
		this.runtime.services().claimWandState().clearPlayer(playerId);
	}

	@Override
	public boolean toggleInspect(UUID playerId) {
		return this.runtime.services().adminInspectService().toggle(playerId);
	}

	@Override
	public Optional<String> onlinePlayerName(UUID playerId) {
		return Optional.ofNullable(Bukkit.getPlayer(playerId)).map(Player::getName);
	}

	@Override
	public void reload() {
		this.runtime.reload();
	}

	@Override
	public void logError(String message, Throwable error) {
		this.context.logger().log(Level.SEVERE, message, error);
	}
}
