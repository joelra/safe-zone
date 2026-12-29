package com.simpleforapanda.safezone.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.simpleforapanda.safezone.runtime.FabricCommandRuntime;
import com.simpleforapanda.safezone.runtime.FabricRuntime;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;

import java.util.List;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** Parses {@code /claim}; {@link CommonPlayerCommands} does the work. */
public final class PlayerCommand {
	private final FabricRuntime runtime;
	private final CommonPlayerCommands commands;
	private final CommandSuggestionHelper suggestions;

	public PlayerCommand(FabricRuntime runtime) {
		this.runtime = runtime;
		this.commands = new CommonPlayerCommands(new FabricCommandRuntime(runtime));
		this.suggestions = new CommandSuggestionHelper(runtime.services());
	}

	public void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			dispatcher.register(createRoot("claim"));
			dispatcher.register(createRoot("claims"));
		});
	}

	private LiteralArgumentBuilder<CommandSourceStack> createRoot(String name) {
		return literal(name)
			.executes(context -> result(this.commands.help(actor(context))))
			.then(literal("help").executes(context -> result(this.commands.help(actor(context)))))
			.then(literal("status").executes(context -> result(this.commands.status(actor(context)))))
			.then(paged("list", (context, page) -> this.commands.list(actor(context), page)))
			.then(paged("trusted", (context, page) -> this.commands.trusted(actor(context), page)))
			.then(literal("here").executes(context -> result(this.commands.here(actor(context)))))
			.then(literal("info")
				.executes(context -> result(this.commands.here(actor(context))))
				.then(argument("claimId", StringArgument.word())
					.suggests(this.suggestions.forPlayer(this.commands::visibleClaimIds))
					.executes(context -> result(this.commands.info(actor(context), claimId(context))))))
			.then(literal("trust")
				.executes(context -> result(this.commands.trustMenu(actor(context), null)))
				.then(argument("claimId", StringArgument.word())
					.suggests(this.suggestions.forPlayer(this.commands::manageableClaimIds))
					.executes(context -> result(this.commands.trustMenu(actor(context), claimId(context))))))
			.then(literal("rename")
				.then(argument("name", StringArgument.greedyString())
					.suggests(this.suggestions.forAnyone(() -> List.of("clear")))
					.executes(context -> result(this.commands.rename(actor(context), StringArgument.getString(context, "name"))))))
			.then(literal("setname")
				.then(argument("claimId", StringArgument.word())
					.suggests(this.suggestions.forPlayer(this.commands::manageableClaimIds))
					.then(argument("name", StringArgument.greedyString())
						.suggests(this.suggestions.forAnyone(() -> List.of("clear")))
						.executes(context -> result(this.commands.setName(actor(context), claimId(context),
							StringArgument.getString(context, "name")))))))
			.then(literal("remove")
				.then(argument("claimId", StringArgument.word())
					.suggests(this.suggestions.forPlayer(this.commands::ownedClaimIds))
					.executes(context -> result(this.commands.remove(actor(context), claimId(context))))))
			.then(literal("show").executes(context -> result(this.commands.show(actor(context)))));
	}

	private interface PagedCommand {
		boolean run(CommandContext<CommandSourceStack> context, int page);
	}

	private static LiteralArgumentBuilder<CommandSourceStack> paged(String name, PagedCommand command) {
		return literal(name)
			.executes(context -> result(command.run(context, 1)))
			.then(argument("page", IntegerArgument.integer(1))
				.executes(context -> result(command.run(context, IntegerArgument.getInteger(context, "page")))));
	}

	private FabricCommandActor actor(CommandContext<CommandSourceStack> context) {
		return new FabricCommandActor(context.getSource(), this.runtime.services());
	}

	private static String claimId(CommandContext<CommandSourceStack> context) {
		return StringArgument.getString(context, "claimId");
	}

	private static int result(boolean succeeded) {
		return succeeded ? 1 : 0;
	}
}
