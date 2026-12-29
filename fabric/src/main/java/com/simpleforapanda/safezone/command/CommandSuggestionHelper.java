package com.simpleforapanda.safezone.command;

import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.manager.ClaimManager;
import net.minecraft.commands.CommandSourceStack;
//? if >=26.4 {
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
//?} else {
/*import net.minecraft.commands.SharedSuggestionProvider;
*///?}
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

final class CommandSuggestionHelper {
	private final ClaimManager claimManager;

	CommandSuggestionHelper(ClaimManager claimManager) {
		this.claimManager = claimManager;
	}

	SuggestionProvider<CommandSourceStack> allClaimIds() {
		return provider(player -> claimIds(claim -> true));
	}

	SuggestionProvider<CommandSourceStack> ownedClaimIds() {
		return playerProvider((claim, player) -> claim.owns(player.getUUID()));
	}

	SuggestionProvider<CommandSourceStack> accessibleClaimIds() {
		return playerProvider((claim, player) -> claim.owns(player.getUUID()) || claim.isTrusted(player.getUUID()));
	}

	/** Suggests the claims matching {@code filter} for the requesting player; nothing for non-player sources. */
	private SuggestionProvider<CommandSourceStack> playerProvider(BiPredicate<ClaimData, ServerPlayer> filter) {
		return provider(player -> player == null ? List.of() : claimIds(claim -> filter.test(claim, player)));
	}

	private List<String> claimIds(Predicate<ClaimData> filter) {
		return this.claimManager.getClaims().stream()
			.filter(filter)
			.map(claim -> claim.claimId)
			.sorted(String.CASE_INSENSITIVE_ORDER)
			.toList();
	}

	/** Adapts {@code claimIds}, which receives the requesting player or {@code null}, to this version's command API. */
	private static SuggestionProvider<CommandSourceStack> provider(Function<ServerPlayer, List<String>> claimIds) {
		// 26.4 computes suggestions from a SuggestionContext instead of a CommandSourceStack, and
		// refuses to register providers that are not wrapped CustomSuggestions.
		//? if >=26.4 {
		ServerOnlyCustomSuggestion suggestion = (server, context, builder) -> SuggestionContext.suggest(
			claimIds.apply(context.getSource().entity() instanceof ServerPlayer player ? player : null), builder);
		return suggestion.toBrigadier();
		//?} else {
		/*return (context, builder) -> SharedSuggestionProvider.suggest(
			claimIds.apply(context.getSource().getPlayer()), builder);
		*///?}
	}
}
