package com.simpleforapanda.safezone.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.simpleforapanda.safezone.command.CommonAdminCommands.Target;
import com.simpleforapanda.safezone.runtime.FabricCommandRuntime;
import com.simpleforapanda.safezone.runtime.FabricRuntime;
import com.simpleforapanda.safezone.text.SafeZoneText;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionLevel;

import java.util.List;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** Parses {@code /sz}; {@link CommonAdminCommands} does the work. */
public final class AdminCommand {
	// Must stay a vanilla PermissionCheck: 26.4+ serializes command requirements and rejects arbitrary predicates.
	private static final PermissionCheck ADMIN_PERMISSION =
		new PermissionCheck.Require(new Permission.HasCommandLevel(PermissionLevel.GAMEMASTERS));
	private static final SimpleCommandExceptionType PROFILE_NOT_FOUND = new SimpleCommandExceptionType(Component.literal(SafeZoneText.PROFILE_NOT_FOUND));

	private final FabricRuntime runtime;
	private final CommonAdminCommands commands;
	private final CommandSuggestionHelper suggestions;

	public AdminCommand(FabricRuntime runtime) {
		this.runtime = runtime;
		this.commands = new CommonAdminCommands(new FabricCommandRuntime(runtime));
		this.suggestions = new CommandSuggestionHelper(runtime.services());
	}

	public void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			dispatcher.register(createRoot("sz"));
			dispatcher.register(createRoot("safezone"));
		});
	}

	private interface Action {
		boolean run(CommandContext<CommandSourceStack> context, FabricCommandActor actor) throws CommandSyntaxException;
	}

	private interface PagedAction {
		boolean run(CommandContext<CommandSourceStack> context, FabricCommandActor actor, int page) throws CommandSyntaxException;
	}

	private LiteralArgumentBuilder<CommandSourceStack> createRoot(String name) {
		return literal(name)
			.requires(Commands.hasPermission(ADMIN_PERMISSION))
			.executes(run((context, actor) -> this.commands.help(actor)))
			.then(literal("help").executes(run((context, actor) -> this.commands.help(actor))))
			.then(literal("status").executes(run((context, actor) -> this.commands.status(actor))))
			.then(literal("list")
				.executes(run((context, actor) -> this.commands.list(actor, 1)))
				.then(argument("page", IntegerArgument.integer(1))
					.executes(run((context, actor) -> this.commands.list(actor, IntegerArgument.getInteger(context, "page")))))
				.then(literal("owner").then(pagedPlayer((context, actor, page) -> this.commands.listOwnedBy(actor, target(context), page))))
				.then(literal("trusted").then(pagedPlayer((context, actor, page) -> this.commands.listTrusting(actor, target(context), page)))))
			.then(literal("here").executes(run((context, actor) -> this.commands.here(actor))))
			.then(literal("info")
				.executes(run((context, actor) -> this.commands.here(actor)))
				.then(claimId().executes(run((context, actor) -> this.commands.info(actor, claimId(context))))))
			.then(literal("inspect")
				.executes(run((context, actor) -> this.commands.toggleInspect(actor)))
				.then(claimId().executes(run((context, actor) -> this.commands.info(actor, claimId(context))))))
			.then(literal("tp").then(claimId().executes(run((context, actor) -> this.commands.teleport(actor, claimId(context))))))
			.then(literal("remove").then(claimId().executes(run((context, actor) -> this.commands.remove(actor, claimId(context))))))
			.then(literal("delete").then(claimId().executes(run((context, actor) -> this.commands.remove(actor, claimId(context))))))
			.then(literal("removeall")
				.then(player()
					.executes(run((context, actor) -> this.commands.removeAll(actor, target(context), false)))
					.then(literal("confirm").executes(run((context, actor) -> this.commands.removeAll(actor, target(context), true))))))
			.then(literal("transfer").then(claimId().then(player()
				.executes(run((context, actor) -> this.commands.transfer(actor, claimId(context), target(context)))))))
			.then(literal("setname").then(claimId().then(argument("name", StringArgument.greedyString())
				.suggests(this.suggestions.forAnyone(() -> List.of("clear")))
				.executes(run((context, actor) -> this.commands.setName(actor, claimId(context), StringArgument.getString(context, "name")))))))
			.then(literal("trust").then(claimId().then(player()
				.executes(run((context, actor) -> this.commands.setTrusted(actor, claimId(context), target(context), true))))))
			.then(literal("untrust").then(claimId().then(player()
				.executes(run((context, actor) -> this.commands.setTrusted(actor, claimId(context), target(context), false))))))
			.then(literal("notifications")
				.executes(run((context, actor) -> this.commands.notifications(actor)))
				.then(literal("purge")
					.executes(run((context, actor) -> this.commands.purgeNotifications(actor, false)))
					.then(literal("confirm").executes(run((context, actor) -> this.commands.purgeNotifications(actor, true))))))
			.then(literal("givewand")
				.executes(run((context, actor) -> this.commands.giveWand(actor, null)))
				.then(argument("player", EntityArgument.player())
					.executes(run((context, actor) -> this.commands.giveWand(actor,
						FabricCommandActor.of(EntityArgument.getPlayer(context, "player"), this.runtime.services()))))))
			.then(literal("limits")
				.then(player()
					.executes(run((context, actor) -> this.commands.limits(actor, target(context))))
					.then(literal("clear").executes(run((context, actor) -> this.commands.clearLimit(actor, target(context)))))
					.then(argument("maxClaims", IntegerArgument.integer(1))
						.executes(run((context, actor) -> this.commands.setLimit(actor, target(context),
							IntegerArgument.getInteger(context, "maxClaims")))))))
			.then(literal("reload").executes(run((context, actor) -> this.commands.reload(actor))));
	}

	private com.mojang.brigadier.Command<CommandSourceStack> run(Action action) {
		return context -> action.run(context, new FabricCommandActor(context.getSource(), this.runtime.services())) ? 1 : 0;
	}

	private RequiredArgumentBuilder<CommandSourceStack, String> claimId() {
		return argument("claimId", StringArgument.word()).suggests(this.suggestions.forAnyone(this.commands::claimIds));
	}

	private static String claimId(CommandContext<CommandSourceStack> context) {
		return StringArgument.getString(context, "claimId");
	}

	private static RequiredArgumentBuilder<CommandSourceStack, GameProfileArgument.Result> player() {
		return argument("player", GameProfileArgument.gameProfile());
	}

	private RequiredArgumentBuilder<CommandSourceStack, GameProfileArgument.Result> pagedPlayer(PagedAction action) {
		return player()
			.executes(run((context, actor) -> action.run(context, actor, 1)))
			.then(argument("page", IntegerArgument.integer(1))
				.executes(run((context, actor) -> action.run(context, actor, IntegerArgument.getInteger(context, "page")))));
	}

	private static Target target(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return GameProfileArgument.getGameProfiles(context, "player").stream()
			.findFirst()
			.map(profile -> new Target(profile.id(), profile.name()))
			.orElseThrow(PROFILE_NOT_FOUND::create);
	}
}
