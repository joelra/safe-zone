package com.simpleforapanda.safezone.command;

import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.simpleforapanda.safezone.port.CommandActor;
import com.simpleforapanda.safezone.runtime.FabricServices;
import net.minecraft.commands.CommandSourceStack;
//? if >=26.4 {
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
//?} else {
/*import net.minecraft.commands.SharedSuggestionProvider;
*///?}
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

final class CommandSuggestionHelper {
	private final FabricServices services;

	CommandSuggestionHelper(FabricServices services) {
		this.services = services;
	}

	SuggestionProvider<CommandSourceStack> forAnyone(Supplier<List<String>> claimIds) {
		return provider(player -> claimIds.get());
	}

	/** Suggests nothing for non-player sources. */
	SuggestionProvider<CommandSourceStack> forPlayer(Function<CommandActor, List<String>> claimIds) {
		return provider(player -> player == null ? List.of() : claimIds.apply(FabricCommandActor.of(player, this.services)));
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
