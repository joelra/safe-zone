package com.simpleforapanda.safezone.paper.runtime;

import com.simpleforapanda.safezone.paper.listener.PaperAdminInspectService;
import com.simpleforapanda.safezone.paper.listener.PaperClaimWandState;
import com.simpleforapanda.safezone.paper.ui.PaperTrustMenuService;
import com.simpleforapanda.safezone.protection.RideableEntityClassifier;
import org.bukkit.entity.Entity;

public record PaperServices(
	PaperConfigService configService,
	PaperNotificationStore notificationStore,
	PaperClaimStore claimStore,
	PaperAuditLogger auditLogger,
	PaperAdminInspectService adminInspectService,
	PaperTrustMenuService trustMenuService,
	PaperClaimWandState claimWandState,
	RideableEntityClassifier<Entity> rideableEntityClassifier
) {
}
