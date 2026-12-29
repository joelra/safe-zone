package com.simpleforapanda.safezone.paper.runtime;

import com.simpleforapanda.safezone.data.OpsSettings;
import com.simpleforapanda.safezone.data.SafeZoneConfig;
import com.simpleforapanda.safezone.manager.CommonAuditService;

import java.util.Objects;
import java.util.function.Supplier;
import java.util.logging.Logger;

public final class PaperAuditLogger {
	private final CommonAuditService service;

	PaperAuditLogger(Logger logger, PaperPathLayout paths, Supplier<SafeZoneConfig> configSupplier) {
		Objects.requireNonNull(logger, "logger");
		Objects.requireNonNull(configSupplier, "configSupplier");
		this.service = new CommonAuditService(
			Objects.requireNonNull(paths, "paths"),
			() -> resolvedOpsSettings(configSupplier),
			logger::info,
			logger::warning,
			logger::severe);
	}

	public CommonAuditService service() {
		return this.service;
	}

	public synchronized void load() {
		this.service.load();
	}

	public synchronized void unload() {
		this.service.unload();
	}

	private static OpsSettings resolvedOpsSettings(Supplier<SafeZoneConfig> configSupplier) {
		SafeZoneConfig config = configSupplier.get();
		if (config == null) {
			return new OpsSettings();
		}
		OpsSettings resolved = config.ops.copy();
		resolved.ensureDefaults();
		return resolved;
	}
}
