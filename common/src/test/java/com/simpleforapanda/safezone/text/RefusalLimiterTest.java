package com.simpleforapanda.safezone.text;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefusalLimiterTest {
	private final RefusalLimiter limiter = new RefusalLimiter();
	private final UUID player = UUID.randomUUID();

	@Test
	void repeatsWaitForTheCooldownPerPlayer() {
		assertTrue(this.limiter.shouldSend(this.player, PlayerMessages.blocked(), 1000L));
		assertFalse(this.limiter.shouldSend(this.player, PlayerMessages.blocked(), 3999L));
		assertTrue(this.limiter.shouldSend(UUID.randomUUID(), PlayerMessages.blocked(), 3999L));
		assertTrue(this.limiter.shouldSend(this.player, PlayerMessages.blocked(), 4000L));
	}

	@Test
	void differentMessagesAreSentAtOnce() {
		assertTrue(this.limiter.shouldSend(this.player, PlayerMessages.blocked(), 1000L));
		assertTrue(this.limiter.shouldSend(this.player, PlayerMessages.wandForeignClaim(), 1001L));
	}

	@Test
	void forgottenPlayersStartOver() {
		assertTrue(this.limiter.shouldSend(this.player, PlayerMessages.blocked(), 1000L));
		this.limiter.forget(this.player);
		assertTrue(this.limiter.shouldSend(this.player, PlayerMessages.blocked(), 1001L));
	}
}
