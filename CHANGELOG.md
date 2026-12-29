# Changelog

## 1.7.2 (unreleased)

Important protection fixes, the same commands and messages on Fabric and Paper, and smoother claim outlines. Recommended for every server.

### What's new

- **Name your claims**: stand in your claim and run `/claim rename <name>`, or use `/claim setname <claimId> <name>` for any of your claims. The name shows in lists, messages, and the claim display. Use `clear` as the name to remove it. Other commands still use the claim ID. Admins can name any claim with `/sz setname`
- **Smoother outlines while selecting and resizing**: the outline now follows your aim about 10 times a second instead of 2.5, and its markers stay in place as the area grows instead of all shifting when you drag certain corners
- **Less network traffic from claim outlines**: nearby outline markers are now sent together, including the ones from `/claim show`
- **Wand sounds and particles on Paper**: selecting, claiming, resizing, removing, and cancelling now play the same sounds and particles as on Fabric
- **Clickable commands on Paper**: `/claim` and `/sz` now have the buttons Fabric already had, for example to teleport, open the Build Access menu, or turn pages. Messages, help, and claim details now read the same on both
- **More claim details on Fabric**: `/claim info` and `/sz info` now also show the corners and when the claim was created and last active, and `/claim status` shows the claim you are in. Only the owner, trusted players, and admins see who is trusted
- **New on Fabric**:
  - `/sz here` shows the claim you are standing in
  - `/sz limits <player>` shows a player's claim limit, and `/sz limits <player> clear` goes back to the default
  - `/claim trust` without a claim ID uses the claim you are standing in
  - The Build Access menu also lists players who are offline, as on Paper
  - Both players are told when an admin transfers a claim
- **Less chat spam**: when you try to build, break, or claim where you are not allowed, the same warning now appears at most once every 3 seconds instead of filling chat while you hold the button. The attempts themselves are still always blocked
- **Changed on Fabric**: `/sz removeall <player>` is now confirmed with `/sz removeall <player> confirm`, as on Paper, instead of running it twice
- **Remove a claim you are standing in on Paper**: Shift + right-click with the claim wand now also works when you are looking at a block outside the claim

### What's fixed

- **Chests and other blocks are protected on Paper**: players without access could open chests, flip levers, and use other blocks inside a claim with an empty hand or while holding a block or bucket, or use items such as bone meal from their offhand
- **Chests on the edge of a claim are protected**: they could be opened from outside the claim while holding a block, or by placing a second chest outside to make a double chest
- **Claims no longer affect the Nether and the End on Fabric**: a claim also blocked players and explosions at the same coordinates in other dimensions
- **Fire and lava outside a claim no longer start fires inside it on Fabric**. As on Paper, fire inside a claim no longer spreads either
- **Water, lava, and powder snow can no longer be scooped up from someone else's claim on Fabric**
- **Beds can no longer be placed so they reach into someone else's claim on Fabric**
- **Happy ghasts and nautiluses in claims can no longer be ridden by players without access on Fabric**, like other mounts
- **Animals in claims are safe from explosions on Paper**, as they already were on Fabric. Explosions without a source, such as some set off by other plugins, no longer get past claim protection either
- **`/sz tp` works from any dimension on Fabric**: it now takes you to the claim in the Overworld. It also puts you on the surface instead of inside the ground when the claim is far away or in another dimension
- **The Build Access menu closes for a former owner**: someone who had it open while losing the claim could still change who can build on Fabric
- **Long-range wand clicks work on Paper**: right-clicking with the claim wand only worked on blocks within normal reach, even though the outline followed your aim further away. You can now pick and resize corners from a distance, up to `wandSelectionRangeBlocks`.

### Compatibility notes

- Jars ship for Minecraft `1.21.11`, `26.1.x`, `26.2`, `26.3`, and `26.4.x`, for both Fabric and Paper
- The `1.21.11` jars run on Java 21+; all `26.x` jars require Java 25
- Fabric servers on 26.4.x need Fabric API `0.169.4` or newer
- FastAsyncWorldEdit does not list Minecraft 26.4 support yet, and the version we tested (2.16.1) stops a 26.4.1 server from starting — leave it out until a compatible FAWE release is available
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
