package com.simpleforapanda.safezone.command;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.port.CommandActor;
import com.simpleforapanda.safezone.port.CommandRuntimePort;
import com.simpleforapanda.safezone.text.ChatLine;
import com.simpleforapanda.safezone.text.ChatLine.Color;
import com.simpleforapanda.safezone.text.CommandLines;
import com.simpleforapanda.safezone.text.SafeZoneText;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * {@code /claim} on every loader. Loaders parse the input and pick the method; everything the command
 * does and says is here. Methods return whether the command succeeded.
 */
public final class CommonPlayerCommands {
	private final CommandRuntimePort runtime;
	private final Map<UUID, PendingRemoval> pendingRemovals = new ConcurrentHashMap<>();

	public CommonPlayerCommands(CommandRuntimePort runtime) {
		this.runtime = Objects.requireNonNull(runtime, "runtime");
	}

	public boolean help(CommandActor actor) {
		actor.send(CommandLines.title(SafeZoneText.PLAYER_HELP_TITLE));
		actor.send(CommandLines.body(SafeZoneText.PLAYER_HELP_SUBTITLE));
		actor.send(CommandLines.help(ChatLine.runButton("STATUS", "/claim status", Color.GREEN, "Show your claim status"),
			"See your claim counts and limit."));
		actor.send(CommandLines.help(ChatLine.runButton("LIST", "/claim list", Color.AQUA, "Show claims you own"),
			"See the safe zones you own."));
		actor.send(CommandLines.help(ChatLine.runButton("TRUSTED", "/claim trusted", Color.BLUE, "Show claims that trust you"),
			"See safe zones where you can build."));
		actor.send(CommandLines.help(ChatLine.runButton("HERE", "/claim here", Color.YELLOW, "Show the claim you're standing in"),
			"Check the safe zone where you are standing."));
		actor.send(CommandLines.help(ChatLine.fillButton("INFO", "/claim info ", Color.YELLOW, "Fill in an info command"),
			"Look up one safe zone by its claim ID."));
		actor.send(CommandLines.help(ChatLine.fillButton("TRUST", "/claim trust ", Color.GREEN, "Fill in a trust-menu command"),
			"Choose who can build. Leave out the ID to use the safe zone you are in."));
		actor.send(CommandLines.help(ChatLine.fillButton("RENAME", "/claim rename ", Color.GOLD, "Fill in a rename command"),
			"Name the safe zone you are in, or use clear to remove its name."));
		actor.send(CommandLines.help(ChatLine.fillButton("SET NAME", "/claim setname ", Color.GOLD, "Fill in a name command"),
			"Name any of your safe zones by its ID."));
		actor.send(CommandLines.help(ChatLine.fillButton("REMOVE", "/claim remove ", Color.RED, "Fill in a remove command"),
			"Remove one of your safe zones. You must repeat it to confirm."));
		actor.send(CommandLines.help(ChatLine.runButton("SHOW", "/claim show", Color.LIGHT_PURPLE, "Turn always-on outlines on or off"),
			"Keep the outlines of your claims visible."));
		actor.send(CommandLines.body(SafeZoneText.PLAYER_HELP_TIP));
		return true;
	}

	public boolean status(CommandActor actor) {
		UUID playerId = requirePlayer(actor);
		if (playerId == null) {
			return false;
		}
		GameplayConfig config = this.runtime.claims().getGameplayConfig();
		String starterKit = !config.starterKitEnabled ? "off"
			: this.runtime.claims().hasReceivedStarterKit(playerId) ? "received" : "not received yet";
		actor.send(CommandLines.title(SafeZoneText.PLAYER_STATUS_TITLE));
		actor.send(CommandLines.detail("Owned claims",
			this.runtime.claims().getClaimsForOwner(playerId).size() + "/" + this.runtime.claims().getMaxClaims(playerId)));
		actor.send(CommandLines.detail("Trusted claims", String.valueOf(this.runtime.claims().getClaimsTrustedFor(playerId).size())));
		actor.send(CommandLines.detail("Max claim size", config.maxClaimWidth + "x" + config.maxClaimDepth));
		actor.send(CommandLines.detail("Claim wand", this.runtime.wandName()));
		actor.send(CommandLines.detail("Starter kit", starterKit));
		actor.send(CommandLines.detail("You are in", ClaimViews.claimHere(this.runtime, actor)
			.map(claim -> claim.label() + " • " + ClaimViews.describeAccess(claim, actor))
			.orElse("unclaimed land")));
		return true;
	}

	public boolean list(CommandActor actor, int page) {
		UUID playerId = requirePlayer(actor);
		if (playerId == null) {
			return false;
		}
		ClaimViews.sendList(actor, SafeZoneText.OWNED_CLAIMS_TITLE, SafeZoneText.OWNED_CLAIMS_SUBTITLE, SafeZoneText.OWNED_CLAIMS_EMPTY,
			this.runtime.claims().getClaimsForOwner(playerId), page, "/claim list", false,
			claim -> infoButton(claim).then(" ", Color.GRAY).then(ownerButtons(claim)));
		return true;
	}

	public boolean trusted(CommandActor actor, int page) {
		UUID playerId = requirePlayer(actor);
		if (playerId == null) {
			return false;
		}
		ClaimViews.sendList(actor, SafeZoneText.TRUSTED_CLAIMS_TITLE, SafeZoneText.TRUSTED_CLAIMS_SUBTITLE, SafeZoneText.TRUSTED_CLAIMS_EMPTY,
			this.runtime.claims().getClaimsTrustedFor(playerId), page, "/claim trusted", true, CommonPlayerCommands::infoButton);
		return true;
	}

	public boolean here(CommandActor actor) {
		if (requirePlayer(actor) == null) {
			return false;
		}
		Optional<ClaimData> claim = ClaimViews.claimHere(this.runtime, actor);
		if (claim.isEmpty()) {
			return ClaimViews.fail(actor, "NOT HERE", SafeZoneText.NO_CLAIM_HERE);
		}
		sendInfo(actor, claim.get());
		return true;
	}

	public boolean info(CommandActor actor, String claimId) {
		Optional<ClaimData> claim = this.runtime.claims().getClaim(claimId);
		if (claim.isEmpty()) {
			return ClaimViews.claimNotFound(actor);
		}
		if (!canSee(claim.get(), actor)) {
			return ClaimViews.fail(actor, "NO ACCESS", SafeZoneText.NO_CLAIM_ACCESS);
		}
		sendInfo(actor, claim.get());
		return true;
	}

	/** @param claimId the claim to share, or {@code null} for the one the player is standing in */
	public boolean trustMenu(CommandActor actor, String claimId) {
		if (requirePlayer(actor) == null) {
			return false;
		}
		Optional<ClaimData> claim = claimId == null
			? ClaimViews.claimHere(this.runtime, actor)
			: this.runtime.claims().getClaim(claimId);
		if (claim.isEmpty()) {
			return claimId == null
				? ClaimViews.fail(actor, "NOT HERE", SafeZoneText.TRUST_NO_CLAIM_HERE)
				: ClaimViews.claimNotFound(actor);
		}
		if (!canManage(claim.get(), actor)) {
			return ClaimViews.fail(actor, "NO ACCESS", SafeZoneText.TRUST_OWNER_ONLY);
		}
		actor.openTrustMenu(claim.get().claimId);
		return true;
	}

	/**
	 * Names the player's own claim they are standing in.
	 *
	 * @param name the new name, or {@code clear}
	 */
	public boolean rename(CommandActor actor, String name) {
		UUID playerId = requirePlayer(actor);
		if (playerId == null) {
			return false;
		}
		Optional<ClaimData> here = ClaimViews.claimHere(this.runtime, actor).filter(claim -> claim.owns(playerId));
		return here.isPresent()
			? ClaimViews.rename(this.runtime, actor, here.get(), name)
			: ClaimViews.fail(actor, "NOT HERE", SafeZoneText.RENAME_NO_CLAIM_HERE);
	}

	/**
	 * Names any claim the player can manage.
	 *
	 * @param name the new name, or {@code clear}
	 */
	public boolean setName(CommandActor actor, String claimId, String name) {
		Optional<ClaimData> claim = this.runtime.claims().getClaim(claimId);
		if (claim.isEmpty()) {
			return ClaimViews.claimNotFound(actor);
		}
		if (!canManage(claim.get(), actor)) {
			return ClaimViews.fail(actor, "NO ACCESS", SafeZoneText.OWN_CLAIMS_ONLY);
		}
		return ClaimViews.rename(this.runtime, actor, claim.get(), name);
	}

	public boolean remove(CommandActor actor, String claimId) {
		UUID playerId = requirePlayer(actor);
		if (playerId == null) {
			return false;
		}
		Optional<ClaimData> found = this.runtime.claims().getClaim(claimId);
		if (found.isEmpty()) {
			return ClaimViews.claimNotFound(actor);
		}
		ClaimData claim = found.get();
		if (!claim.owns(playerId)) {
			return ClaimViews.fail(actor, "NO ACCESS", SafeZoneText.OWN_CLAIMS_ONLY);
		}

		long now = System.currentTimeMillis();
		PendingRemoval pending = this.pendingRemovals.remove(playerId);
		if (pending == null || !pending.claimId().equals(claim.claimId) || now > pending.expiresAt()) {
			GameplayConfig config = this.runtime.claims().getGameplayConfig();
			this.pendingRemovals.put(playerId, new PendingRemoval(claim.claimId, now + config.commandRemoveConfirmWindowMillis()));
			return ClaimViews.fail(actor, "CONFIRM", SafeZoneText.playerRemoveConfirm(claim.claimId, config.commandRemoveConfirmSeconds));
		}
		if (!this.runtime.claims().removeClaim(claim.claimId)) {
			return ClaimViews.claimNotFound(actor);
		}
		this.runtime.clearWandState(playerId);
		this.runtime.audit().logPlayerAction(actor.name(), "REMOVE", claim.claimId, "owner=" + claim.ownerName);
		actor.announce(CommandLines.status("REMOVED", Color.RED, SafeZoneText.playerRemovedClaim(claim.label())));
		return true;
	}

	public boolean show(CommandActor actor) {
		UUID playerId = requirePlayer(actor);
		if (playerId == null) {
			return false;
		}
		boolean enabled = this.runtime.claims().toggleClaimShow(playerId);
		actor.send(CommandLines.body(SafeZoneText.CLAIM_OUTLINES_LABEL).then(enabled ? "ON" : "OFF", enabled ? Color.GREEN : Color.RED));
		return true;
	}

	/** Claim IDs to suggest for {@code /claim info}. */
	public List<String> visibleClaimIds(CommandActor actor) {
		return claimIds(claim -> canSee(claim, actor));
	}

	/** Claim IDs to suggest for {@code /claim trust} and {@code /claim setname}. */
	public List<String> manageableClaimIds(CommandActor actor) {
		return claimIds(claim -> canManage(claim, actor));
	}

	/** Claim IDs to suggest for {@code /claim remove}. */
	public List<String> ownedClaimIds(CommandActor actor) {
		return claimIds(claim -> actor.playerId().filter(claim::owns).isPresent());
	}

	private List<String> claimIds(Predicate<ClaimData> filter) {
		return this.runtime.claims().getClaims().stream()
			.filter(filter)
			.map(claim -> claim.claimId)
			.sorted(String.CASE_INSENSITIVE_ORDER)
			.toList();
	}

	private void sendInfo(CommandActor actor, ClaimData claim) {
		ClaimViews.sendDetails(this.runtime, actor, claim);
		if (actor.playerId().filter(claim::owns).isPresent()) {
			actor.send(CommandLines.entry(SafeZoneText.ACTIONS_LABEL, ownerButtons(claim), "Share, rename, or remove this safe zone."));
		}
	}

	private static boolean canSee(ClaimData claim, CommandActor actor) {
		return canManage(claim, actor) || actor.playerId().filter(claim::isTrusted).isPresent();
	}

	private static boolean canManage(ClaimData claim, CommandActor actor) {
		return actor.isAdmin() || actor.playerId().filter(claim::owns).isPresent();
	}

	private static ChatLine infoButton(ClaimData claim) {
		return ChatLine.runButton("INFO", "/claim info " + claim.claimId, Color.YELLOW, "Show details for this claim");
	}

	private static ChatLine ownerButtons(ClaimData claim) {
		return ChatLine.runButton("TRUST", "/claim trust " + claim.claimId, Color.GREEN, "Choose who can build in this claim")
			.then(" ", Color.GRAY)
			.then(ChatLine.fillButton("RENAME", "/claim setname " + claim.claimId + " ", Color.GOLD, "Fill in a rename command for this claim"))
			.then(" ", Color.GRAY)
			.then(ChatLine.fillButton("REMOVE", "/claim remove " + claim.claimId, Color.RED, "Fill in the remove command for this claim"));
	}

	private static UUID requirePlayer(CommandActor actor) {
		UUID playerId = actor.playerId().orElse(null);
		if (playerId == null) {
			ClaimViews.fail(actor, "PLAYERS ONLY", SafeZoneText.playerOnlySubcommand());
		}
		return playerId;
	}

	private record PendingRemoval(String claimId, long expiresAt) {
	}
}
