package com.simpleforapanda.safezone.text;

import com.simpleforapanda.safezone.data.ClaimCoordinates;
import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.data.PermissionResult;
import com.simpleforapanda.safezone.manager.ClaimValidationFailure;
import com.simpleforapanda.safezone.manager.ClaimValidationResult;
import com.simpleforapanda.safezone.text.ChatLine.Color;

import java.util.ArrayList;
import java.util.List;

/** Everything players are told outside of command output: wand steps, outlines, starter kit, and notices. */
public final class PlayerMessages {
	private PlayerMessages() {
	}

	private static ChatLine prefixed(ChatLine line) {
		return ChatLine.bold(SafeZoneText.SAFE_ZONE_PREFIX, Color.GOLD).then(line);
	}

	private static ChatLine plain(String message, Color color) {
		return prefixed(ChatLine.of(message, color));
	}

	private static ChatLine status(String label, Color color, String message) {
		return prefixed(CommandLines.status(label, color, message));
	}

	private static ChatLine step(String message) {
		return status(SafeZoneText.STEP_LABEL, Color.AQUA, message);
	}

	// Protection

	public static ChatLine blocked() {
		return plain(SafeZoneText.BLOCKED_BUILD_HINT, Color.YELLOW);
	}

	// Claim wand

	public static List<ChatLine> cornerSaved(String wandName) {
		return List.of(status("CORNER 1", Color.GREEN, SafeZoneText.wandCornerSaved()), step(SafeZoneText.wandCornerStep(wandName)));
	}

	public static List<ChatLine> claimed(ClaimData claim, String wandName) {
		return List.of(status("CLAIMED", Color.GREEN, SafeZoneText.wandClaimed(summary(claim))), step(SafeZoneText.wandShareStep(wandName)));
	}

	public static List<ChatLine> resizePickedUp(ClaimData claim, String wandName) {
		return List.of(status("RESIZE", Color.AQUA, SafeZoneText.wandResizePickedUp(summary(claim))), step(SafeZoneText.wandResizeStep(wandName)));
	}

	public static List<ChatLine> resized(ClaimData claim) {
		return List.of(status("RESIZED", Color.GREEN, SafeZoneText.wandResized(summary(claim))));
	}

	public static List<ChatLine> removePrompt(ClaimData claim, int confirmSeconds) {
		return List.of(plain(SafeZoneText.wandRemovePrompt(summary(claim)), Color.YELLOW), step(SafeZoneText.wandRemoveConfirmStep(confirmSeconds)));
	}

	public static List<ChatLine> removed(ClaimData claim) {
		return List.of(status("REMOVED", Color.RED, SafeZoneText.wandRemoved(summary(claim))));
	}

	public static List<ChatLine> selectionCancelled() {
		return List.of(plain(SafeZoneText.CLAIM_ACTION_CANCELLED, Color.GRAY), step(SafeZoneText.CLAIM_STEP_RESTART));
	}

	public static List<ChatLine> resizeCancelled() {
		return List.of(plain(SafeZoneText.CLAIM_RESIZE_CANCELLED, Color.GRAY), step(SafeZoneText.CLAIM_STEP_RETRY_RESIZE));
	}

	public static ChatLine wandPutAway(String wandName) {
		return plain(SafeZoneText.wandPutAwayCancelled(wandName), Color.GRAY);
	}

	public static ChatLine wandForeignClaim() {
		return plain(SafeZoneText.wandForeignClaimDenied(), Color.RED);
	}

	public static ChatLine wandOverworldOnly() {
		return plain(SafeZoneText.validationOverworldSentence(), Color.RED);
	}

	public static ChatLine trustOwnerOnly() {
		return plain(SafeZoneText.TRUST_OWNER_ONLY, Color.RED);
	}

	/** @param conflictingClaim the claim in the way, or {@code null} */
	public static ChatLine cannotClaim(ClaimValidationFailure failure, ClaimData conflictingClaim, GameplayConfig config, int maxClaims) {
		return plain(switch (failure) {
			case DIMENSION_NOT_ALLOWED -> SafeZoneText.validationOverworldSentence();
			case CLAIM_LIMIT_REACHED -> SafeZoneText.validationClaimLimitSentence(maxClaims);
			case CLAIM_TOO_LARGE -> SafeZoneText.validationTooBigSentence(config.maxClaimWidth, config.maxClaimDepth);
			case TOO_CLOSE_TO_EXISTING_CLAIM -> conflictingClaim == null
				? SafeZoneText.validationTooCloseSentence(config.effectiveMinDistance())
				: SafeZoneText.validationTooCloseSentence(conflictingClaim.ownerName, conflictingClaim.displayName());
		}, Color.RED);
	}

	private static String summary(ClaimData claim) {
		return claim.displayName() + " (" + claim.getWidth() + "x" + claim.getDepth() + ")";
	}

	// Outline action bar

	public static ChatLine newAreaPreview(ClaimCoordinates firstCorner, ClaimCoordinates secondCorner, ClaimValidationResult validation,
		GameplayConfig config) {
		return selectionPreview(ChatLine.of(SafeZoneText.newAreaLabel(), Color.GOLD), firstCorner, secondCorner, validation, config);
	}

	public static ChatLine resizePreview(String claimName, ClaimCoordinates fixedCorner, ClaimCoordinates newCorner,
		ClaimValidationResult validation, GameplayConfig config) {
		return selectionPreview(ChatLine.of(SafeZoneText.resizeLabel(), Color.GOLD).then(claimName + " ", Color.YELLOW),
			fixedCorner, newCorner, validation, config);
	}

	private static ChatLine selectionPreview(ChatLine label, ClaimCoordinates first, ClaimCoordinates second,
		ClaimValidationResult validation, GameplayConfig config) {
		int width = Math.abs(second.x() - first.x()) + 1;
		int depth = Math.abs(second.z() - first.z()) + 1;
		ChatLine line = label.then(width + "x" + depth, Color.AQUA).dot();
		if (validation.isAllowed()) {
			return line.then(SafeZoneText.finishSelection(), Color.GREEN).dot().then(SafeZoneText.cancelSelection(), Color.GRAY);
		}
		ClaimData conflict = validation.conflictingClaim();
		return line.then(switch (validation.failure()) {
			case DIMENSION_NOT_ALLOWED -> SafeZoneText.validationOverworldOnly();
			case CLAIM_LIMIT_REACHED -> SafeZoneText.validationClaimLimitReached();
			case CLAIM_TOO_LARGE -> SafeZoneText.validationTooBig(config.maxClaimWidth, config.maxClaimDepth);
			case TOO_CLOSE_TO_EXISTING_CLAIM -> SafeZoneText.validationTooCloseTo(conflict == null
				? SafeZoneText.genericConflictName()
				: conflict.ownerName + " (" + conflict.displayName() + ")");
		}, Color.RED);
	}

	public static ChatLine claimOverlay(ClaimData claim, PermissionResult permission, boolean pendingRemoval) {
		String summary = claim.displayName() + " " + claim.getWidth() + "x" + claim.getDepth();
		if (pendingRemoval) {
			return ChatLine.of(SafeZoneText.removingLabel(), Color.RED).then(summary, Color.YELLOW)
				.dot().then(SafeZoneText.removeConfirmStep(), Color.GRAY);
		}
		return switch (permission) {
			case OWNER -> ChatLine.of(SafeZoneText.ownerClaimPrefix(), Color.GREEN).then(summary, Color.YELLOW)
				.dot().then(SafeZoneText.ownerResizeHint(), Color.AQUA)
				.dot().then(SafeZoneText.ownerRemoveHint(), Color.GRAY);
			case TRUSTED -> ChatLine.of(claim.ownerName + " ", Color.AQUA).then(summary, Color.YELLOW)
				.dot().then(SafeZoneText.trustedCanBuild(), Color.GREEN);
			case ADMIN_BYPASS -> ChatLine.of(SafeZoneText.adminViewPrefix(), Color.GOLD).then(SafeZoneText.adminViewLabel(), Color.YELLOW)
				.dot().then(claim.ownerName + " ", Color.AQUA).then(summary, Color.YELLOW);
			case DENIED -> ChatLine.of(claim.ownerName + " ", Color.RED).then(summary, Color.YELLOW)
				.dot().then(SafeZoneText.deniedBuildHint(), Color.GRAY);
		};
	}

	// Joining

	public static List<ChatLine> starterKitReady(String wandName, boolean dropped) {
		List<ChatLine> lines = new ArrayList<>();
		lines.add(status("READY", Color.GREEN, SafeZoneText.starterKitReady(wandName)));
		if (dropped) {
			lines.add(plain(SafeZoneText.starterKitDropped(), Color.YELLOW));
		}
		lines.add(step(SafeZoneText.starterKitStepOne(wandName)));
		lines.add(step(SafeZoneText.starterKitStepTwo()));
		return lines;
	}

	public static ChatLine starterKitInventoryFull(String wandName) {
		return plain(SafeZoneText.starterKitInventoryFull(wandName), Color.YELLOW);
	}

	public static ChatLine claimsExpired(int claimCount) {
		return plain(SafeZoneText.claimExpiryRemovedNotice(claimCount), Color.YELLOW);
	}

	public static ChatLine adminNotice(String message) {
		return status("ADMIN", Color.RED, message);
	}

	public static ChatLine wandGift() {
		return adminNotice(SafeZoneText.adminGiftClaimWandNotice());
	}

	// Inspect mode

	/** @param claim the claim at the spot, or {@code null} */
	public static ChatLine inspect(ClaimData claim) {
		if (claim == null) {
			return plain(SafeZoneText.NO_SAFE_ZONE_AT_SPOT, Color.GRAY);
		}
		claim.ensureDefaults();
		return status("INSPECT", Color.AQUA, SafeZoneText.adminInspectSummary(claim.label(), claim.ownerName,
			claim.getWidth(), claim.getDepth(), claim.trusted.size()));
	}

	// Build Access menu

	public static ChatLine trustToggled(boolean trusted, String playerName, String claimName) {
		return status(trusted ? "SHARED" : "LOCKED", trusted ? Color.GREEN : Color.YELLOW,
			SafeZoneText.trustMenuToggleStatus(trusted, playerName, claimName));
	}

	public static ChatLine claimGone() {
		return plain(SafeZoneText.CLAIM_NOT_FOUND, Color.RED);
	}
}
