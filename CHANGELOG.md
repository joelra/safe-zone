# Changelog

## 1.7.2 — 2026-12-29

Important protection fixes, claim names, and the same commands and messages on Fabric and Paper. Recommended for every server.

### What's new

- **Claim names**: name the claim you are in with `/claim rename <name>`, or any of your claims with `/claim setname <claimId> <name>`. Admins can use `/sz setname`
- **Smoother claim outlines** that follow your aim while selecting and resizing, with less network traffic
- **Less chat spam**: the same "not allowed" warning appears at most once every 3 seconds
- **Paper**: clickable commands, wand sounds and particles, and long-range wand clicks, as on Fabric
- **Fabric**: `/sz here`, `/sz limits <player> [clear]`, `/claim trust` for the claim you are in, more claim details, and offline players in the Build Access menu
- **Changed on Fabric**: confirm `/sz removeall <player>` by adding `confirm`, as on Paper

### What's fixed

- **Both**: chests on the edge of a claim could be opened from outside, for example by placing a second chest next to them
- **Paper**: players without access could open chests and use other blocks inside claims, and explosions could hurt animals in claims
- **Fabric**: fire, lava, buckets, beds, and some mounts could get around claim protection
- **Fabric**: claims also blocked players at the same coordinates in the Nether and the End
- **Fabric**: a former owner with the Build Access menu still open could change who can build
- **Both**: `/sz tp` now puts you on the surface, and on Fabric it works from any dimension

### Compatibility notes

- Jars ship for Minecraft `1.21.11`, `26.1.x`, `26.2`, `26.3`, and `26.4.x`, for both Fabric and Paper
- The `1.21.11` jars need Java 21+; all `26.x` jars need Java 25
- Fabric servers on 26.4.x need Fabric API `0.169.4` or newer
- FastAsyncWorldEdit 2.16.1 stops a 26.4.1 server from starting. Leave it out until a compatible version is available
- Existing configs, claims, and data work unchanged

## 1.7.1 — 2026-12-28

Performance fixes for Fabric and Paper. Recommended for every server.

### What's fixed

- **Less server load on Fabric**: Safe Zone did unnecessary work for every online player several times a second, even for players who never used a claim wand. That work is now close to zero.
- **No more freezes from an unfinished selection**: selecting a first corner and then travelling far away with the wand still in hand could freeze the server, on both Fabric and Paper
- **Less network traffic from claim outlines**: outline markers are now sent when they change instead of all being resent several times a second. If a marker disappears, for example after its chunk reloads, it comes back within about 2 seconds.
- **Matching Build Access menu**: the help item in the trust menu is now a book on Fabric too, and the "Seen" line on player heads uses the same easier-to-read color as on Paper

### Compatibility notes

- Jars ship for Minecraft `1.21.11`, `26.1.x`, `26.2`, `26.3`, and `26.4.x`, for both Fabric and Paper
- The `1.21.11` jars run on Java 21+; all `26.x` jars require Java 25
- Fabric servers on 26.4.x need Fabric API `0.169.4` or newer
- FastAsyncWorldEdit does not list Minecraft 26.4 support yet, and the version we tested (2.16.1) stops a 26.4.1 server from starting — leave it out until a compatible FAWE release is available
- When updating from 1.6.0 or older, run `/sz reload` before stopping the server if you have edited `config.json` since it started; otherwise the old version overwrites those edits one last time
- Existing configs, claims, and data work unchanged

## 1.7.0 — 2026-12-28

Minecraft 26.4 support on Fabric and Paper, and a fix for config edits being lost on restart.

### What's new

- **Minecraft 26.4 and 26.4.1 support** on Fabric and Paper — pick the `+26.4.1` jar for either version, e.g. `SafeZone-Paper-1.7.0+26.4.1.jar` for a Paper server on 26.4.1
- **Config edits survive a restart**: changes made to `config.json` while the server was running were overwritten with the old settings when it stopped. This is fixed on every supported Minecraft version. Use `/sz reload` to apply edits without restarting — Minecraft's own `/reload` does not reload Safe Zone.
- **Maximum wand range works**: `wandSelectionRangeBlocks: 0` now gives the maximum range of 512 blocks instead of being reset to `64`. It costs more server time for each player holding the wand, so on busy servers raise the range only as far as you need. The default is still `64`, and values above `512` now count as `512`.
- **Less lag from the claim wand on Fabric**: aiming the wand into the distance no longer makes the server load or generate chunks

### Compatibility notes

- Jars ship for Minecraft `1.21.11`, `26.1.x`, `26.2`, `26.3`, and `26.4.x`, for both Fabric and Paper
- The `1.21.11` jars run on Java 21+; all `26.x` jars require Java 25
- Fabric servers on 26.4.x need Fabric API `0.169.4` or newer
- FastAsyncWorldEdit does not list Minecraft 26.4 support yet, and the version we tested (2.16.1) stops a 26.4.1 server from starting — leave it out until a compatible FAWE release is available. The Axiom integration works on 26.4.1.
- **When updating, run `/sz reload` before stopping the old version** if you have edited `config.json` since the server started; otherwise the old version overwrites those edits one last time
- Existing configs, claims, and data work unchanged

## 1.6.0 — 2026-10-29

Minecraft 26.3 support on Fabric and Paper.

### What's new

- **Minecraft 26.3 support** on Fabric and Paper — pick the `+26.3` jar, e.g. `SafeZone-Paper-1.6.0+26.3.jar` for a Paper server on 26.3

### Compatibility notes

- Jars ship for Minecraft `1.21.11`, `26.1.x`, `26.2`, and `26.3`, for both Fabric and Paper
- The `1.21.11` jars run on Java 21+; all `26.x` jars require Java 25
- Existing configs, claims, and data work unchanged

## 1.5.0 — 2026-08-12

Minecraft 26.2 support — and one download for every server we support: this release ships a jar per Minecraft version for both Fabric and Paper.

### What's new

- **Minecraft 26.2 support** on Fabric and Paper
- **Pick the jar that matches your server**: each release now includes builds for Minecraft `1.21.11`, `26.1.x`, and `26.2` — e.g. a Paper server on 26.2 wants `SafeZone-Paper-1.5.0+26.2.jar`
- **Wind charges work again** (#5, #6): wind-charge and Breeze wind-burst knockback was wrongly blocked in the wilderness and inside claims you own or are trusted in. Wind charges now launch players everywhere, while TNT and creeper protection inside claims is unchanged.
- **New config option `windChargeKnockbackInClaims`** (default `true`): set it to `false` if you want wind-charge knockback suppressed for players standing inside claims — the wilderness is never affected. Apply with `/sz reload`.

### Compatibility notes

- The `1.21.11` jars run on Java 21+; the `26.1.x` and `26.2` jars require Java 25
- Existing configs, claims, and data work unchanged — the new config key is optional
- FastAsyncWorldEdit integration stays dormant until FAWE ships a 26.2 build; WorldEdit and Axiom integrations are unaffected

## 1.4.0

Update to **Minecraft 26.1** (26.1, 26.1.1, 26.1.2) on Fabric and Paper.

### Highlights

- Java 25 / Minecraft 26.1 toolchain migration for both loaders
- Axiom integration updated for 26.1; FAWE integration awaiting an upstream 26.1 build

## 1.3.1

- Fix claim visualization blocks not reappearing after chunks reload

## 1.3.0

Claim visualization improvements.

### Highlights

- Improved claim preview and outline rendering
- Off-hand wand support and `/claim show` toggle
- Trust menu improvements

## 1.1.0

First release with **Paper** support alongside Fabric.

### Highlights

- Split into shared-core, Fabric, and Paper modules; Paper plugin release jar
- Axiom and FAWE/WorldEdit integration for claim-restricted editing on Paper
- Long-range wand selection and configurable visualization settings
- Claim resize fixes

## 1.0.0

Initial public release for **Minecraft 1.21.11** on Fabric.

### Highlights

- Server-side-compatible land claims for unmodded clients
- Golden Hoe claim wand workflow, including first-join starter kit support
- Two-corner claim creation, resizing, removal confirmation, and vanilla menu trust management
- Player `/claim` tools and admin `/sz` management commands
- Persistent JSON-backed storage under `<world>\safe-zone\`
- Core protection coverage for block interaction, explosions, fluids, fire spread, and common entity interactions

### Known limitations

- Piston movement protection is still future work
- Enderman grief prevention is still future work
- General non-explosion entity-damage protection is still future work
- Claim inactivity expiry is configurable; `claimExpiryDays = 0` disables it, and owner login refreshes active claims while removing already-expired ones
