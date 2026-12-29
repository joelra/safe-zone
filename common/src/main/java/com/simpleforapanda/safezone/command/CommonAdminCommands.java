package com.simpleforapanda.safezone.command;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.port.CommandActor;
import com.simpleforapanda.safezone.port.CommandRuntimePort;
import com.simpleforapanda.safezone.text.ChatLine;
import com.simpleforapanda.safezone.text.ChatLine.Color;
import com.simpleforapanda.safezone.text.CommandLines;
import com.simpleforapanda.safezone.text.PlayerMessages;
import com.simpleforapanda.safezone.text.SafeZoneText;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * {@code /sz} on every loader. Loaders check the permission, parse the input, and pick the method;
 * everything the command does and says is here. Methods return whether the command succeeded.
 */
public final class CommonAdminCommands {
	private final CommandRuntimePort runtime;

	public CommonAdminCommands(CommandRuntimePort runtime) {
		this.runtime = Objects.requireNonNull(runtime, "runtime");
	}

	/** A player named in a command, who may be offline. */
	public record Target(UUID id, String name) {
	}

	public boolean help(CommandActor actor) {
		actor.send(CommandLines.title(SafeZoneText.ADMIN_HELP_TITLE));
		actor.send(CommandLines.body(SafeZoneText.ADMIN_HELP_SUBTITLE));
		actor.send(CommandLines.help(ChatLine.runButton("STATUS", "/sz status", Color.GREEN, "Show Safe Zone status"),
			"Review claims, settings, and queued notices."));
		actor.send(CommandLines.help(ChatLine.runButton("LIST", "/sz list", Color.AQUA, "Show all claims"),
			"Browse every safe zone, or add owner|trusted <player>."));
		actor.send(CommandLines.help(ChatLine.runButton("HERE", "/sz here", Color.YELLOW, "Show the claim you're standing in"),
			"Check the safe zone where you are standing."));
		actor.send(CommandLines.help(ChatLine.fillButton("INFO", "/sz info ", Color.YELLOW, "Fill in an info command"),
			"Look up one safe zone by its claim ID."));
		actor.send(CommandLines.help(ChatLine.fillButton("TP", "/sz tp ", Color.AQUA, "Fill in a teleport command"),
			"Jump to one safe zone."));
		actor.send(CommandLines.help(ChatLine.runButton("INSPECT", "/sz inspect", Color.GREEN, "Turn inspect mode on or off"),
			"Check safe zones in-world with Shift + right-click and an empty hand."));
		actor.send(CommandLines.help(ChatLine.fillButton("TRUST", "/sz trust ", Color.GREEN, "Fill in a trust command"),
			"Let a player build in a claim. /sz untrust takes it back."));
		actor.send(CommandLines.help(ChatLine.fillButton("TRANSFER", "/sz transfer ", Color.GOLD, "Fill in a transfer command"),
			"Give a claim to another player."));
		actor.send(CommandLines.help(ChatLine.fillButton("SET NAME", "/sz setname ", Color.GOLD, "Fill in a name command"),
			"Change a claim's name, or use clear to remove it."));
		actor.send(CommandLines.help(ChatLine.fillButton("LIMITS", "/sz limits ", Color.GOLD, "Fill in a claim limit command"),
			"Show a player's claim limit, or add a number or clear."));
		actor.send(CommandLines.help(ChatLine.runButton("WAND", "/sz givewand", Color.GOLD, "Give yourself a claim wand"),
			"Recover or hand out the claim wand."));
		actor.send(CommandLines.help(ChatLine.fillButton("REMOVE", "/sz remove ", Color.RED, "Fill in a remove command"),
			"Remove one safe zone."));
		actor.send(CommandLines.help(ChatLine.fillButton("REMOVEALL", "/sz removeall ", Color.RED, "Fill in a remove-all command"),
			"Remove every safe zone one player owns. Asks you to confirm."));
		actor.send(CommandLines.help(ChatLine.runButton("NOTIFY", "/sz notifications", Color.LIGHT_PURPLE, "Review queued notices"),
			"Check or purge notices waiting for offline players."));
		actor.send(CommandLines.help(ChatLine.runButton("RELOAD", "/sz reload", Color.LIGHT_PURPLE, "Reload config and data"),
			"Apply changes made to config.json."));
		actor.send(CommandLines.body(SafeZoneText.ADMIN_HELP_TIP));
		return true;
	}

	public boolean status(CommandActor actor) {
		GameplayConfig config = this.runtime.claims().getGameplayConfig();
		actor.send(CommandLines.title(SafeZoneText.ADMIN_STATUS_TITLE));
		actor.send(CommandLines.detail("Claims", this.runtime.claims().countClaims() + " across " + this.runtime.claims().countOwners() + " owners"));
		actor.send(CommandLines.detail("Player limit overrides", String.valueOf(this.runtime.claims().countPlayerLimitOverrides())));
		actor.send(CommandLines.detail("Starter kits given", String.valueOf(this.runtime.claims().countStarterKitRecipients())));
		actor.send(CommandLines.detail("Queued notices", this.runtime.notifications().pendingNotificationCount()
			+ (config.notificationsEnabled ? "" : " (notices are off)")));
		actor.send(CommandLines.detail("Default max claims", String.valueOf(config.defaultMaxClaims)));
		actor.send(CommandLines.detail("Max claim size", config.maxClaimWidth + "x" + config.maxClaimDepth));
		actor.send(CommandLines.detail("Min gap", String.valueOf(config.effectiveMinDistance())));
		actor.send(CommandLines.detail("Claim expiry", config.claimExpiryDays > 0 ? config.claimExpiryDays + " days" : "off"));
		actor.send(CommandLines.detail("Claim wand", this.runtime.wandName()));
		actor.send(CommandLines.detail("Data folder", this.runtime.dataDirectory().toString()));
		return true;
	}

	public boolean list(CommandActor actor, int page) {
		return sendList(actor, SafeZoneText.ALL_CLAIMS_TITLE, this.runtime.claims().getClaims(), page, "/sz list");
	}

	public boolean listOwnedBy(CommandActor actor, Target target, int page) {
		return sendList(actor, SafeZoneText.adminClaimListTitle(target.name()), this.runtime.claims().getClaimsForOwner(target.id()),
			page, "/sz list owner " + target.name());
	}

	public boolean listTrusting(CommandActor actor, Target target, int page) {
		return sendList(actor, SafeZoneText.adminTrustedListTitle(target.name()), this.runtime.claims().getClaimsTrustedFor(target.id()),
			page, "/sz list trusted " + target.name());
	}

	private static boolean sendList(CommandActor actor, String title, List<ClaimData> claims, int page, String pageCommand) {
		ClaimViews.sendList(actor, title, SafeZoneText.CLICK_ACTIONS_HINT, SafeZoneText.LIST_NO_MATCHES, claims, page, pageCommand, true,
			claim -> ChatLine.runButton("INFO", "/sz info " + claim.claimId, Color.YELLOW, "Show details for this claim")
				.then(" ", Color.GRAY).then(claimButtons(claim)));
		return true;
	}

	public boolean here(CommandActor actor) {
		if (actor.playerId().isEmpty()) {
			return playersOnly(actor);
		}
		Optional<ClaimData> claim = ClaimViews.claimHere(this.runtime, actor);
		if (claim.isEmpty()) {
			return ClaimViews.fail(actor, "UNCLAIMED", SafeZoneText.NO_SAFE_ZONE_HERE);
		}
		sendInfo(actor, claim.get());
		return true;
	}

	public boolean info(CommandActor actor, String claimId) {
		ClaimData claim = findClaim(actor, claimId);
		if (claim == null) {
			return false;
		}
		sendInfo(actor, claim);
		return true;
	}

	private void sendInfo(CommandActor actor, ClaimData claim) {
		ClaimViews.sendDetails(this.runtime, actor, claim);
		actor.send(CommandLines.entry(SafeZoneText.ACTIONS_LABEL, claimButtons(claim), SafeZoneText.adminClaimInfoActions()));
	}

	public boolean teleport(CommandActor actor, String claimId) {
		if (actor.playerId().isEmpty()) {
			return playersOnly(actor);
		}
		ClaimData claim = findClaim(actor, claimId);
		if (claim == null) {
			return false;
		}
		actor.teleport(claim.getCenter());
		actor.send(CommandLines.status("TELEPORTED", Color.AQUA, SafeZoneText.adminTeleportSuccess(claim.label())));
		return true;
	}

	public boolean toggleInspect(CommandActor actor) {
		if (actor.playerId().isEmpty()) {
			return playersOnly(actor);
		}
		boolean enabled = this.runtime.toggleInspect(actor.playerId().get());
		actor.send(CommandLines.status(enabled ? "INSPECT ON" : "INSPECT OFF", enabled ? Color.GREEN : Color.YELLOW,
			enabled ? SafeZoneText.INSPECT_ENABLED_HINT : SafeZoneText.INSPECT_EMPTY_HINT));
		return true;
	}

	public boolean remove(CommandActor actor, String claimId) {
		ClaimData claim = findClaim(actor, claimId);
		if (claim == null) {
			return false;
		}
		if (!removeAndNotify(actor, claim)) {
			return ClaimViews.claimNotFound(actor);
		}
		this.runtime.audit().logAdminAction(actor.name(), "REMOVE", claim.claimId, "owner=" + claim.ownerName);
		actor.announce(CommandLines.status("REMOVED", Color.RED, SafeZoneText.adminRemovedClaim(claim.label(), claim.ownerName)));
		return true;
	}

	public boolean removeAll(CommandActor actor, Target target, boolean confirmed) {
		List<ClaimData> claims = this.runtime.claims().getClaimsForOwner(target.id());
		if (claims.isEmpty()) {
			return ClaimViews.fail(actor, "EMPTY", SafeZoneText.noOwnedClaims(target.name()));
		}
		if (!confirmed) {
			return ClaimViews.fail(actor, "CONFIRM", SafeZoneText.adminRemoveAllConfirm(target.name(), claims.size()));
		}
		int removed = 0;
		for (ClaimData claim : claims) {
			if (removeAndNotify(actor, claim)) {
				removed++;
			}
		}
		this.runtime.audit().logAdminAction(actor.name(), "REMOVEALL", "-", "owner=" + target.name() + " count=" + removed);
		actor.announce(CommandLines.status("REMOVED", Color.RED, SafeZoneText.adminRemovedAll(target.name(), removed)));
		return true;
	}

	private boolean removeAndNotify(CommandActor actor, ClaimData claim) {
		if (!this.runtime.claims().removeClaim(claim.claimId)) {
			return false;
		}
		clearOwnerWandState(claim.ownerUuid);
		this.runtime.notifications().queueClaimRemovedNotification(claim, actor.name());
		return true;
	}

	/** @param name the new name, or {@code clear} */
	public boolean setName(CommandActor actor, String claimId, String name) {
		ClaimData claim = findClaim(actor, claimId);
		return claim != null && ClaimViews.rename(this.runtime, actor, claim, name);
	}

	public boolean transfer(CommandActor actor, String claimId, Target target) {
		ClaimData claim = findClaim(actor, claimId);
		if (claim == null) {
			return false;
		}
		if (claim.owns(target.id())) {
			return unchanged(actor, SafeZoneText.adminAlreadyOwns(target.name(), claim.label()));
		}
		// The claim object is live, so remember the old owner before it changes.
		String oldOwnerId = claim.ownerUuid;
		String oldOwnerName = claim.ownerName;
		this.runtime.claims().transferClaim(claim.claimId, target.id(), target.name());
		clearOwnerWandState(oldOwnerId);
		this.runtime.notifications().queueMessage(oldOwnerId, oldOwnerName, actor.name(),
			SafeZoneText.transferredAwayNotice(claim.label(), target.name()));
		this.runtime.notifications().queueMessage(target.id().toString(), target.name(), actor.name(),
			SafeZoneText.transferredToYouNotice(claim.label()));
		this.runtime.audit().logAdminAction(actor.name(), "TRANSFER", claim.claimId, "old=" + oldOwnerName + " new=" + target.name());
		actor.announce(CommandLines.status("TRANSFERRED", Color.GREEN, SafeZoneText.adminTransferSuccess(claim.label(), target.name())));
		return true;
	}

	public boolean setTrusted(CommandActor actor, String claimId, Target target, boolean trusted) {
		ClaimData claim = findClaim(actor, claimId);
		if (claim == null) {
			return false;
		}
		if (claim.owns(target.id())) {
			return unchanged(actor, SafeZoneText.ownerAlreadyHasBuildAccess());
		}
		if (!this.runtime.claims().setPlayerTrusted(claim.claimId, target.id(), target.name(), trusted)) {
			return unchanged(actor, SafeZoneText.adminTrustUnchanged(trusted, target.name(), claim.label()));
		}
		this.runtime.audit().logAdminAction(actor.name(), trusted ? "TRUST" : "UNTRUST", claim.claimId, "player=" + target.name());
		actor.announce(CommandLines.status("UPDATED", trusted ? Color.GREEN : Color.YELLOW,
			SafeZoneText.adminTrustStatus(trusted, target.name(), claim.label())));
		return true;
	}

	public boolean notifications(CommandActor actor) {
		boolean enabled = this.runtime.notifications().notificationsEnabled();
		int pending = this.runtime.notifications().pendingNotificationCount();
		actor.send(CommandLines.status(enabled ? "NOTIFY ON" : "NOTIFY OFF", enabled ? Color.GREEN : Color.YELLOW,
			SafeZoneText.adminNotificationStatus(enabled, pending)));
		if (pending > 0) {
			actor.send(CommandLines.help(ChatLine.runButton("PURGE", "/sz notifications purge", Color.RED, "Start purging queued notices"),
				SafeZoneText.adminNotificationPurgeHint(pending)));
		}
		return true;
	}

	public boolean purgeNotifications(CommandActor actor, boolean confirmed) {
		int pending = this.runtime.notifications().pendingNotificationCount();
		if (pending < 1) {
			actor.send(CommandLines.status("EMPTY", Color.YELLOW, SafeZoneText.adminNotificationPurgeEmpty()));
			return true;
		}
		if (!confirmed) {
			return ClaimViews.fail(actor, "CONFIRM", SafeZoneText.adminNotificationPurgeConfirm(pending));
		}
		int purged = this.runtime.notifications().purgeAllNotifications();
		this.runtime.audit().logAdminAction(actor.name(), "NOTIFY_PURGE", "-", "count=" + purged);
		actor.announce(CommandLines.status("PURGED", Color.RED, SafeZoneText.adminNotificationPurged(purged)));
		return true;
	}

	/** @param receiver the online player who gets the wand, or {@code null} for whoever runs the command */
	public boolean giveWand(CommandActor actor, CommandActor receiver) {
		CommandActor target = receiver == null ? actor : receiver;
		if (target.playerId().isEmpty()) {
			return ClaimViews.fail(actor, "PLAYER NEEDED", SafeZoneText.usage("sz givewand <player>"));
		}
		target.giveWand();
		this.runtime.audit().logAdminAction(actor.name(), "GIVEWAND", "-", "player=" + target.name() + " item=" + this.runtime.wandName());
		actor.send(CommandLines.status("WAND", Color.GOLD, SafeZoneText.adminGiveWandSuccess(this.runtime.wandName(), target.name())));
		if (!target.playerId().equals(actor.playerId())) {
			target.send(PlayerMessages.wandGift());
		}
		return true;
	}

	public boolean limits(CommandActor actor, Target target) {
		actor.send(CommandLines.title(SafeZoneText.limitsTitle(target.name())));
		actor.send(CommandLines.detail("Owned claims", String.valueOf(this.runtime.claims().getClaimsForOwner(target.id()).size())));
		actor.send(CommandLines.detail("Limit", String.valueOf(this.runtime.claims().getMaxClaims(target.id()))));
		actor.send(CommandLines.detail("Set for this player",
			this.runtime.claims().getPlayerLimitOverride(target.id()).map(String::valueOf).orElse("no, uses the default")));
		return true;
	}

	public boolean setLimit(CommandActor actor, Target target, int maxClaims) {
		if (maxClaims < 1) {
			return ClaimViews.fail(actor, "INVALID", SafeZoneText.positiveWholeNumber("Claim limit"));
		}
		this.runtime.claims().setPlayerLimit(target.id(), maxClaims);
		this.runtime.audit().logAdminAction(actor.name(), "LIMITS", "-", "player=" + target.name() + " maxClaims=" + maxClaims);
		actor.announce(CommandLines.status("LIMIT", Color.GREEN, SafeZoneText.adminLimitSuccess(target.name(), maxClaims)));
		return true;
	}

	public boolean clearLimit(CommandActor actor, Target target) {
		this.runtime.claims().clearPlayerLimit(target.id());
		this.runtime.audit().logAdminAction(actor.name(), "LIMITS_CLEAR", "-", "player=" + target.name());
		actor.announce(CommandLines.status("LIMIT", Color.GREEN,
			SafeZoneText.adminLimitCleared(target.name(), this.runtime.claims().getMaxClaims(target.id()))));
		return true;
	}

	public boolean reload(CommandActor actor) {
		try {
			this.runtime.reload();
		} catch (RuntimeException exception) {
			this.runtime.logError("Safe Zone reload failed", exception);
			return ClaimViews.fail(actor, "RELOAD FAILED", SafeZoneText.RELOAD_FAILURE);
		}
		actor.announce(CommandLines.status("RELOADED", Color.GREEN, SafeZoneText.RELOAD_SUCCESS));
		return true;
	}

	/** Claim IDs to suggest wherever an admin may name any claim. */
	public List<String> claimIds() {
		return this.runtime.claims().getClaimIds();
	}

	private ClaimData findClaim(CommandActor actor, String claimId) {
		Optional<ClaimData> claim = this.runtime.claims().getClaim(claimId);
		if (claim.isEmpty()) {
			ClaimViews.claimNotFound(actor);
		}
		return claim.orElse(null);
	}

	/** An unfinished resize or removal must not carry on with a claim the player no longer owns. */
	private void clearOwnerWandState(String ownerId) {
		try {
			this.runtime.clearWandState(UUID.fromString(ClaimData.normalizePlayerId(ownerId)));
		} catch (IllegalArgumentException ignored) {
			// Malformed older data cannot belong to a player who is holding a wand.
		}
	}

	private static boolean playersOnly(CommandActor actor) {
		return ClaimViews.fail(actor, "PLAYERS ONLY", SafeZoneText.playerOnlySubcommand());
	}

	private static boolean unchanged(CommandActor actor, String message) {
		actor.sendFailure(CommandLines.status("UNCHANGED", Color.YELLOW, message));
		return false;
	}

	private static ChatLine claimButtons(ClaimData claim) {
		return ChatLine.runButton("TP", "/sz tp " + claim.claimId, Color.AQUA, "Teleport to this claim")
			.then(" ", Color.GRAY)
			.then(ChatLine.fillButton("REMOVE", "/sz remove " + claim.claimId, Color.RED, "Fill in the remove command for this claim"));
	}
}
