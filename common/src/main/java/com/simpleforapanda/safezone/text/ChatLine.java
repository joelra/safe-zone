package com.simpleforapanda.safezone.text;

import java.util.ArrayList;
import java.util.List;

/** One line of chat, action bar, or item text. Each loader turns it into its own text component. */
public record ChatLine(List<Part> parts) {
	/** Every name exists in both Minecraft's and Adventure's named colors. */
	public enum Color { WHITE, GRAY, DARK_GRAY, GOLD, YELLOW, GREEN, RED, AQUA, BLUE, LIGHT_PURPLE }

	/** @param button what clicking does, or {@code null} for plain text */
	public record Part(String text, Color color, boolean bold, Button button) {
	}

	/** @param run whether clicking runs the command, rather than only filling it in */
	public record Button(String command, boolean run, String hover) {
	}

	public ChatLine {
		parts = List.copyOf(parts);
	}

	public static ChatLine of(String text, Color color) {
		return new ChatLine(List.of(new Part(text, color, false, null)));
	}

	public static ChatLine bold(String text, Color color) {
		return new ChatLine(List.of(new Part(text, color, true, null)));
	}

	/** Clicking runs {@code command} at once. */
	public static ChatLine runButton(String label, String command, Color color, String hover) {
		return button(label, color, new Button(command, true, hover));
	}

	/** Clicking puts {@code command} in the player's chat box to finish or confirm. */
	public static ChatLine fillButton(String label, String command, Color color, String hover) {
		return button(label, color, new Button(command, false, hover));
	}

	private static ChatLine button(String label, Color color, Button button) {
		return new ChatLine(List.of(new Part("[" + label + "]", color, false, button)));
	}

	public ChatLine then(ChatLine other) {
		List<Part> joined = new ArrayList<>(this.parts);
		joined.addAll(other.parts);
		return new ChatLine(joined);
	}

	public ChatLine then(String text, Color color) {
		return then(of(text, color));
	}

	/** Adds the dot that separates two parts of a message. */
	public ChatLine dot() {
		return then(" • ", Color.DARK_GRAY);
	}

	public String plainText() {
		StringBuilder text = new StringBuilder();
		this.parts.forEach(part -> text.append(part.text()));
		return text.toString();
	}
}
