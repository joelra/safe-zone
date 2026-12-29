package com.simpleforapanda.safezone.paper.listener;

import com.simpleforapanda.safezone.data.GameplayConfig;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Collection;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class PaperClaimWandSupport {
	private PaperClaimWandSupport() {
	}

	public static boolean isClaimWand(ItemStack itemStack, GameplayConfig gameplayConfig) {
		return itemStack != null && itemStack.getType() == resolveClaimWandMaterial(gameplayConfig.claimWandItemId);
	}

	public static ItemStack createClaimWand(GameplayConfig gameplayConfig) {
		return new ItemStack(resolveClaimWandMaterial(gameplayConfig.claimWandItemId));
	}

	/** Hands the player a wand and returns whether it fit; otherwise it drops at their feet. */
	public static boolean giveWand(Player player, GameplayConfig gameplayConfig) {
		Collection<ItemStack> leftovers = player.getInventory().addItem(createClaimWand(gameplayConfig)).values();
		leftovers.forEach(item -> player.getWorld().dropItem(player.getLocation(), item));
		return leftovers.isEmpty();
	}

	public static String claimWandName(GameplayConfig gameplayConfig) {
		return formatMaterialName(resolveClaimWandMaterial(gameplayConfig.claimWandItemId));
	}

	private static Material resolveClaimWandMaterial(String configuredItemId) {
		String normalized = configuredItemId == null || configuredItemId.isBlank()
			? GameplayConfig.DEFAULT_CLAIM_WAND_ITEM_ID
			: configuredItemId.trim().toLowerCase(Locale.ROOT);
		int namespaceSeparator = normalized.lastIndexOf(':');
		String materialName = (namespaceSeparator >= 0 ? normalized.substring(namespaceSeparator + 1) : normalized)
			.replace('-', '_')
			.toUpperCase(Locale.ROOT);
		Material material = Material.matchMaterial(materialName);
		return material == null ? Material.GOLDEN_HOE : material;
	}

	private static String formatMaterialName(Material material) {
		return Stream.of(material.name().split("_"))
			.map(word -> word.charAt(0) + word.substring(1).toLowerCase(Locale.ROOT))
			.collect(Collectors.joining(" "));
	}
}
