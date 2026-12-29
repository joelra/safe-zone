package com.simpleforapanda.safezone.data;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GameplayConfigTest {
	private static GameplayConfig load(String json) {
		GameplayConfig config = new Gson().fromJson(json, GameplayConfig.class);
		config.ensureDefaults();
		return config;
	}

	@Test
	void wandRangeDefaultsTo64ForNewInstallsAndMissingValues() {
		assertEquals(64, new GameplayConfig().effectiveWandSelectionRange());
		assertEquals(64, load("{\"defaultMaxClaims\": 5}").effectiveWandSelectionRange());
	}

	@Test
	void zeroWandRangeIsKeptAndMeansMaximum() {
		GameplayConfig config = load("{\"wandSelectionRangeBlocks\": 0}");
		assertEquals(0, config.wandSelectionRangeBlocks);
		assertEquals(512, config.effectiveWandSelectionRange());
	}

	@Test
	void otherWandRangesAreUsedUpToTheMaximum() {
		assertEquals(100, load("{\"wandSelectionRangeBlocks\": 100}").effectiveWandSelectionRange());
		assertEquals(512, load("{\"wandSelectionRangeBlocks\": 5000}").effectiveWandSelectionRange());
		assertEquals(64, load("{\"wandSelectionRangeBlocks\": -1}").effectiveWandSelectionRange());
	}
}
