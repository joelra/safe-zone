package com.simpleforapanda.safezone.port;

import com.simpleforapanda.safezone.data.ClaimCoordinates;
import com.simpleforapanda.safezone.text.ChatLine;

import java.util.Optional;
import java.util.UUID;

/** Whoever runs a command: a player or the console. */
public interface CommandActor {
	String name();

	/** Empty for the console. */
	Optional<UUID> playerId();

	/** Whether they may see and manage claims they do not own. */
	boolean isAdmin();

	/** Where they stand, or empty for the console and in dimensions without claims. */
	Optional<ClaimCoordinates> claimPosition();

	void send(ChatLine line);

	void sendFailure(ChatLine line);

	/** Like {@link #send}, for changes other admins should hear about where the loader supports that. */
	void announce(ChatLine line);

	/** Moves the player on top of the given Overworld column. Only called for players. */
	void teleport(ClaimCoordinates column);

	/** Only called for players. */
	void openTrustMenu(String claimId);

	/** Hands them a claim wand, dropped at their feet if their inventory is full. Only called for players. */
	void giveWand();
}
