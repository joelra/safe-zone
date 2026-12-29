package com.simpleforapanda.safezone.paper.command;

import com.simpleforapanda.safezone.command.CommonPlayerCommands;
import com.simpleforapanda.safezone.paper.runtime.PaperRuntime;
import com.simpleforapanda.safezone.port.CommandRuntimePort;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.List;

/** Parses {@code /claim}; {@link CommonPlayerCommands} does the work. */
public final class ClaimCommand implements CommandExecutor, TabCompleter {
	private static final List<String> SUBCOMMANDS = List.of("help", "status", "here", "info", "list", "trusted", "trust", "rename", "setname", "remove", "show");

	private final PaperRuntime runtime;
	private final CommonPlayerCommands commands;

	public ClaimCommand(PaperRuntime runtime, CommandRuntimePort commandRuntime) {
		this.runtime = runtime;
		this.commands = new CommonPlayerCommands(commandRuntime);
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		PaperCommandActor actor = new PaperCommandActor(sender, this.runtime);
		CommandInput input = new CommandInput(actor, args);
		switch (input.word(0, "help")) {
			case "help" -> this.commands.help(actor);
			case "status" -> this.commands.status(actor);
			case "here" -> this.commands.here(actor);
			case "info" -> {
				if (input.has(1)) {
					this.commands.info(actor, args[1]);
				} else {
					this.commands.here(actor);
				}
			}
			case "list" -> input.page(1).ifPresent(page -> this.commands.list(actor, page));
			case "trusted" -> input.page(1).ifPresent(page -> this.commands.trusted(actor, page));
			case "trust" -> this.commands.trustMenu(actor, input.has(1) ? args[1] : null);
			case "rename" -> {
				if (input.require(2, "claim rename <name|clear>")) {
					this.commands.rename(actor, input.rest(1));
				}
			}
			case "setname" -> {
				if (input.require(3, "claim setname <claimId> <name|clear>")) {
					this.commands.setName(actor, args[1], input.rest(2));
				}
			}
			case "remove" -> {
				if (input.require(2, "claim remove <claimId>")) {
					this.commands.remove(actor, args[1]);
				}
			}
			case "show" -> this.commands.show(actor);
			default -> input.unknownSubcommand(label);
		}
		return true;
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		PaperCommandActor actor = new PaperCommandActor(sender, this.runtime);
		CommandInput input = new CommandInput(actor, args);
		if (args.length == 1) {
			return input.matching(SUBCOMMANDS);
		}
		if (args.length == 3 && "setname".equals(input.word(0, ""))) {
			return input.matching(List.of("clear"));
		}
		if (args.length != 2) {
			return List.of();
		}
		return input.matching(switch (input.word(0, "")) {
			case "info" -> this.commands.visibleClaimIds(actor);
			case "trust", "setname" -> this.commands.manageableClaimIds(actor);
			case "rename" -> List.of("clear");
			case "remove" -> this.commands.ownedClaimIds(actor);
			default -> List.of();
		});
	}
}
