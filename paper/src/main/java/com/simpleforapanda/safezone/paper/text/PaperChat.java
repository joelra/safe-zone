package com.simpleforapanda.safezone.paper.text;

import com.simpleforapanda.safezone.text.ChatLine;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.List;
import java.util.Locale;

/** Turns shared text into Adventure components. */
public final class PaperChat {
	private PaperChat() {
	}

	public static Component component(ChatLine line) {
		TextComponent.Builder component = Component.text();
		line.parts().forEach(part -> component.append(component(part)));
		return component.build();
	}

	/** Item names and lore are italic unless told otherwise. */
	public static Component itemText(ChatLine line) {
		return component(line).decoration(TextDecoration.ITALIC, false);
	}

	private static Component component(ChatLine.Part part) {
		NamedTextColor color = NamedTextColor.NAMES.value(part.color().name().toLowerCase(Locale.ROOT));
		Component component = Component.text(part.text(), color);
		if (part.bold()) {
			component = component.decorate(TextDecoration.BOLD);
		}
		ChatLine.Button button = part.button();
		if (button != null) {
			component = component.decorate(TextDecoration.UNDERLINED)
				.clickEvent(button.run() ? ClickEvent.runCommand(button.command()) : ClickEvent.suggestCommand(button.command()))
				.hoverEvent(HoverEvent.showText(Component.text(button.hover())));
		}
		return component;
	}

	public static void send(Audience audience, ChatLine line) {
		audience.sendMessage(component(line));
	}

	public static void send(Audience audience, List<ChatLine> lines) {
		lines.forEach(line -> send(audience, line));
	}
}
