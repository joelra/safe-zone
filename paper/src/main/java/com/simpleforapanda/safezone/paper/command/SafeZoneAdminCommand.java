package com.simpleforapanda.safezone.paper.command;

import com.simpleforapanda.safezone.command.CommonAdminCommands;
import com.simpleforapanda.safezone.paper.runtime.PaperRuntime;
import com.simpleforapanda.safezone.port.CommandRuntimePort;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.List;

/** Parses {@code /sz}; {@link CommonAdminCommands} does the work. */
public final class SafeZoneAdminCommand implements CommandExecutor, TabCompleter {
	private static final List<String> SUBCOMMANDS = List.of("help", "status", "list", "info", "here", "tp", "inspect", "notifications",
		"givewand", "limits", "transfer", "trust", "untrust", "setname", "remove", "delete", "removeall", "reload");

	private final PaperRuntime runtime;
	private final CommonAdminCommands commands;

	public SafeZoneAdminCommand(PaperRuntime runtime, CommandRuntimePort commandRuntime) {
		this.runtime = runtime;
		this.commands = new CommonAdminCommands(commandRuntime);
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		PaperCommandActor actor = new PaperCommandActor(sender, this.runtime);
		CommandInput input = new CommandInput(actor, args);
		switch (input.word(0, "help")) {
			case "help" -> this.commands.help(actor);
			case "status" -> this.commands.status(actor);
			case "list" -> list(actor, input);
			case "here" -> this.commands.here(actor);
			case "info" -> {
				if (input.has(1)) {
					this.commands.info(actor, args[1]);
				} else {
					this.commands.here(actor);
				}
			}
			case "inspect" -> {
				if (input.has(1)) {
					this.commands.info(actor, args[1]);
				} else {
					this.commands.toggleInspect(actor);
				}
			}
			case "tp" -> {
				if (input.require(2, "sz tp <claimId>")) {
					this.commands.teleport(actor, args[1]);
				}
			}
			case "remove", "delete" -> {
				if (input.require(2, "sz remove <claimId>")) {
					this.commands.remove(actor, args[1]);
				}
			}
			case "removeall" -> {
				if (input.require(2, "sz removeall <player> confirm")) {
					input.player(1).ifPresent(target -> this.commands.removeAll(actor, target, "confirm".equals(input.word(2, ""))));
				}
			}
			case "transfer" -> {
				if (input.require(3, "sz transfer <claimId> <player>")) {
					input.player(2).ifPresent(target -> this.commands.transfer(actor, args[1], target));
				}
			}
			case "setname" -> {
				if (input.require(3, "sz setname <claimId> <name|clear>")) {
					this.commands.setName(actor, args[1], input.rest(2));
				}
			}
			case "trust", "untrust" -> {
				String subcommand = input.word(0, "");
				if (input.require(3, "sz " + subcommand + " <claimId> <player>")) {
					input.player(2).ifPresent(target -> this.commands.setTrusted(actor, args[1], target, "trust".equals(subcommand)));
				}
			}
			case "notifications" -> notifications(actor, input);
			case "givewand" -> {
				if (input.has(1)) {
					input.onlinePlayer(1).ifPresent(player -> this.commands.giveWand(actor, new PaperCommandActor(player, this.runtime)));
				} else {
					this.commands.giveWand(actor, null);
				}
			}
			case "limits" -> limits(actor, input);
			case "reload" -> this.commands.reload(actor);
			default -> input.unknownSubcommand(label);
		}
		return true;
	}

	private void list(PaperCommandActor actor, CommandInput input) {
		String filter = input.word(1, "");
		if (!filter.equals("owner") && !filter.equals("trusted")) {
			input.page(1).ifPresent(page -> this.commands.list(actor, page));
			return;
		}
		if (!input.require(3, "sz list owner|trusted <player> [page]")) {
			return;
		}
		input.player(2).ifPresent(target -> input.page(3).ifPresent(page -> {
			if (filter.equals("owner")) {
				this.commands.listOwnedBy(actor, target, page);
			} else {
				this.commands.listTrusting(actor, target, page);
			}
		}));
	}

	private void notifications(PaperCommandActor actor, CommandInput input) {
		if (!input.has(1)) {
			this.commands.notifications(actor);
		} else if ("purge".equals(input.word(1, ""))) {
			this.commands.purgeNotifications(actor, "confirm".equals(input.word(2, "")));
		} else {
			input.require(Integer.MAX_VALUE, "sz notifications [purge [confirm]]");
		}
	}

	private void limits(PaperCommandActor actor, CommandInput input) {
		if (!input.require(2, "sz limits <player> [maxClaims|clear]")) {
			return;
		}
		input.player(1).ifPresent(target -> {
			if (!input.has(2)) {
				this.commands.limits(actor, target);
			} else if ("clear".equals(input.word(2, ""))) {
				this.commands.clearLimit(actor, target);
			} else {
				input.positiveNumber(2, "Claim limit").ifPresent(limit -> this.commands.setLimit(actor, target, limit));
			}
		});
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		CommandInput input = new CommandInput(new PaperCommandActor(sender, this.runtime), args);
		if (args.length == 1) {
			return input.matching(SUBCOMMANDS);
		}
		List<String> options = switch (input.word(0, "")) {
			case "info", "inspect", "tp", "remove", "delete" -> args.length == 2 ? this.commands.claimIds() : List.of();
			case "transfer", "trust", "untrust" -> switch (args.length) {
				case 2 -> this.commands.claimIds();
				case 3 -> CommandInput.knownPlayerNames();
				default -> List.of();
			};
			case "setname" -> switch (args.length) {
				case 2 -> this.commands.claimIds();
				case 3 -> List.of("clear");
				default -> List.of();
			};
			case "notifications" -> switch (args.length) {
				case 2 -> List.of("purge");
				case 3 -> "purge".equals(input.word(1, "")) ? List.of("confirm") : List.of();
				default -> List.of();
			};
			case "givewand" -> args.length == 2 ? CommandInput.onlinePlayerNames() : List.of();
			case "limits" -> playerThen(args.length, "clear");
			case "removeall" -> playerThen(args.length, "confirm");
			case "list" -> switch (args.length) {
				case 2 -> List.of("owner", "trusted");
				case 3 -> List.of("owner", "trusted").contains(input.word(1, "")) ? CommandInput.knownPlayerNames() : List.of();
				default -> List.of();
			};
			default -> List.of();
		};
		return input.matching(options);
	}

	private static List<String> playerThen(int length, String word) {
		return switch (length) {
			case 2 -> CommandInput.knownPlayerNames();
			case 3 -> List.of(word);
			default -> List.of();
		};
	}
}
