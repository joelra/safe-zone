package com.simpleforapanda.safezone.item;

import com.simpleforapanda.safezone.data.GameplayConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Optional;

public final class ModItems {
	private ModItems() {
	}

	public static void normalizeGameplayConfig(GameplayConfig gameplayConfig) {
		gameplayConfig.claimWandItemId = normalizeClaimWandItemId(gameplayConfig.claimWandItemId);
	}

	public static boolean isClaimWand(ItemStack stack, GameplayConfig gameplayConfig) {
		return stack.is(resolveClaimWandItem(gameplayConfig.claimWandItemId));
	}

	public static ItemStack createClaimWandStack(GameplayConfig gameplayConfig) {
		return new ItemStack(resolveClaimWandItem(gameplayConfig.claimWandItemId));
	}

	public static String claimWandName(GameplayConfig gameplayConfig) {
		return createClaimWandStack(gameplayConfig).getHoverName().getString();
	}

	public static String normalizeClaimWandItemId(String itemId) {
		if (itemId == null || itemId.isBlank()) {
			return GameplayConfig.DEFAULT_CLAIM_WAND_ITEM_ID;
		}

		return findItem(itemId).isPresent() ? itemId : GameplayConfig.DEFAULT_CLAIM_WAND_ITEM_ID;
	}

	private static Item resolveClaimWandItem(String itemId) {
		return findItem(itemId).orElse(Items.GOLDEN_HOE);
	}

	/** Looks the item up directly: this runs for every player several times a second, so never scan the registry. */
	private static Optional<Item> findItem(String itemId) {
		Identifier id = itemId == null ? null : Identifier.tryParse(itemId);
		// Only full IDs such as "minecraft:golden_hoe" are valid, not the short form.
		return id == null || !id.toString().equals(itemId) ? Optional.empty() : BuiltInRegistries.ITEM.getOptional(id);
	}
}
