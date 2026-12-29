package com.simpleforapanda.safezone.protection;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.PermissionResult;

import java.util.Optional;

/**
 * What a claim allows. Loaders look up the claim and the player's permission, ask here, and then only
 * translate the answer into their own events. A claim that is empty means unclaimed land.
 */
public final class ProtectionRules {
	private ProtectionRules() {
	}

	/** Which explosion rules apply to something. */
	public enum Subject {
		PLAYER,
		/** Placed by players and easily knocked loose: frames, paintings, armor stands, boats, minecarts. */
		DECORATION,
		OTHER
	}

	public enum ClickOutcome {
		ALLOW,
		DENY,
		/** The held block or bucket may still be used against the clicked block, but the block itself may not. */
		ITEM_ONLY
	}

	/**
	 * A right-click on a block. Where a placed block or fluid ends up must be checked separately, because
	 * that is usually a different spot from the clicked one.
	 *
	 * @param clickedDenied whether the player has no access to the clicked block
	 * @param placesItem    whether the held item is a block or bucket
	 * @param sneaking      whether the player is sneaking, which already skips the clicked block's own use
	 */
	public static ClickOutcome click(boolean clickedDenied, boolean placesItem, boolean sneaking) {
		if (!clickedDenied) {
			return ClickOutcome.ALLOW;
		}
		if (!placesItem) {
			return ClickOutcome.DENY;
		}
		return sneaking ? ClickOutcome.ALLOW : ClickOutcome.ITEM_ONLY;
	}

	/** Fluids may flow within a claim and out of it, but not in from outside or from another claim. */
	public static boolean stopsFluid(Optional<ClaimData> source, Optional<ClaimData> target) {
		return target.isPresent() && (source.isEmpty() || !source.get().claimId.equals(target.get().claimId));
	}

	/** Fire never spreads, burns, or starts by itself in a claim, even from fire in the same claim. */
	public static boolean stopsFire(Optional<ClaimData> target) {
		return target.isPresent();
	}

	public static boolean stopsExplodedBlock(Optional<ClaimData> target) {
		return target.isPresent();
	}

	/** @param permission the player's permission at their position; ignored for anything but players */
	public static boolean stopsExplosionDamage(Subject subject, Optional<ClaimData> claim, PermissionResult permission) {
		if (claim.isEmpty()) {
			return false;
		}
		return subject != Subject.PLAYER || permission != PermissionResult.DENIED;
	}

	/** @param permission the player's permission at their position; ignored for anything but players */
	public static boolean stopsExplosionKnockback(Subject subject, Optional<ClaimData> claim, PermissionResult permission) {
		return subject != Subject.OTHER && stopsExplosionDamage(subject, claim, permission);
	}

	/** Wind charges are a way to move around, so they work everywhere unless an admin turns that off for claims. */
	public static boolean stopsWindCharge(Subject subject, Optional<ClaimData> claim, boolean windChargeKnockbackInClaims) {
		return subject == Subject.PLAYER && claim.isPresent() && !windChargeKnockbackInClaims;
	}
}
