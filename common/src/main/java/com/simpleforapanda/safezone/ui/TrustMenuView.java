package com.simpleforapanda.safezone.ui;

import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.manager.CommonClaimService;
import com.simpleforapanda.safezone.text.ChatLine;
import com.simpleforapanda.safezone.text.ChatLine.Color;
import com.simpleforapanda.safezone.text.PlayerMessages;
import com.simpleforapanda.safezone.text.SafeZoneText;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What the Build Access menu shows: which player is in which slot, and every label. Loaders only turn
 * it into items.
 *
 * <p>Layout: a header row, one or two rows of trusted players, a second header row, everyone else, and
 * a row with the page buttons.
 *
 * @param heads       the players by slot
 * @param otherHeader the first slot of the second header row
 */
public record TrustMenuView(Map<Integer, Entry> heads, ChatLine trustedLabel, int otherHeader, ChatLine otherLabel,
	List<ChatLine> infoLore, int page, int pageCount) {
	public static final int SLOTS = 54;
	public static final int ROW = 9;
	public static final int PREVIOUS_SLOT = 45;
	public static final int INFO_SLOT = 49;
	public static final int NEXT_SLOT = 53;
	private static final int MAX_TRUSTED_ROWS = 2;

	/** Somebody who could be trusted. {@code name} may be {@code null} if the server does not know it. */
	public record KnownPlayer(UUID id, String name, boolean online) {
	}

	public record Entry(UUID id, String name, boolean trusted, boolean online) {
	}

	/** @param close whether the menu must close because the player may no longer use it */
	public record ClickResult(ChatLine message, boolean close) {
	}

	/** @param requestedPage which page of untrusted players to show, from 0; clamped to what exists */
	public static TrustMenuView create(ClaimData claim, Collection<KnownPlayer> knownPlayers, int requestedPage) {
		List<Entry> entries = entries(claim, knownPlayers);
		List<Entry> trusted = entries.stream().filter(Entry::trusted).toList();
		List<Entry> others = entries.stream().filter(entry -> !entry.trusted()).toList();

		int trustedRows = Math.max(1, Math.min(MAX_TRUSTED_ROWS, (trusted.size() + ROW - 1) / ROW));
		int shownTrusted = Math.min(trusted.size(), trustedRows * ROW);
		int otherHeader = ROW + trustedRows * ROW;
		int otherStart = otherHeader + ROW;
		int othersPerPage = PREVIOUS_SLOT - otherStart;
		int pageCount = Math.max(1, (others.size() + othersPerPage - 1) / othersPerPage);
		int page = Math.max(0, Math.min(requestedPage, pageCount - 1));

		Map<Integer, Entry> heads = new HashMap<>();
		for (int i = 0; i < shownTrusted; i++) {
			heads.put(ROW + i, trusted.get(i));
		}
		int firstOther = page * othersPerPage;
		for (int i = firstOther; i < Math.min(firstOther + othersPerPage, others.size()); i++) {
			heads.put(otherStart + i - firstOther, others.get(i));
		}

		List<ChatLine> infoLore = new ArrayList<>(List.of(
			ChatLine.of(SafeZoneText.trustMenuClaimLine(claim.label()), Color.YELLOW),
			ChatLine.of(SafeZoneText.TRUST_MENU_INFO_HINT, Color.GRAY),
			ChatLine.of(SafeZoneText.trustMenuCounts(trusted.size(), others.size()), Color.DARK_GRAY)));
		if (pageCount > 1) {
			infoLore.add(ChatLine.of(SafeZoneText.trustMenuPage(page + 1, pageCount), Color.BLUE));
		}
		return new TrustMenuView(Map.copyOf(heads),
			ChatLine.of(SafeZoneText.trustMenuTrustedHeader(trusted.size() - shownTrusted), Color.GREEN), otherHeader,
			ChatLine.of(SafeZoneText.trustMenuOthersHeader(others.size()), Color.GRAY), List.copyOf(infoLore), page, pageCount);
	}

	private static List<Entry> entries(ClaimData claim, Collection<KnownPlayer> knownPlayers) {
		claim.ensureDefaults();
		Map<UUID, Entry> entries = new LinkedHashMap<>();
		for (KnownPlayer player : knownPlayers) {
			String name = player.name() == null || player.name().isBlank() ? storedName(claim, player.id()) : player.name();
			boolean trusted = claim.isTrusted(player.id());
			// A head without a name is no use, unless it is the only way to take someone's access away.
			if (!claim.owns(player.id()) && (trusted || name != null)) {
				entries.put(player.id(), new Entry(player.id(), name == null ? player.id().toString() : name, trusted, player.online()));
			}
		}
		for (String trustedId : claim.trusted) {
			UUID playerId;
			try {
				playerId = UUID.fromString(trustedId);
			} catch (IllegalArgumentException ignored) {
				continue; // Malformed older data.
			}
			if (!claim.owns(playerId)) {
				String name = storedName(claim, playerId);
				entries.putIfAbsent(playerId, new Entry(playerId, name == null ? trustedId : name, true, false));
			}
		}
		return entries.values().stream()
			.sorted(Comparator.comparing(Entry::online, Comparator.reverseOrder()).thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER))
			.toList();
	}

	private static String storedName(ClaimData claim, UUID playerId) {
		String name = claim.getTrustedName(playerId.toString());
		return name == null || name.isBlank() ? null : name;
	}

	public boolean hasPrevious() {
		return this.page > 0;
	}

	public boolean hasNext() {
		return this.page + 1 < this.pageCount;
	}

	public static ChatLine infoTitle() {
		return ChatLine.of(SafeZoneText.TRUST_MENU_INFO_TITLE, Color.GOLD);
	}

	public static ChatLine previousTitle() {
		return ChatLine.of("Previous Page", Color.YELLOW);
	}

	public static ChatLine nextTitle() {
		return ChatLine.of("Next Page", Color.YELLOW);
	}

	public static ChatLine headName(Entry entry) {
		return ChatLine.of(entry.name(), entry.trusted() ? Color.GREEN : Color.GRAY);
	}

	public static List<ChatLine> headLore(Entry entry) {
		return List.of(
			ChatLine.of(SafeZoneText.trustMenuPlayerStatus(entry.trusted()), entry.trusted() ? Color.GREEN : Color.GRAY),
			ChatLine.of(SafeZoneText.trustMenuPlayerAction(entry.trusted()), Color.YELLOW),
			ChatLine.of(SafeZoneText.trustMenuSeenStatus(entry.online()), Color.AQUA));
	}

	/** Why this player may not use the menu any more, or empty if they still may. */
	public static Optional<ChatLine> refusal(CommonClaimService claims, String claimId, UUID viewerId, boolean admin) {
		Optional<ClaimData> claim = claims.getClaim(claimId);
		if (claim.isEmpty()) {
			return Optional.of(PlayerMessages.claimGone());
		}
		return admin || claim.get().owns(viewerId) ? Optional.empty() : Optional.of(PlayerMessages.trustOwnerOnly());
	}

	/** Lets the clicked player build, or stops them. The claim may have changed hands since the menu was opened. */
	public static ClickResult toggle(CommonClaimService claims, String claimId, UUID viewerId, boolean admin, Entry entry) {
		Optional<ChatLine> refusal = refusal(claims, claimId, viewerId, admin);
		if (refusal.isPresent()) {
			return new ClickResult(refusal.get(), true);
		}
		boolean trusted = claims.toggleTrustedPlayer(claimId, entry.id(), entry.name());
		return new ClickResult(PlayerMessages.trustToggled(trusted, entry.name(),
			claims.getClaim(claimId).map(ClaimData::displayName).orElse(claimId)), false);
	}
}
