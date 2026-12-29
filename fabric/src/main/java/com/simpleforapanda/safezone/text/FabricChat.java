package com.simpleforapanda.safezone.text;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/** Turns shared text into Minecraft components. */
public final class FabricChat {
	private FabricChat() {
	}

	public static MutableComponent component(ChatLine line) {
		MutableComponent component = Component.empty();
		for (ChatLine.Part part : line.parts()) {
			component.append(component(part));
		}
		return component;
	}

	private static Component component(ChatLine.Part part) {
		MutableComponent component = Component.literal(part.text()).withStyle(ChatFormatting.valueOf(part.color().name()));
		if (part.bold()) {
			component.withStyle(ChatFormatting.BOLD);
		}
		ChatLine.Button button = part.button();
		if (button != null) {
			component.withStyle(style -> style
				.withUnderlined(true)
				.withClickEvent(button.run() ? new ClickEvent.RunCommand(button.command()) : new ClickEvent.SuggestCommand(button.command()))
				.withHoverEvent(new HoverEvent.ShowText(Component.literal(button.hover()))));
		}
		return component;
	}

	public static void send(ServerPlayer player, ChatLine line) {
		player.sendSystemMessage(component(line));
	}

	public static void send(ServerPlayer player, List<ChatLine> lines) {
		lines.forEach(line -> send(player, line));
	}
}
