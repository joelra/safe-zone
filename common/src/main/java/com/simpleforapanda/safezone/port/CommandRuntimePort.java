package com.simpleforapanda.safezone.port;

import com.simpleforapanda.safezone.manager.CommonAuditService;
import com.simpleforapanda.safezone.manager.CommonClaimService;
import com.simpleforapanda.safezone.manager.CommonNotificationService;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

/** What the shared commands need from a loader's runtime. */
public interface CommandRuntimePort {
	CommonClaimService claims();

	CommonNotificationService notifications();

	CommonAuditService audit();

	/** Where claims and other data are stored. */
	Path dataDirectory();

	String wandName();

	/** Forgets the player's unfinished selection, resize, or removal. */
	void clearWandState(UUID playerId);

	/** Turns inspect mode on or off and returns whether it is now on. */
	boolean toggleInspect(UUID playerId);

	Optional<String> onlinePlayerName(UUID playerId);

	/** Reloads config and data, throwing if that fails. */
	void reload();

	void logError(String message, Throwable error);
}
