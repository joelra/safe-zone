package com.simpleforapanda.safezone.paper.runtime;

import com.simpleforapanda.safezone.data.AdminNotification;
import com.simpleforapanda.safezone.data.SafeZoneConfig;
import com.simpleforapanda.safezone.manager.CommonNotificationService;
import com.simpleforapanda.safezone.paper.text.PaperChat;
import com.simpleforapanda.safezone.text.PlayerMessages;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;
import java.util.logging.Logger;


public final class PaperNotificationStore {
	private final CommonNotificationService service;

	PaperNotificationStore(Logger logger, PaperPathLayout paths) {
		this(logger, paths, System::currentTimeMillis);
	}

	PaperNotificationStore(Logger logger, PaperPathLayout paths, LongSupplier currentTimeSupplier) {
		Objects.requireNonNull(logger, "logger");
		this.service = new CommonNotificationService(
			Objects.requireNonNull(paths, "paths"),
			Objects.requireNonNull(currentTimeSupplier, "currentTimeSupplier"),
			logger::info,
			"Safe Zone Paper");
	}

	public CommonNotificationService service() {
		return this.service;
	}

	public synchronized void load(SafeZoneConfig config) {
		Objects.requireNonNull(config, "config");
		this.service.load(config.gameplay, config.ops);
	}

	public synchronized void save(SafeZoneConfig config) {
		Objects.requireNonNull(config, "config");
		this.service.save();
	}

	public synchronized void deliverPendingNotifications(Player player, SafeZoneConfig config) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(config, "config");
		if (!this.service.notificationsEnabled()) {
			return;
		}

		List<AdminNotification> pendingNotifications = this.service.consumePendingNotifications(player.getUniqueId().toString());
		for (AdminNotification notification : pendingNotifications) {
			PaperChat.send(player, PlayerMessages.adminNotice(notification.message));
		}
	}
}
