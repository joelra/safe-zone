package com.simpleforapanda.safezone.text;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps "you cannot do that here" messages from flooding chat while a player holds a button down.
 * The same message waits for the cooldown; a different one is news to the player and is sent at once.
 */
public final class RefusalLimiter {
	private static final long COOLDOWN_MILLIS = 3000L;

	private final Map<UUID, Refusal> lastSent = new ConcurrentHashMap<>();

	public boolean shouldSend(UUID playerId, ChatLine message) {
		return shouldSend(playerId, message, System.currentTimeMillis());
	}

	boolean shouldSend(UUID playerId, ChatLine message, long now) {
		Refusal last = this.lastSent.get(playerId);
		if (last != null && last.message().equals(message) && now - last.sentAt() < COOLDOWN_MILLIS) {
			return false;
		}
		this.lastSent.put(playerId, new Refusal(message, now));
		return true;
	}

	public void forget(UUID playerId) {
		this.lastSent.remove(playerId);
	}

	private record Refusal(ChatLine message, long sentAt) {
	}
}
