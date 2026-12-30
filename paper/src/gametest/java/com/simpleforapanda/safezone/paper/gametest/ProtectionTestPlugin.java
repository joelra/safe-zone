package com.simpleforapanda.safezone.paper.gametest;

import com.simpleforapanda.safezone.data.ClaimCoordinates;
import com.simpleforapanda.safezone.data.ClaimData;
import com.simpleforapanda.safezone.data.GameplayConfig;
import com.simpleforapanda.safezone.paper.runtime.PaperClaimStore;
import com.simpleforapanda.safezone.paper.runtime.PaperRuntime;
import com.simpleforapanda.safezone.paper.listener.PaperClaimVisualizationService;
import com.simpleforapanda.safezone.paper.listener.PaperProtectionListener;
import com.simpleforapanda.safezone.text.RefusalLimiter;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.Powerable;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Runs once at startup, writes {@code protection-test-result.txt}, and stops the server.
 * Start it with {@code :paper:<mc>:runProtectionTest}. Every check first runs without a claim, to prove
 * the action works at all. The commands are checked last. Fabric's {@code ClaimCoverageGameTest} covers the same cases, so keep the two in step.
 */
public final class ProtectionTestPlugin extends JavaPlugin {
	private static final int X = 3200;
	private static final int Y = 150;
	private static final int Z = 3200;
	private static final int CLAIM_SIZE = 9;
	private static final int FIRE_ATTEMPTS = 4000;

	private final List<String> results = new ArrayList<>();
	private World world;
	private PaperRuntime runtime;
	private PaperClaimStore claims;
	private PaperClaimVisualizationService outlines;
	private TestPlayer stranger;
	private Player player;

	@Override
	public void onEnable() {
		Bukkit.getScheduler().runTaskLater(this, () -> guarded(this::prepare), 20L);
	}

	private interface Step {
		void run() throws Exception;
	}

	private interface Attempt {
		boolean worked() throws Exception;
	}

	private void guarded(Step step) {
		try {
			step.run();
		} catch (Throwable failure) {
			getLogger().log(java.util.logging.Level.SEVERE, "Protection tests could not run", failure);
			this.results.add("FAIL could not run: " + failure);
			finish();
		}
	}

	private void prepare() throws Exception {
		Object plugin = Bukkit.getPluginManager().getPlugin("SafeZone");
		Field runtime = plugin.getClass().getDeclaredField("runtime");
		runtime.setAccessible(true);
		this.runtime = (PaperRuntime) runtime.get(plugin);
		this.claims = this.runtime.services().claimStore();
		Field outlines = PaperRuntime.class.getDeclaredField("claimVisualizationService");
		outlines.setAccessible(true);
		this.outlines = (PaperClaimVisualizationService) outlines.get(this.runtime);
		this.world = Bukkit.getWorlds().getFirst();
		this.world.setStorm(false); // Rain puts fires out, which would break the fire checks.
		for (int chunkX = (X >> 4) - 1; chunkX <= (X >> 4) + 1; chunkX++) {
			for (int chunkZ = (Z >> 4) - 1; chunkZ <= (Z >> 4) + 1; chunkZ++) {
				this.world.addPluginChunkTicket(chunkX, chunkZ, this);
			}
		}
		this.stranger = new TestPlayer(TestPlayer.call(this.world, "getHandle"), new UUID(7L, 7L), "Stranger");
		this.player = this.stranger.bukkit();
		this.player.setGameMode(GameMode.SURVIVAL);
		this.player.teleport(at(4, 1, 2).getLocation());
		Bukkit.getScheduler().runTaskLater(this, () -> guarded(() -> {
			runTests();
			testOutlines();
			finish();
		}), 60L);
	}

	private void runTests() throws Exception {
		Block inside = at(4, 1, 4);
		Block floor = at(4, 0, 4);
		Block edge = at(0, 1, 4);
		Block outside = at(-1, 1, 4);

		for (Material held : new Material[] {Material.AIR, Material.STICK, Material.DIRT, Material.BUCKET}) {
			onlyWorksOutsideClaims("open a chest holding " + held, () -> opensChest(inside, BlockFace.NORTH, held));
		}
		onlyWorksOutsideClaims("open a chest on the edge holding dirt", () -> opensChest(edge, BlockFace.WEST, Material.DIRT));
		for (Material border : new Material[] {Material.STONE, Material.OAK_FENCE}) {
			alwaysWorks("build against " + border + " on the edge", () -> {
				edge.setType(border);
				hold(Material.DIRT, Material.AIR);
				this.stranger.useOn(edge, BlockFace.WEST, EquipmentSlot.HAND);
				return outside.getType() == Material.DIRT;
			});
		}
		alwaysWorks("build against a chest on the edge while sneaking", () -> {
			edge.setType(Material.CHEST);
			hold(Material.DIRT, Material.AIR);
			this.player.setSneaking(true);
			this.stranger.useOn(edge, BlockFace.WEST, EquipmentSlot.HAND);
			this.player.setSneaking(false);
			return outside.getType() == Material.DIRT;
		});
		// Both halves of a double chest open the whole chest, so a half outside must not reach one inside.
		for (boolean sneaking : new boolean[] {true, false}) {
			onlyWorksOutsideClaims("join a chest on the edge, sneaking: " + sneaking, () -> {
				outside.setType(Material.AIR);
				edge.setBlockData(Bukkit.createBlockData("minecraft:chest[facing=north]"));
				this.player.teleport(new Location(this.world, X - 0.5D, Y + 1.0D, Z + 2.5D, 0.0F, 45.0F));
				hold(Material.CHEST, Material.AIR);
				this.player.setSneaking(sneaking);
				if (sneaking) {
					this.stranger.useOn(edge, BlockFace.WEST, EquipmentSlot.HAND);
				} else {
					this.stranger.useOn(at(-1, 0, 4), BlockFace.UP, EquipmentSlot.HAND);
				}
				this.player.setSneaking(false);
				return ((Chest) edge.getBlockData()).getType() != Chest.Type.SINGLE;
			});
		}
		onlyWorksOutsideClaims("open the outer half of a double chest", () -> {
			outside.setBlockData(Bukkit.createBlockData("minecraft:chest[facing=north,type=left]"), false);
			edge.setBlockData(Bukkit.createBlockData("minecraft:chest[facing=north,type=right]"), false);
			hold(Material.AIR, Material.AIR);
			this.stranger.useOn(outside, BlockFace.NORTH, EquipmentSlot.HAND);
			boolean opened = this.player.getOpenInventory().getTopInventory().getSize() == 54;
			this.player.closeInventory();
			return opened;
		});
		onlyWorksOutsideClaims("flip a lever", () -> {
			inside.setType(Material.LEVER);
			this.stranger.useOn(inside, BlockFace.UP, EquipmentSlot.HAND);
			return ((Powerable) inside.getBlockData()).isPowered();
		});
		onlyWorksOutsideClaims("use bone meal from the offhand", () -> {
			floor.setType(Material.FARMLAND);
			inside.setType(Material.WHEAT);
			hold(Material.AIR, Material.BONE_MEAL);
			this.stranger.useOn(inside, BlockFace.UP, EquipmentSlot.OFF_HAND);
			return ((Ageable) inside.getBlockData()).getAge() > 0;
		});
		onlyWorksOutsideClaims("place a block", () -> {
			hold(Material.DIRT, Material.AIR);
			this.stranger.useOn(floor, BlockFace.UP, EquipmentSlot.HAND);
			return inside.getType() == Material.DIRT;
		});
		onlyWorksOutsideClaims("break a block", () -> {
			inside.setType(Material.DIRT);
			this.player.breakBlock(inside);
			return inside.isEmpty();
		});
		onlyWorksOutsideClaims("scoop up water", () -> {
			floor.setType(Material.WATER, false);
			lookDownAt(floor);
			hold(Material.BUCKET, Material.AIR);
			this.stranger.useItem();
			return floor.isEmpty();
		});
		onlyWorksOutsideClaims("pour water", () -> {
			lookDownAt(floor);
			hold(Material.WATER_BUCKET, Material.AIR);
			this.stranger.useItem();
			return inside.getType() == Material.WATER;
		});
		onlyWorksOutsideClaims("place a bed that reaches inside", () -> {
			this.player.teleport(new Location(this.world, X - 1.5D, Y + 1.0D, Z + 4.5D, -90.0F, 60.0F));
			hold(Material.RED_BED, Material.AIR);
			this.stranger.useOn(at(-1, 0, 4), BlockFace.UP, EquipmentSlot.HAND);
			return edge.getType() == Material.RED_BED;
		});
		onlyWorksOutsideClaims("spread fire inside", () -> {
			fuel(0);
			at(-1, 0, 4).setType(Material.NETHERRACK);
			return firesInside(() -> {
				outside.setType(Material.FIRE);
				outside.tick();
			});
		});
		onlyWorksOutsideClaims("start fires inside with lava", () -> {
			fuel(3);
			return firesInside(() -> {
				outside.setType(Material.LAVA, false);
				outside.randomTick();
			});
		});
		onlyWorksOutsideClaims("hurt animals with an explosion", () -> {
			Cow cow = this.world.spawn(at(6, 1, 6).getLocation().add(0.5D, 0.0D, 0.5D), Cow.class);
			double health = cow.getHealth();
			this.world.createExplosion(at(4, 1, 6).getLocation().add(0.5D, 0.5D, 0.5D), 2.0F);
			boolean hurt = cow.getHealth() < health;
			cow.remove();
			return hurt;
		});
		World nether = Bukkit.getWorlds().stream().filter(other -> other.getEnvironment() == World.Environment.NETHER).findFirst().orElseThrow();
		Block netherBlock = nether.getBlockAt(X + 4, 64, Z + 4);
		alwaysWorks("break a block in the Nether at a claim's coordinates", () -> {
			netherBlock.setType(Material.DIRT);
			this.player.teleport(netherBlock.getLocation().add(0.5D, 1.0D, 0.5D));
			this.player.breakBlock(netherBlock);
			return netherBlock.isEmpty();
		});

		reset();
		claim();
		this.player.teleport(netherBlock.getLocation().add(0.5D, 1.0D, 0.5D));
		this.player.setOp(true);
		this.player.performCommand("sz tp " + this.claims.getClaimIds().getFirst());
		record("/sz tp leaves the Nether", this.claims.getClaimAt(this.player.getLocation()).isPresent());

		int far = X + 5000;
		record("control: the far claim is not loaded yet", !this.world.isChunkLoaded(far >> 4, far >> 4));
		ClaimData farClaim = this.claims.createClaim(this.world, new UUID(8L, 8L), "Owner",
			new ClaimCoordinates(far, Y, far), new ClaimCoordinates(far + 8, Y, far + 8)).claim();
		this.player.performCommand("sz tp " + farClaim.claimId);
		this.player.setOp(false);
		Block feet = this.player.getLocation().getBlock();
		record("/sz tp lands on the surface of a far claim", this.claims.getClaimAt(this.player.getLocation()).isPresent()
			&& feet.isEmpty() && !feet.getRelative(BlockFace.DOWN).isEmpty());

		// A hill under a tall tree's branches, then the same spot with a trunk up into the leaves.
		for (int y = 0; y < 10; y++) {
			feet.getRelative(BlockFace.UP, y).setType(Material.STONE);
		}
		Block hilltop = feet.getRelative(BlockFace.UP, 10);
		Block leaves = hilltop.getRelative(BlockFace.UP, 4);
		leaves.setType(Material.OAK_LEAVES);
		this.player.setOp(true);
		this.player.performCommand("sz tp " + farClaim.claimId);
		record("/sz tp lands on a hill", this.player.getLocation().getBlock().equals(hilltop));
		for (int y = 0; y < 4; y++) {
			hilltop.getRelative(BlockFace.UP, y).setType(Material.OAK_LOG);
		}
		this.player.performCommand("sz tp " + farClaim.claimId);
		this.player.setOp(false);
		record("/sz tp lands above a tree", this.player.getLocation().getBlock().equals(leaves.getRelative(BlockFace.UP)));

		reset();
		claim();
		Block claimed = at(4, 0, 4);
		// The checks above already had this player refused, which would hide the first message here.
		Field refusals = PaperProtectionListener.class.getDeclaredField("REFUSALS");
		refusals.setAccessible(true);
		((RefusalLimiter) refusals.get(null)).forget(this.player.getUniqueId());
		int before = this.stranger.chatMessages();
		for (int i = 0; i < 20; i++) {
			this.player.breakBlock(claimed);
		}
		record("20 blocked breaks send one message", !claimed.isEmpty() && this.stranger.chatMessages() == before + 1);
		hold(Material.GOLDEN_HOE, Material.AIR);
		before = this.stranger.chatMessages();
		for (int i = 0; i < 20; i++) {
			this.stranger.useOn(claimed, BlockFace.UP, EquipmentSlot.HAND);
		}
		record("20 blocked wand clicks send one message", this.stranger.chatMessages() == before + 1);

		testCommands();
	}

	/** What the commands say and decide is shared with Fabric and covered by the unit tests in {@code common}. */
	private void testCommands() {
		reset();
		this.player.setOp(false);
		UUID id = this.player.getUniqueId();
		claim();
		ClaimData claim = this.claims.getClaims().getFirst();
		int defaultLimit = this.claims.service().getMaxClaims(id);

		this.player.performCommand("sz remove " + claim.claimId);
		record("/sz needs permission", exists(claim));
		console("sz limits Stranger " + (defaultLimit + 5));
		record("/sz limits sets a limit", this.claims.service().getMaxClaims(id) == defaultLimit + 5);
		console("sz limits Stranger clear");
		record("/sz limits clear restores the default", this.claims.service().getMaxClaims(id) == defaultLimit);
		console("sz trust " + claim.claimId + " Stranger");
		record("/sz trust gives access", claim.isTrusted(id));
		console("sz untrust " + claim.claimId + " Stranger");
		record("/sz untrust takes it back", !claim.isTrusted(id));
		console("sz givewand Stranger");
		record("/sz givewand gives the wand", this.player.getInventory().contains(Material.GOLDEN_HOE));
		console("sz transfer " + claim.claimId + " Stranger");
		record("/sz transfer moves the claim", claim.owns(id));

		this.player.performCommand("claim setname " + claim.claimId + " Sky Base");
		record("/claim setname names the claim", "Sky Base".equals(claim.name));
		this.player.performCommand("claim rename Old Town");
		record("/claim rename names the claim you are in", "Old Town".equals(claim.name));
		console("sz setname " + claim.claimId + " clear");
		record("/sz setname clear removes the name", claim.name == null);

		boolean shown = this.claims.isClaimShowEnabled(id);
		this.player.performCommand("claim show");
		record("/claim show toggles outlines", this.claims.isClaimShowEnabled(id) != shown);
		this.player.performCommand("claim trust");
		boolean opened = this.player.getOpenInventory().getTopInventory().getSize() == 54;
		record("/claim trust opens the menu here", opened);
		if (opened) {
			// Someone who never joined is only listed because they are trusted, in the first head slot.
			UUID friend = new UUID(9L, 9L);
			this.claims.setPlayerTrusted(claim.claimId, friend, "Friend", true);
			this.player.performCommand("claim trust");
			clickMenu(9);
			record("the trust menu removes access", !claim.isTrusted(friend));
			this.claims.setPlayerTrusted(claim.claimId, friend, "Friend", true);
			this.player.performCommand("claim trust");
			this.claims.transferClaim(claim.claimId, new UUID(8L, 8L), "Owner");
			clickMenu(9);
			record("the trust menu ignores a former owner", claim.isTrusted(friend));
			this.claims.transferClaim(claim.claimId, id, "Stranger");
		}
		this.player.performCommand("claim remove " + claim.claimId);
		record("/claim remove asks first", exists(claim));
		this.player.performCommand("claim remove " + claim.claimId);
		record("/claim remove works the second time", !exists(claim));

		claim();
		ClaimData owned = this.claims.getClaims().getFirst();
		console("sz transfer " + owned.claimId + " Stranger");
		console("sz removeall Stranger");
		record("/sz removeall asks first", exists(owned));
		console("sz reload");
		record("/sz reload keeps the claims", exists(owned));
		console("sz removeall Stranger confirm");
		record("/sz removeall confirm removes them", !exists(owned));
	}

	/** Both outline styles, and that the displays behind the glowing lines stay private and get cleaned up. */
	private void testOutlines() throws Exception {
		reset();
		claim();
		hold(Material.GOLDEN_HOE, Material.AIR);

		useOutlineStyle(GameplayConfig.OUTLINE_LINES);
		this.outlines.refreshPlayer(this.player);
		var displays = this.world.getEntitiesByClass(BlockDisplay.class);
		record("glowing lines outline a claim", this.outlines.shownLines(this.player) >= 8
			&& displays.size() == this.outlines.shownLines(this.player) && this.outlines.shownBlocks(this.player) == 0);
		record("only the viewer sees the glowing lines, and they are not saved", displays.stream().allMatch(display ->
			this.player.canSee(display) && !display.isVisibleByDefault() && !display.isPersistent()));

		displays.iterator().next().remove();
		this.outlines.refreshPlayer(this.player);
		record("a removed line comes back", this.world.getEntitiesByClass(BlockDisplay.class).size() == displays.size());

		useOutlineStyle("Blocks"); // Any capitalization works.
		this.outlines.refreshPlayer(this.player);
		record("the ghost block style replaces the lines", this.outlines.shownBlocks(this.player) > 0
			&& this.world.getEntitiesByClass(BlockDisplay.class).isEmpty());

		useOutlineStyle(GameplayConfig.OUTLINE_LINES);
		this.outlines.refreshPlayer(this.player);
		boolean switchedBack = this.outlines.shownBlocks(this.player) == 0 && this.outlines.shownLines(this.player) > 0;
		hold(Material.AIR, Material.AIR);
		this.outlines.refreshPlayer(this.player);
		record("putting the wand away removes the lines", switchedBack && this.world.getEntitiesByClass(BlockDisplay.class).isEmpty());
	}

	/** Edits config.json and reloads it, as an admin would. */
	private void useOutlineStyle(String style) throws java.io.IOException {
		Path file = Path.of("plugins", "SafeZone", "config.json");
		String config = Files.readString(file);
		String changed = config.replaceFirst("\"outlineStyle\": \"\\w+\"", "\"outlineStyle\": \"" + style + "\"");
		if (!changed.contains("\"outlineStyle\": \"" + style + "\"")) {
			throw new IllegalStateException("config.json has no outlineStyle: " + config);
		}
		Files.writeString(file, changed);
		this.runtime.services().configService().load();
	}

	private void clickMenu(int slot) {
		Bukkit.getPluginManager().callEvent(new InventoryClickEvent(this.player.getOpenInventory(), InventoryType.SlotType.CONTAINER, slot,
			ClickType.LEFT, InventoryAction.PICKUP_ALL));
	}

	private static void console(String command) {
		Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
	}

	private boolean exists(ClaimData claim) {
		return this.claims.getClaim(claim.claimId).isPresent();
	}

	private void onlyWorksOutsideClaims(String action, Attempt attempt) throws Exception {
		check(action, attempt, false);
	}

	private void alwaysWorks(String action, Attempt attempt) throws Exception {
		check(action, attempt, true);
	}

	private void check(String action, Attempt attempt, boolean allowedWithClaim) throws Exception {
		reset();
		record("control, no claim: " + action, attempt.worked());
		reset();
		claim();
		boolean worked = attempt.worked();
		record((allowedWithClaim ? "allowed: " : "blocked: ") + action, worked == allowedWithClaim);
	}

	private void record(String name, boolean passed) {
		this.results.add((passed ? "PASS " : "FAIL ") + name);
	}

	private void claim() {
		var result = this.claims.createClaim(this.world, new UUID(8L, 8L), "Owner",
			new ClaimCoordinates(X, Y, Z), new ClaimCoordinates(X + CLAIM_SIZE - 1, Y, Z + CLAIM_SIZE - 1));
		if (!result.created()) {
			throw new IllegalStateException("Test claim creation failed: " + result.failure());
		}
	}

	private void reset() {
		for (ClaimData claim : List.copyOf(this.claims.getClaims())) {
			this.claims.removeClaim(claim.claimId);
		}
		this.player.closeInventory();
		hold(Material.AIR, Material.AIR);
		for (int x = -5; x <= CLAIM_SIZE + 1; x++) {
			for (int z = -3; z <= CLAIM_SIZE + 2; z++) {
				at(x, 0, z).setType(Material.STONE, false);
				for (int y = 1; y < 7; y++) {
					at(x, y, z).setType(Material.AIR, false);
				}
			}
		}
		this.player.teleport(at(4, 1, 2).getLocation().add(0.5D, 0.0D, 0.5D));
	}

	private boolean opensChest(Block chest, BlockFace face, Material held) throws Exception {
		chest.setType(Material.CHEST);
		hold(held, Material.AIR);
		this.stranger.useOn(chest, face, EquipmentSlot.HAND);
		return this.player.getOpenInventory().getType() == InventoryType.CHEST;
	}

	private boolean firesInside(Step attempt) throws Exception {
		for (int i = 0; i < FIRE_ATTEMPTS; i++) {
			attempt.run();
			for (int x = 0; x < 5; x++) {
				for (int z = 2; z < 7; z++) {
					for (int y = 1; y < 6; y++) {
						if (at(x, y, z).getType() == Material.FIRE) {
							return true;
						}
					}
				}
			}
		}
		return false;
	}

	private void fuel(int y) {
		for (int x = 0; x < 5; x++) {
			for (int z = 2; z < 7; z++) {
				at(x, y, z).setType(Material.OAK_PLANKS);
			}
		}
	}

	private void lookDownAt(Block block) {
		this.player.teleport(new Location(this.world, block.getX() + 0.5D, block.getY() + 1.0D, block.getZ() + 0.5D, 0.0F, 90.0F));
	}

	private void hold(Material mainHand, Material offHand) {
		this.player.getInventory().setItemInMainHand(new ItemStack(mainHand));
		this.player.getInventory().setItemInOffHand(new ItemStack(offHand));
	}

	private Block at(int x, int y, int z) {
		return this.world.getBlockAt(X + x, Y + y, Z + z);
	}

	private void finish() {
		this.results.forEach(getLogger()::info);
		try {
			Files.write(Path.of("protection-test-result.txt"), this.results);
		} catch (java.io.IOException failure) {
			getLogger().severe("Could not write the test result: " + failure);
		}
		// The checks take seconds in one tick. Stopping right away would look like a hang to Paper's watchdog.
		Bukkit.getScheduler().runTaskLater(this, Bukkit::shutdown, 20L);
	}
}
