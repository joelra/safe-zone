package com.simpleforapanda.safezone.gametest;

import com.simpleforapanda.safezone.manager.FabricPathLayout;
import com.simpleforapanda.safezone.runtime.FabricRuntime;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Tests that Safe Zone respects the admin-owned config file. */
public final class ConfigGameTest {
	@GameTest
	public void shutdownSaveKeepsConfigEdits(GameTestHelper helper) throws IOException {
		// Regression: the save on server stop wrote the in-memory config back to disk,
		// discarding anything an admin had edited while the server was running.
		Path configFile = FabricPathLayout.fromServer(helper.getLevel().getServer()).configFile();
		String original = Files.readString(configFile);
		String edited = original.replaceFirst("\"defaultMaxClaims\": \\d+", "\"defaultMaxClaims\": 4321");
		if (edited.equals(original)) {
			throw new IllegalStateException("Test setup failed: defaultMaxClaims not found in " + configFile);
		}

		String afterSave;
		try {
			Files.writeString(configFile, edited);
			FabricRuntime.create().save(); // What SERVER_STOPPING runs; the services are shared singletons.
			afterSave = Files.readString(configFile);
		} finally {
			Files.writeString(configFile, original);
		}

		if (!afterSave.equals(edited)) {
			throw new IllegalStateException("Saving on shutdown overwrote config.json edits made while the server was running");
		}
		SafeZoneGameTestSupport.succeed(helper);
	}
}
