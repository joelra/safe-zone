package com.simpleforapanda.safezone.paper.command;

import com.simpleforapanda.safezone.command.CommonAdminCommands.Target;
import com.simpleforapanda.safezone.text.ChatLine.Color;
import com.simpleforapanda.safezone.text.CommandLines;
import com.simpleforapanda.safezone.text.SafeZoneText;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.stream.Stream;

/** Reads the words after a command, telling the sender what is wrong with them. */
record CommandInput(PaperCommandActor actor, String[] args) {
	boolean has(int index) {
		return this.args.length > index;
	}

	String word(int index, String fallback) {
		return has(index) ? this.args[index].toLowerCase(Locale.ROOT) : fallback;
	}

	boolean require(int count, String usage) {
		if (this.args.length >= count) {
			return true;
		}
		fail("USAGE", SafeZoneText.usage(usage));
		return false;
	}

	/** Everything from one word on, for names with spaces. */
	String rest(int index) {
		return String.join(" ", Arrays.asList(this.args).subList(index, this.args.length));
	}

	void unknownSubcommand(String label) {
		fail("UNKNOWN", SafeZoneText.unknownSubcommand(label));
	}

	/** The page number, 1 when left out, or empty when it is not a page number. */
	OptionalInt page(int index) {
		return has(index) ? positiveNumber(index, "Page") : OptionalInt.of(1);
	}

	OptionalInt positiveNumber(int index, String name) {
		try {
			int value = Integer.parseInt(this.args[index]);
			if (value >= 1) {
				return OptionalInt.of(value);
			}
		} catch (NumberFormatException ignored) {
			// Reported below.
		}
		fail("INVALID", SafeZoneText.positiveWholeNumber(name));
		return OptionalInt.empty();
	}

	/** Anyone who has joined before, by name, or anyone at all by UUID. */
	Optional<Target> player(int index) {
		String input = this.args[index];
		Player onlinePlayer = Bukkit.getPlayerExact(input);
		if (onlinePlayer != null) {
			return Optional.of(new Target(onlinePlayer.getUniqueId(), onlinePlayer.getName()));
		}
		for (OfflinePlayer offlinePlayer : Bukkit.getOfflinePlayers()) {
			if (input.equalsIgnoreCase(offlinePlayer.getName())) {
				return Optional.of(new Target(offlinePlayer.getUniqueId(), offlinePlayer.getName()));
			}
		}
		try {
			UUID playerId = UUID.fromString(input);
			String name = Bukkit.getOfflinePlayer(playerId).getName();
			return Optional.of(new Target(playerId, name == null || name.isBlank() ? input : name));
		} catch (IllegalArgumentException ignored) {
			fail("NOT FOUND", SafeZoneText.unknownPlayer(input));
			return Optional.empty();
		}
	}

	Optional<Player> onlinePlayer(int index) {
		Player player = Bukkit.getPlayerExact(this.args[index]);
		if (player == null) {
			fail("OFFLINE", SafeZoneText.playerNotOnline(this.args[index]));
		}
		return Optional.ofNullable(player);
	}

	/** The options that start with what has been typed of the last word. */
	List<String> matching(List<String> options) {
		String typed = this.args[this.args.length - 1].toLowerCase(Locale.ROOT);
		return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
	}

	static List<String> onlinePlayerNames() {
		return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
	}

	static List<String> knownPlayerNames() {
		return Stream.concat(onlinePlayerNames().stream(), Stream.of(Bukkit.getOfflinePlayers()).map(OfflinePlayer::getName))
			.filter(name -> name != null && !name.isBlank())
			.distinct()
			.toList();
	}

	private void fail(String label, String message) {
		this.actor.sendFailure(CommandLines.status(label, Color.RED, message));
	}
}
