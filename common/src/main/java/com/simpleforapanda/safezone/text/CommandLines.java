package com.simpleforapanda.safezone.text;

import com.simpleforapanda.safezone.text.ChatLine.Color;

/** Building blocks for command output. */
public final class CommandLines {
	private CommandLines() {
	}

	public static ChatLine title(String text) {
		return ChatLine.bold(text, Color.GOLD);
	}

	public static ChatLine body(String text) {
		return ChatLine.of(text, Color.GRAY);
	}

	public static ChatLine detail(String label, String value) {
		return ChatLine.of(label + ": ", Color.DARK_GRAY).then(value, Color.GRAY);
	}

	public static ChatLine status(String label, Color color, String message) {
		return ChatLine.bold(label, color).dot().then(message, Color.GRAY);
	}

	public static ChatLine help(ChatLine button, String description) {
		return button.dot().then(description, Color.GRAY);
	}

	public static ChatLine entry(String label, ChatLine actions, String details) {
		return ChatLine.of(label + " ", Color.YELLOW).then(actions).dot().then(details, Color.GRAY);
	}

	/** Either command may be {@code null} when there is no such page. */
	public static ChatLine pageControls(int page, int totalPages, String previousCommand, String nextCommand) {
		return pageButton("PREV", previousCommand, "Go to the previous page")
			.then(" Page " + page + "/" + totalPages + " ", Color.YELLOW)
			.then(pageButton("NEXT", nextCommand, "Go to the next page"));
	}

	private static ChatLine pageButton(String label, String command, String hover) {
		return command == null
			? ChatLine.of("[" + label + "]", Color.DARK_GRAY)
			: ChatLine.runButton(label, command, Color.YELLOW, hover);
	}
}
