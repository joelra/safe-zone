package com.simpleforapanda.safezone.manager;

import com.simpleforapanda.safezone.port.PathLayoutPort;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Keeps all Safe Zone files under one folder. */
public record TestPathLayout(Path root) implements PathLayoutPort {
	@Override
	public void ensureDirectories() {
		try {
			Files.createDirectories(pluginDirectory());
			Files.createDirectories(dataDirectory());
			Files.createDirectories(logDirectory());
		} catch (IOException exception) {
			throw new RuntimeException(exception);
		}
	}

	@Override
	public Path pluginDirectory() {
		return this.root;
	}

	@Override
	public Path dataDirectory() {
		return this.root.resolve("data");
	}

	@Override
	public Path logDirectory() {
		return this.root.resolve("logs");
	}

	@Override
	public Path configFile() {
		return this.root.resolve("config.json");
	}

	@Override
	public Path legacyGameplayConfigFile() {
		return this.root.resolve("gameplay.json");
	}

	@Override
	public Path legacyOpsSettingsFile() {
		return this.root.resolve("ops.json");
	}

	@Override
	public Path legacyClaimSettingsFile() {
		return this.root.resolve("claim-settings.json");
	}

	@Override
	public Path notificationsFile() {
		return dataDirectory().resolve("notifications.json");
	}

	@Override
	public Path claimsFile() {
		return dataDirectory().resolve("claims.json");
	}

	@Override
	public Path playerLimitsFile() {
		return dataDirectory().resolve("player_limits.json");
	}

	@Override
	public Path starterKitRecipientsFile() {
		return dataDirectory().resolve("starter_kit_recipients.json");
	}

	@Override
	public Path claimShowPreferencesFile() {
		return dataDirectory().resolve("claim_show_preferences.json");
	}

	@Override
	public Path auditLogFile() {
		return logDirectory().resolve("audit.log");
	}
}
