package com.simpleforapanda.safezone.protection;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.PermissionResult;
import com.simpleforapanda.safezone.protection.ProtectionRules.ClickOutcome;
import com.simpleforapanda.safezone.protection.ProtectionRules.Subject;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtectionRulesTest {
	private static final Optional<ClaimData> WILDERNESS = Optional.empty();
	private static final Optional<ClaimData> CLAIM = claim("one");

	private static Optional<ClaimData> claim(String id) {
		ClaimData claim = new ClaimData();
		claim.claimId = id;
		return Optional.of(claim);
	}

	@Test
	void clicksOnDeniedBlocksOnlyWorkForPlacing() {
		assertEquals(ClickOutcome.ALLOW, ProtectionRules.click(false, false, false));
		assertEquals(ClickOutcome.DENY, ProtectionRules.click(true, false, false));
		assertEquals(ClickOutcome.DENY, ProtectionRules.click(true, false, true));
		assertEquals(ClickOutcome.ITEM_ONLY, ProtectionRules.click(true, true, false));
		assertEquals(ClickOutcome.ALLOW, ProtectionRules.click(true, true, true));
	}

	@Test
	void fluidsStayOutOfClaimsTheyDidNotStartIn() {
		assertTrue(ProtectionRules.stopsFluid(WILDERNESS, CLAIM));
		assertTrue(ProtectionRules.stopsFluid(claim("two"), CLAIM));
		assertFalse(ProtectionRules.stopsFluid(claim("one"), CLAIM));
		assertFalse(ProtectionRules.stopsFluid(CLAIM, WILDERNESS));
		assertFalse(ProtectionRules.stopsFluid(WILDERNESS, WILDERNESS));
	}

	@Test
	void explosionsSpareEverythingInClaimsExceptPlayersWithoutAccess() {
		assertTrue(ProtectionRules.stopsExplosionDamage(Subject.PLAYER, CLAIM, PermissionResult.TRUSTED));
		assertFalse(ProtectionRules.stopsExplosionDamage(Subject.PLAYER, CLAIM, PermissionResult.DENIED));
		assertTrue(ProtectionRules.stopsExplosionDamage(Subject.DECORATION, CLAIM, PermissionResult.DENIED));
		assertTrue(ProtectionRules.stopsExplosionDamage(Subject.OTHER, CLAIM, PermissionResult.DENIED));
		for (Subject subject : Subject.values()) {
			assertFalse(ProtectionRules.stopsExplosionDamage(subject, WILDERNESS, PermissionResult.OWNER));
			assertFalse(ProtectionRules.stopsExplosionKnockback(subject, WILDERNESS, PermissionResult.OWNER));
		}
	}

	@Test
	void explosionsStillPushAnimals() {
		assertFalse(ProtectionRules.stopsExplosionKnockback(Subject.OTHER, CLAIM, PermissionResult.DENIED));
		assertTrue(ProtectionRules.stopsExplosionKnockback(Subject.DECORATION, CLAIM, PermissionResult.DENIED));
		assertTrue(ProtectionRules.stopsExplosionKnockback(Subject.PLAYER, CLAIM, PermissionResult.OWNER));
	}

	@Test
	void windChargesOnlyStopForPlayersInClaimsWhenTurnedOff() {
		assertFalse(ProtectionRules.stopsWindCharge(Subject.PLAYER, CLAIM, true));
		assertTrue(ProtectionRules.stopsWindCharge(Subject.PLAYER, CLAIM, false));
		assertFalse(ProtectionRules.stopsWindCharge(Subject.PLAYER, WILDERNESS, false));
		assertFalse(ProtectionRules.stopsWindCharge(Subject.DECORATION, CLAIM, false));
	}
}
