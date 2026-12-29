package com.simpleforapanda.safezone.command;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.port.CommandActor;
import com.simpleforapanda.safezone.port.CommandRuntimePort;
import com.simpleforapanda.safezone.text.ChatLine;
import com.simpleforapanda.safezone.text.ChatLine.Color;
import com.simpleforapanda.safezone.text.CommandLines;
import com.simpleforapanda.safezone.text.SafeZoneText;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/** Output shared by {@code /claim} and {@code /sz}. */
final class ClaimViews {
	private static final int CLAIMS_PER_PAGE = 8;
	private static final int MAX_NAME_LENGTH = 32;
	private static final DateTimeFormatter TIMESTAMPS = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withZone(ZoneId.systemDefault());

	private ClaimViews() {
	}

	static boolean fail(CommandActor actor, String label, String message) {
		actor.sendFailure(CommandLines.status(label, Color.RED, message));
		return false;
	}

	static boolean claimNotFound(CommandActor actor) {
		return fail(actor, "NOT FOUND", SafeZoneText.CLAIM_NOT_FOUND);
	}

	static Optional<ClaimData> claimHere(CommandRuntimePort runtime, CommandActor actor) {
		return actor.claimPosition().flatMap(runtime.claims()::getClaimAt);
	}

	/** Gives a claim a name, or takes it away when the input is {@code clear}. */
	static boolean rename(CommandRuntimePort runtime, CommandActor actor, ClaimData claim, String input) {
		boolean clears = input.strip().equalsIgnoreCase("clear");
		// Leave out line breaks, color codes, and invisible characters.
		String name = clears ? null : input.replaceAll("[\\p{Cntrl}\\p{Cf}§]", "").strip().replaceAll("\\s+", " ");
		if (!clears && (name.isEmpty() || name.codePointCount(0, name.length()) > MAX_NAME_LENGTH)) {
			return fail(actor, "INVALID", SafeZoneText.claimNameInvalid(MAX_NAME_LENGTH));
		}
		if (!runtime.claims().renameClaim(claim.claimId, name)) {
			return claimNotFound(actor);
		}
		if (actor.playerId().filter(claim::owns).isPresent()) {
			runtime.audit().logPlayerAction(actor.name(), "RENAME", claim.claimId, "name=" + claim.displayName());
		} else {
			runtime.audit().logAdminAction(actor.name(), "RENAME", claim.claimId, "name=" + claim.displayName());
		}
		actor.send(CommandLines.status("RENAMED", Color.GREEN, clears
			? SafeZoneText.claimNameCleared(claim.claimId)
			: SafeZoneText.claimRenamed(claim.claimId, claim.name)));
		return true;
	}

	/** Who owns it, how big it is, who may build. Names and activity are kept from players without access. */
	static void sendDetails(CommandRuntimePort runtime, CommandActor actor, ClaimData claim) {
		claim.ensureDefaults();
		boolean insider = actor.isAdmin() || actor.playerId().filter(id -> claim.owns(id) || claim.isTrusted(id)).isPresent();
		actor.send(CommandLines.title(SafeZoneText.claimTitle(claim.label())));
		actor.send(CommandLines.detail("Owner", claim.ownerName + (actor.isAdmin() ? " (" + claim.ownerUuid + ")" : "")));
		actor.send(CommandLines.detail("Your access", describeAccess(claim, actor)));
		actor.send(CommandLines.detail("Size", size(claim) + " • center " + center(claim)));
		actor.send(CommandLines.detail("Corners", "(" + claim.getMinX() + ", " + claim.getMinZ() + ") to ("
			+ claim.getMaxX() + ", " + claim.getMaxZ() + ")"));
		actor.send(CommandLines.detail("Trusted players", insider ? trustedNames(runtime, claim) : String.valueOf(claim.trusted.size())));
		if (insider) {
			actor.send(CommandLines.detail("Activity", "created " + TIMESTAMPS.format(Instant.ofEpochMilli(claim.createdAt))
				+ " • last active " + TIMESTAMPS.format(Instant.ofEpochMilli(claim.lastActiveAt))));
		}
	}

	static void sendList(CommandActor actor, String title, String subtitle, String emptyMessage, List<ClaimData> claims, int page,
		String pageCommand, boolean showOwner, Function<ClaimData, ChatLine> actions) {
		actor.send(CommandLines.title(title));
		if (claims.isEmpty()) {
			actor.send(CommandLines.body(emptyMessage));
			return;
		}
		actor.send(CommandLines.body(subtitle));
		int totalPages = (claims.size() + CLAIMS_PER_PAGE - 1) / CLAIMS_PER_PAGE;
		int shownPage = Math.max(1, Math.min(page, totalPages));
		int start = (shownPage - 1) * CLAIMS_PER_PAGE;
		for (ClaimData claim : claims.subList(start, Math.min(start + CLAIMS_PER_PAGE, claims.size()))) {
			actor.send(CommandLines.entry(claim.label(), actions.apply(claim),
				(showOwner ? claim.ownerName + " • " : "") + size(claim) + " • center " + center(claim)));
		}
		actor.send(CommandLines.pageControls(shownPage, totalPages,
			shownPage > 1 ? pageCommand + " " + (shownPage - 1) : null,
			shownPage < totalPages ? pageCommand + " " + (shownPage + 1) : null));
	}

	static String describeAccess(ClaimData claim, CommandActor actor) {
		Optional<UUID> playerId = actor.playerId();
		if (playerId.filter(claim::owns).isPresent()) {
			return "owner";
		}
		if (playerId.filter(claim::isTrusted).isPresent()) {
			return "trusted";
		}
		return actor.isAdmin() ? "admin" : "visitor";
	}

	private static String size(ClaimData claim) {
		return claim.getWidth() + "x" + claim.getDepth();
	}

	private static String center(ClaimData claim) {
		return claim.getCenter().x() + ", " + claim.getCenter().z();
	}

	private static String trustedNames(CommandRuntimePort runtime, ClaimData claim) {
		return claim.trusted.stream()
			.map(playerId -> trustedName(runtime, claim, playerId))
			.reduce((left, right) -> left + ", " + right)
			.orElse(SafeZoneText.TRUSTED_NONE);
	}

	private static String trustedName(CommandRuntimePort runtime, ClaimData claim, String playerId) {
		try {
			Optional<String> onlineName = runtime.onlinePlayerName(UUID.fromString(playerId));
			if (onlineName.isPresent()) {
				return onlineName.get();
			}
		} catch (IllegalArgumentException ignored) {
			// Malformed older data: fall back to what is stored.
		}
		String storedName = claim.getTrustedName(playerId);
		return storedName == null || storedName.isBlank() ? playerId : storedName;
	}
}
