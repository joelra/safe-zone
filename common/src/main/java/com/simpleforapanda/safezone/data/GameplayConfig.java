package com.simpleforapanda.safezone.data;

import java.util.concurrent.TimeUnit;

public class GameplayConfig {
	public static final String DEFAULT_CLAIM_WAND_ITEM_ID = "minecraft:golden_hoe";
	public static final int DEFAULT_MAX_CLAIMS = 3;
	public static final int DEFAULT_MAX_CLAIM_WIDTH = 64;
	public static final int DEFAULT_MAX_CLAIM_DEPTH = 64;
	public static final int DEFAULT_MIN_CLAIM_DISTANCE = 10;
	public static final int DEFAULT_CLAIM_EXPIRY_DAYS = 0;
	public static final int DEFAULT_NOTIFICATION_RETENTION_DAYS = 30;
	public static final int DEFAULT_WAND_REMOVE_CONFIRM_SECONDS = 5;
	public static final int DEFAULT_COMMAND_REMOVE_CONFIRM_SECONDS = 10;
	public static final int DEFAULT_WAND_SELECTION_RANGE_BLOCKS = 64;
	/** The maximum vanilla render distance, in blocks. */
	public static final int MAX_WAND_SELECTION_RANGE_BLOCKS = 512;
	public static final int DEFAULT_WAND_OUTLINE_STEP = 4;
	public static final int DEFAULT_WAND_CONFIRM_DISPLAY_SECONDS = 3;

	/** Glowing lines along the exact edge. */
	public static final String OUTLINE_LINES = "lines";
	/** Colored blocks that only the viewer sees. */
	public static final String OUTLINE_BLOCKS = "blocks";

	public String claimWandItemId = DEFAULT_CLAIM_WAND_ITEM_ID;
	public boolean starterKitEnabled = true;
	public boolean dropStarterKitWhenInventoryFull = true;
	public int defaultMaxClaims = DEFAULT_MAX_CLAIMS;
	public int maxClaimWidth = DEFAULT_MAX_CLAIM_WIDTH;
	public int maxClaimDepth = DEFAULT_MAX_CLAIM_DEPTH;
	public boolean claimGapEnforced = false;
	public int claimGapMinDistance = DEFAULT_MIN_CLAIM_DISTANCE;
	public int claimExpiryDays = DEFAULT_CLAIM_EXPIRY_DAYS;
	public boolean notificationsEnabled = true;
	public int notificationRetentionDays = DEFAULT_NOTIFICATION_RETENTION_DAYS;
	public int wandRemoveConfirmSeconds = DEFAULT_WAND_REMOVE_CONFIRM_SECONDS;
	public int commandRemoveConfirmSeconds = DEFAULT_COMMAND_REMOVE_CONFIRM_SECONDS;
	public int wandSelectionRangeBlocks = DEFAULT_WAND_SELECTION_RANGE_BLOCKS;
	/** How claims are outlined: {@link #OUTLINE_LINES} or {@link #OUTLINE_BLOCKS}. */
	public String outlineStyle = OUTLINE_LINES;
	/** Spacing of the ghost blocks; only used by {@link #OUTLINE_BLOCKS}. */
	public int wandOutlineStep = DEFAULT_WAND_OUTLINE_STEP;
	public int wandConfirmDisplaySeconds = DEFAULT_WAND_CONFIRM_DISPLAY_SECONDS;
	/**
	 * Whether wind-charge knockback still applies to players standing inside claims.
	 * Defaults to true (wind charges are a movement mechanic, not griefing). Server
	 * admins can set this to false to suppress wind-charge knockback for any player
	 * located inside a claim; the wilderness is never affected.
	 */
	public boolean windChargeKnockbackInClaims = true;

	public void ensureDefaults() {
		if (this.claimWandItemId == null || this.claimWandItemId.isBlank()) {
			this.claimWandItemId = DEFAULT_CLAIM_WAND_ITEM_ID;
		}
		if (this.defaultMaxClaims < 0) {
			this.defaultMaxClaims = DEFAULT_MAX_CLAIMS;
		}
		if (this.maxClaimWidth < 1) {
			this.maxClaimWidth = DEFAULT_MAX_CLAIM_WIDTH;
		}
		if (this.maxClaimDepth < 1) {
			this.maxClaimDepth = DEFAULT_MAX_CLAIM_DEPTH;
		}
		if (this.claimGapMinDistance < 0) {
			this.claimGapMinDistance = DEFAULT_MIN_CLAIM_DISTANCE;
		}
		if (this.claimExpiryDays < 0) {
			this.claimExpiryDays = DEFAULT_CLAIM_EXPIRY_DAYS;
		}
		if (this.notificationRetentionDays < 1) {
			this.notificationRetentionDays = DEFAULT_NOTIFICATION_RETENTION_DAYS;
		}
		if (this.wandRemoveConfirmSeconds < 1) {
			this.wandRemoveConfirmSeconds = DEFAULT_WAND_REMOVE_CONFIRM_SECONDS;
		}
		if (this.commandRemoveConfirmSeconds < 1) {
			this.commandRemoveConfirmSeconds = DEFAULT_COMMAND_REMOVE_CONFIRM_SECONDS;
		}
		// 0 is valid: it selects the maximum range.
		if (this.wandSelectionRangeBlocks < 0) {
			this.wandSelectionRangeBlocks = DEFAULT_WAND_SELECTION_RANGE_BLOCKS;
		}
		this.outlineStyle = usesBlockOutlines() ? OUTLINE_BLOCKS : OUTLINE_LINES;
		if (this.wandOutlineStep < 1) {
			this.wandOutlineStep = DEFAULT_WAND_OUTLINE_STEP;
		}
		if (this.wandConfirmDisplaySeconds < 0) {
			this.wandConfirmDisplaySeconds = DEFAULT_WAND_CONFIRM_DISPLAY_SECONDS;
		}
	}

	public boolean usesBlockOutlines() {
		return this.outlineStyle != null && this.outlineStyle.trim().equalsIgnoreCase(OUTLINE_BLOCKS);
	}

	public int effectiveMinDistance() {
		return this.claimGapEnforced ? this.claimGapMinDistance : 0;
	}

	public long claimExpiryMillis() {
		if (this.claimExpiryDays <= 0) {
			return 0L;
		}
		return TimeUnit.DAYS.toMillis(this.claimExpiryDays);
	}

	public long notificationRetentionMillis() {
		return TimeUnit.DAYS.toMillis(this.notificationRetentionDays);
	}

	/**
	 * Returns the effective wand selection range in blocks.
	 * A configured value of {@code 0} means {@link #MAX_WAND_SELECTION_RANGE_BLOCKS}, which
	 * also caps larger values. Always use this instead of reading the raw setting.
	 */
	public int effectiveWandSelectionRange() {
		return this.wandSelectionRangeBlocks == 0
			? MAX_WAND_SELECTION_RANGE_BLOCKS
			: Math.min(this.wandSelectionRangeBlocks, MAX_WAND_SELECTION_RANGE_BLOCKS);
	}

	public long wandRemoveConfirmWindowMillis() {
		return TimeUnit.SECONDS.toMillis(this.wandRemoveConfirmSeconds);
	}

	public long commandRemoveConfirmWindowMillis() {
		return TimeUnit.SECONDS.toMillis(this.commandRemoveConfirmSeconds);
	}

	public long wandConfirmDisplayMillis() {
		return TimeUnit.SECONDS.toMillis(this.wandConfirmDisplaySeconds);
	}

	public GameplayConfig copy() {
		GameplayConfig copy = new GameplayConfig();
		copy.claimWandItemId = this.claimWandItemId;
		copy.starterKitEnabled = this.starterKitEnabled;
		copy.dropStarterKitWhenInventoryFull = this.dropStarterKitWhenInventoryFull;
		copy.defaultMaxClaims = this.defaultMaxClaims;
		copy.maxClaimWidth = this.maxClaimWidth;
		copy.maxClaimDepth = this.maxClaimDepth;
		copy.claimGapEnforced = this.claimGapEnforced;
		copy.claimGapMinDistance = this.claimGapMinDistance;
		copy.claimExpiryDays = this.claimExpiryDays;
		copy.notificationsEnabled = this.notificationsEnabled;
		copy.notificationRetentionDays = this.notificationRetentionDays;
		copy.wandRemoveConfirmSeconds = this.wandRemoveConfirmSeconds;
		copy.commandRemoveConfirmSeconds = this.commandRemoveConfirmSeconds;
		copy.wandSelectionRangeBlocks = this.wandSelectionRangeBlocks;
		copy.outlineStyle = this.outlineStyle;
		copy.wandOutlineStep = this.wandOutlineStep;
		copy.wandConfirmDisplaySeconds = this.wandConfirmDisplaySeconds;
		copy.windChargeKnockbackInClaims = this.windChargeKnockbackInClaims;
		return copy;
	}
}
