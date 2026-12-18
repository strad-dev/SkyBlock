package manhunt;

import items.misc.ManhuntCompass;
import items.weapons.ManhuntHyperion;
import items.weapons.Scylla;
import misc.Plugin;
import misc.Utils;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameRules;
import org.bukkit.OfflinePlayer;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByBlockEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Score;
import pvp.PvpJson;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;

/**
 * Manhunt: a few Speedrunners beat the game while everyone else hunts them. Off unless {@code manhunt.enabled: true}.
 * Teams, match flag and ceilings persist in {@code manhunt.json}, so a disconnect or restart mid-match keeps
 * a player's side and rung.
 */
public final class Manhunt {
	private Manhunt() {}

	private static boolean enabled;
	private static boolean shadowWarp = true;
	private static boolean limitT6 = true;
	private static boolean manaSteal = true;
	private static int hunterRespawnMana = 25;
	private static boolean runnerRevive = true;
	private static boolean started;

	/** In add order. Order is load-bearing: a compass stores an index into this list. */
	private static final List<UUID> SPEEDRUNNERS = new ArrayList<>();

	/** Last seen name per Speedrunner, for the teams list and compass lore while they're offline. */
	private static final Map<UUID, String> NAMES = new LinkedHashMap<>();

	/**
	 * Highest Hyperion rung each player has held this match; sets their intelligence cap and regen. Only goes
	 * up, even if the sword is lost, until death: a Hunter drops to the rung below the sword they died with, a
	 * Speedrunner to the Stick. Never refunds mana.
	 */
	private static final Map<UUID, Integer> CEILINGS = new HashMap<>();

	/** Kitted this match. Without it, stashing a Hyperion and relogging printed a new kit every time. */
	private static final Set<UUID> KITTED = new HashSet<>();

	/** Each world's {@code locatorBar} at match start, keyed on world name so it survives a restart. */
	private static final Map<String, Boolean> LOCATOR_BARS = new LinkedHashMap<>();

	/** Capped T6 books spawned in chests this match, by enchantment key. */
	private static final Map<String, Integer> BOOKS = new LinkedHashMap<>();

	/** Speedrunners who died with a teammate alive: spectators until a Saving Grace revives them. */
	private static final Set<UUID> GHOSTS = new LinkedHashSet<>();

	/** Ghosts offline when start/reset freed the rest; put back in survival on their next join. */
	private static final Set<UUID> FREED = new HashSet<>();

	/** Mana a Hunter gets back on respawn, noted at death. Not persisted. */
	private static final Map<UUID, Integer> RESPAWN_MANA = new HashMap<>();

	/** Rung above Netherite: a real Hyperion, which has no {@link ManhuntTier}. */
	public static final int FULL_RUNG = ManhuntTier.values().length;

	/** Null until {@link #load}, so always null while Manhunt is off. */
	private static Path file;

	public static void setEnabled(boolean on) {
		enabled = on;
	}

	/**
	 * Loads state from disk; saved again on every change. Run once from {@link ManhuntModule#enable} before
	 * anyone joins. Roster is keyed on UUID, so a rejoin needs no extra hook.
	 */
	static void load(JavaPlugin plugin) {
		file = plugin.getDataFolder().toPath().resolve("manhunt.json");
		State state = PvpJson.load(file, State.class, null);
		if(state == null) return;

		started = state.started;
		SPEEDRUNNERS.clear();
		NAMES.clear();
		CEILINGS.clear();
		KITTED.clear();
		// List, walked in order: a compass stores an index into it.
		if(state.speedrunners != null) {
			for(String id : state.speedrunners) {
				UUID uuid = parse(id);
				if(uuid != null && !SPEEDRUNNERS.contains(uuid)) SPEEDRUNNERS.add(uuid);
			}
		}
		if(state.names != null) {
			for(Map.Entry<String, String> entry : state.names.entrySet()) {
				UUID uuid = parse(entry.getKey());
				if(uuid != null) NAMES.put(uuid, entry.getValue());
			}
		}
		if(state.ceilings != null) {
			for(Map.Entry<String, Integer> entry : state.ceilings.entrySet()) {
				UUID uuid = parse(entry.getKey());
				if(uuid != null) CEILINGS.put(uuid, entry.getValue());
			}
		}
		if(state.kitted != null) {
			for(String id : state.kitted) {
				UUID uuid = parse(id);
				if(uuid != null) KITTED.add(uuid);
			}
		}
		LOCATOR_BARS.clear();
		if(state.locatorBars != null) LOCATOR_BARS.putAll(state.locatorBars);
		BOOKS.clear();
		if(state.books != null) BOOKS.putAll(state.books);
		GHOSTS.clear();
		if(state.ghosts != null) {
			for(String id : state.ghosts) {
				UUID uuid = parse(id);
				if(uuid != null) GHOSTS.add(uuid);
			}
		}
		FREED.clear();
		if(state.freed != null) {
			for(String id : state.freed) {
				UUID uuid = parse(id);
				if(uuid != null) FREED.add(uuid);
			}
		}
		// Gamerule is already on in level.dat, but this covers a world that wasn't loaded at match start.
		// save() so a second restart can restore that new world too.
		if(started) {
			showLocatorBar();
			save();
		}
	}

	/** Called on every change. All rare (a ceiling moves on upgrade or death), so no batching. */
	private static void save() {
		if(file == null) return;
		State state = new State();
		state.started = started;
		state.speedrunners = new ArrayList<>();
		for(UUID uuid : SPEEDRUNNERS) {
			state.speedrunners.add(uuid.toString());
		}
		state.names = new LinkedHashMap<>();
		for(Map.Entry<UUID, String> entry : NAMES.entrySet()) {
			state.names.put(entry.getKey().toString(), entry.getValue());
		}
		state.ceilings = new LinkedHashMap<>();
		for(Map.Entry<UUID, Integer> entry : CEILINGS.entrySet()) {
			state.ceilings.put(entry.getKey().toString(), entry.getValue());
		}
		state.kitted = new ArrayList<>();
		for(UUID uuid : KITTED) {
			state.kitted.add(uuid.toString());
		}
		state.locatorBars = new LinkedHashMap<>(LOCATOR_BARS);
		state.books = new LinkedHashMap<>(BOOKS);
		state.ghosts = new ArrayList<>();
		for(UUID uuid : GHOSTS) {
			state.ghosts.add(uuid.toString());
		}
		state.freed = new ArrayList<>();
		for(UUID uuid : FREED) {
			state.freed.add(uuid.toString());
		}
		PvpJson.save(file, state);
	}

	@Nullable
	private static UUID parse(String id) {
		try {
			return UUID.fromString(id);
		} catch(IllegalArgumentException exception) {
			return null;
		}
	}

	/** File shape. Gson fills by name; anything missing stays null. */
	private static final class State {
		boolean started;
		List<String> speedrunners;
		Map<String, String> names;
		Map<String, Integer> ceilings;
		List<String> kitted;
		Map<String, Boolean> locatorBars;
		Map<String, Integer> books;
		List<String> ghosts;
		List<String> freed;
	}

	public static boolean enabled() {
		return enabled;
	}

	public static void setShadowWarp(boolean on) {
		shadowWarp = on;
	}

	/** Whether the Manhunt Hyperion teleports. The full Hyperion always does. */
	public static boolean shadowWarp() {
		return shadowWarp;
	}

	public static void setLimitT6(boolean on) {
		limitT6 = on;
	}

	/** {@code limit-t6} only bites during a match. */
	public static boolean limitsT6() {
		return active() && limitT6;
	}

	/**
	 * Tests AND claims a chest book. Protection V: one per player; Sharpness VI and Power VI: one per two, rounded
	 * up; everything else uncapped. Players = everyone kitted this match plus every Speedrunner.
	 */
	public static boolean claimBook(Enchantment enchant) {
		if(!limitsT6()) return true;
		Set<UUID> players = new HashSet<>(KITTED);
		players.addAll(SPEEDRUNNERS);
		int cap;
		if(enchant.equals(Enchantment.PROTECTION)) cap = players.size();
		else if(enchant.equals(Enchantment.SHARPNESS) || enchant.equals(Enchantment.POWER)) cap = (players.size() + 1) / 2;
		else return true;
		String key = enchant.getKey().getKey();
		int spawned = BOOKS.getOrDefault(key, 0);
		if(spawned >= cap) return false;
		BOOKS.put(key, spawned + 1);
		save();
		return true;
	}

	public static void setManaSteal(boolean on) {
		manaSteal = on;
	}

	public static void setHunterRespawnMana(int mana) {
		hunterRespawnMana = mana;
	}

	public static void setRunnerRevive(boolean on) {
		runnerRevive = on;
	}

	/** Config only: whether the Saving Grace recipe exists. Ghosts and crafting also need a match. */
	public static boolean runnerRevive() {
		return enabled && runnerRevive;
	}

	public static boolean started() {
		return started;
	}

	/**
	 * Not the same as {@link #enabled()}: enabled gives the command, items and recipes, but the mana rules only
	 * apply between {@code /manhunt start} and {@code reset}. Outside a match it's the standard 80 ticks and 2500.
	 */
	public static boolean active() {
		return enabled && started;
	}

	// ---- teams ----------------------------------------------------------------------------------------

	public static List<UUID> speedrunners() {
		return List.copyOf(SPEEDRUNNERS);
	}

	public static boolean isSpeedrunner(Player p) {
		return SPEEDRUNNERS.contains(p.getUniqueId());
	}

	/** Hunters are everyone not a Speedrunner, so this also works for a late joiner never assigned a team. */
	public static boolean opposingTeams(Player a, Player b) {
		return isSpeedrunner(a) != isSpeedrunner(b);
	}

	public static List<Player> onlineHunters() {
		List<Player> out = new ArrayList<>();
		for(Player p : Bukkit.getOnlinePlayers()) {
			if(!isSpeedrunner(p)) out.add(p);
		}
		return out;
	}

	public static List<Player> onlineSpeedrunners() {
		List<Player> out = new ArrayList<>();
		for(UUID uuid : SPEEDRUNNERS) {
			Player p = Bukkit.getPlayer(uuid);
			if(p != null) out.add(p);
		}
		return out;
	}

	/** Wraps rather than rejects: removing a Speedrunner shortens the list under compasses pointed past them. */
	private static int index(int i) {
		return SPEEDRUNNERS.isEmpty() ? -1 : Math.floorMod(i, SPEEDRUNNERS.size());
	}

	/** Null if offline. */
	@Nullable
	public static Player speedrunnerAt(int i) {
		int at = index(i);
		return at < 0 ? null : Bukkit.getPlayer(SPEEDRUNNERS.get(at));
	}

	public static int nextTrackableSpeedrunner(int from) {
		boolean onlyOne = onlineSpeedrunners().size() == 1;
		int n = SPEEDRUNNERS.size();
		for(int i = 0; i < n; i++) {
			int at = Math.floorMod(from + i, n);
			Player p = Bukkit.getPlayer(SPEEDRUNNERS.get(at));
			if(p != null && (onlyOne || aliveSpeedrunner(p))) return at;
		}
		return -1;
	}

	/** Online or not, for lore and chat. */
	public static String speedrunnerName(int i) {
		int at = index(i);
		return at < 0 ? "nobody" : NAMES.getOrDefault(SPEEDRUNNERS.get(at), "unknown");
	}

	/** Mid-match they lose their compasses. False if already a Speedrunner. */
	public static boolean addSpeedrunner(OfflinePlayer target) {
		if(SPEEDRUNNERS.contains(target.getUniqueId())) return false;
		SPEEDRUNNERS.add(target.getUniqueId());
		if(target.getName() != null) NAMES.put(target.getUniqueId(), target.getName());

		Player online = target.getPlayer();
		if(started && online != null) {
			removeManhuntItems(online, false, true);
		}
		ManhuntLocatorBar.refresh();
		save();
		return true;
	}

	/** Back to Hunter, with a compass mid-match. False if not a Speedrunner. */
	public static boolean removeSpeedrunner(OfflinePlayer target) {
		if(!SPEEDRUNNERS.remove(target.getUniqueId())) return false;
		NAMES.remove(target.getUniqueId());

		Player online = target.getPlayer();
		if(GHOSTS.remove(target.getUniqueId())) {
			if(online != null) {
				ManhuntGhosts.unghost(online);
				equip(online);
			} else {
				FREED.add(target.getUniqueId());
			}
		}
		if(started && online != null && !hasCompass(online)) {
			give(online, ManhuntCompass.getItem());
		}
		ManhuntLocatorBar.refresh();
		save();
		return true;
	}

	/** Refreshes the name on join; the roster outlives restarts, so the stored one can be stale. */
	/** Ghost freed by start/reset or a team change while offline. */
	public static void freeOnJoin(Player p) {
		if(!FREED.remove(p.getUniqueId())) return;
		ManhuntGhosts.unghost(p);
		save();
	}

	public static void noteName(Player p) {
		if(!isSpeedrunner(p)) return;
		String previous = NAMES.put(p.getUniqueId(), p.getName());
		if(!p.getName().equals(previous)) save();
	}

	// ---- match ----------------------------------------------------------------------------------------

	/**
	 * Everyone gets a Stick Hyperion, Hunters a compass, and every ceiling resets, so a match opens on 200
	 * ticks and 250. Mana is zeroed (banked regen ticks too), not left to passiveIntel's clamp, which would let
	 * anyone on 2500 start with 250. Locator bar goes on everywhere, teammates only ({@link #reset} restores it). Loaded
	 * piglin brutes become piglins, permanently: see {@link ManhuntPiglins#demote}.
	 */
	public static void start() {
		started = true;
		CEILINGS.clear();
		KITTED.clear();
		BOOKS.clear();
		LAST_IMPLOSION.clear();
		STICK_HITS.clear();
		RESPAWN_MANA.clear();
		freeGhosts();
		showLocatorBar();
		ManhuntLocatorBar.refresh();
		ManhuntPiglins.demoteLoaded();
		for(Player p : Bukkit.getOnlinePlayers()) {
			ManhuntGhosts.clearStrayBlind(p);
			Plugin.zeroIntelligence(p);
			equip(p);
		}
		save();
	}

	/**
	 * Takes back every Manhunt Hyperion and compass; teams stay, so a rematch is one command. Ceilings clear,
	 * but with {@link #active} false everyone plays on 80 ticks and 2500 anyway. Locator bars go back to what
	 * they were.
	 */
	public static void reset() {
		started = false;
		CEILINGS.clear();
		KITTED.clear();
		BOOKS.clear();
		LAST_IMPLOSION.clear();
		STICK_HITS.clear();
		RESPAWN_MANA.clear();
		freeGhosts();
		restoreLocatorBar();
		ManhuntLocatorBar.refresh();
		ManhuntHints.clear();
		for(Player p : Bukkit.getOnlinePlayers()) {
			removeManhuntItems(p, true, true);
		}
		save();
	}

	/** Back to survival; an offline ghost on their next join. A pending revival then sees no ghost and refunds. */
	private static void freeGhosts() {
		for(UUID uuid : GHOSTS) {
			Player p = Bukkit.getPlayer(uuid);
			if(p != null) ManhuntGhosts.unghost(p);
			else FREED.add(uuid);
		}
		GHOSTS.clear();
	}

	/**
	 * Loaded worlds only; Paper keeps all three dimensions up, but a world loaded mid-match is missed.
	 * {@code putIfAbsent} so a second {@code start} doesn't record our own on as the original.
	 */
	private static void showLocatorBar() {
		for(World world : Bukkit.getWorlds()) {
			LOCATOR_BARS.putIfAbsent(world.getName(), Boolean.TRUE.equals(world.getGameRuleValue(GameRules.LOCATOR_BAR)));
			world.setGameRule(GameRules.LOCATOR_BAR, true);
		}
	}

	/** Skips unloaded worlds: their level.dat hasn't been touched since the match started. */
	private static void restoreLocatorBar() {
		for(Map.Entry<String, Boolean> entry : LOCATOR_BARS.entrySet()) {
			World world = Bukkit.getWorld(entry.getKey());
			if(world != null) world.setGameRule(GameRules.LOCATOR_BAR, entry.getValue());
		}
		LOCATOR_BARS.clear();
	}

	/** Gives the team kit, skipping anything already held. Run on start, respawn and late join. */
	public static void equip(Player p) {
		if(!started) return;
		KITTED.add(p.getUniqueId());
		// A real Hyperion doesn't count: it's the ladder's reward, not a rung. Gating on bestRungIn left anyone
		// carrying one with no Manhunt Hyperion. It still sets their ceiling via observe().
		if(!hasManhuntHyperion(p)) {
			give(p, ManhuntHyperion.getItem(ManhuntTier.BASE));
		}
		if(!isSpeedrunner(p) && !hasCompass(p)) {
			give(p, ManhuntCompass.getItem());
		}
		save();
	}

	/**
	 * Once per match: a late joiner gets a kit, a rejoin gets nothing. Losing a Hyperion is meant to cost, and
	 * rejoining used to hand out another. Respawn still calls {@link #equip} directly.
	 */
	public static void equipOnJoin(Player p) {
		if(!started || KITTED.contains(p.getUniqueId())) return;
		equip(p);
	}

	public static void arrangeKit(Player p) {
		if(!started) return;
		PlayerInventory inventory = p.getInventory();
		moveTo(inventory, 0, item -> ManhuntTier.of(item) != null);
		moveTo(inventory, 1, Manhunt::isCompass);
	}

	private static void moveTo(PlayerInventory inventory, int target, Predicate<ItemStack> wanted) {
		if(wanted.test(inventory.getItem(target))) return;
		for(int i = 0; i < 36; i++) {
			if(i == target) continue;
			ItemStack item = inventory.getItem(i);
			if(item != null && wanted.test(item)) {
				inventory.setItem(i, inventory.getItem(target));
				inventory.setItem(target, item);
				return;
			}
		}
	}

	private static void give(Player p, ItemStack item) {
		Map<Integer, ItemStack> left = p.getInventory().addItem(item);
		for(ItemStack over : left.values()) {
			p.getWorld().dropItemNaturally(p.getLocation(), over);
		}
	}

	/** Includes the cursor. */
	public static void removeManhuntItems(Player p, boolean hyperions, boolean compasses) {
		Inventory inventory = p.getInventory();
		for(int i = 0; i < inventory.getSize(); i++) {
			ItemStack item = inventory.getItem(i);
			if(item == null) continue;
			if((hyperions && ManhuntTier.of(item) != null) || (compasses && isCompass(item))) {
				inventory.setItem(i, null);
			}
		}
		ItemStack cursor = p.getItemOnCursor();
		if((hyperions && ManhuntTier.of(cursor) != null) || (compasses && isCompass(cursor))) {
			p.setItemOnCursor(null);
		}
	}

	/** A full Hyperion doesn't count. */
	private static boolean hasManhuntHyperion(Player p) {
		for(ItemStack item : p.getInventory().getContents()) {
			if(ManhuntTier.of(item) != null) return true;
		}
		return false;
	}

	private static boolean hasCompass(Player p) {
		for(ItemStack item : p.getInventory().getContents()) {
			if(isCompass(item)) return true;
		}
		return false;
	}

	public static boolean isCompass(@Nullable ItemStack item) {
		return ManhuntCompass.ID.equals(Utils.firstLorePlain(item));
	}

	// ---- implosion ------------------------------------------------------------------------------------

	/**
	 * Implosion immunity after one lands. The implosion has no real cooldown, so four Hyperions deleted anyone
	 * instantly. Shared across all attackers, so piling on stops paying.
	 */
	public static final long IMPLOSION_IMMUNITY_TICKS = 20;

	/** Tick of each player's last implosion. Not persisted. */
	private static final Map<UUID, Long> LAST_IMPLOSION = new HashMap<>();

	/**
	 * Tests AND claims the window, so call once per target per implosion. Players only, either team; mobs are
	 * exempt. Claimed on the attempt, so a blow soaked to 0 still spends it.
	 */
	public static boolean claimImplosion(LivingEntity target) {
		if(!(target instanceof Player victim)) return true;
		long now = Bukkit.getCurrentTick();
		Long last = LAST_IMPLOSION.get(victim.getUniqueId());
		if(last != null && now - last < IMPLOSION_IMMUNITY_TICKS) return false;
		LAST_IMPLOSION.put(victim.getUniqueId(), now);
		return true;
	}

	// ---- stick hits -----------------------------------------------------------------------------------

	/** Landed hits on Speedrunners per Hunter still on the Stick. Not persisted. */
	private static final Map<UUID, Integer> STICK_HITS = new HashMap<>();

	/**
	 * Whether this melee hit pays its +1 mana. A Hunter on the Stick is paid every N hits, N = online Hunters, so a
	 * pack of Sticks can't out-regen the Speedrunner it swarms. Counts, so call once per landed hit.
	 */
	public static boolean claimMeleeIntel(Player p) {
		if(!active() || isSpeedrunner(p) || rung(p) > ManhuntTier.BASE.ordinal()) return true;
		int hits = STICK_HITS.merge(p.getUniqueId(), 1, Integer::sum);
		if(hits < onlineHunters().size()) return false;
		STICK_HITS.remove(p.getUniqueId());
		return true;
	}

	// ---- beds -----------------------------------------------------------------------------------------

	public static final double BED_MAX_DAMAGE = 40;
	private static final double VANILLA_BED_MAX_DAMAGE = 71;

	public static double bedDamage(EntityDamageByBlockEvent e, double damage) {
		if(!active() || !(e.getEntity() instanceof Player p)) return damage;
		BlockState bed = e.getDamagerBlockState();
		if(bed == null || !Tag.BEDS.isTagged(bed.getType())) return damage;
		return switch(p.getWorld().getDifficulty()) {
			case EASY -> normalBedDamage(damage < 2 ? damage : (damage - 1) * 2) / 2;
			case HARD -> normalBedDamage(damage / 1.5) * 1.5;
			default -> normalBedDamage(damage);
		};
	}

	private static double normalBedDamage(double vanilla) {
		return vanilla * BED_MAX_DAMAGE / VANILLA_BED_MAX_DAMAGE;
	}

	// ---- ghosts ---------------------------------------------------------------------------------------

	public static boolean isGhost(Player p) {
		return GHOSTS.contains(p.getUniqueId());
	}

	public static List<UUID> ghosts() {
		return List.copyOf(GHOSTS);
	}

	static void addGhost(Player p) {
		if(GHOSTS.add(p.getUniqueId())) save();
	}

	static void removeGhost(Player p) {
		if(GHOSTS.remove(p.getUniqueId())) save();
	}

	/** Online, not a ghost, not on the death screen. */
	public static boolean aliveSpeedrunner(Player p) {
		return isSpeedrunner(p) && !isGhost(p) && !p.isDead();
	}

	// ---- mana steal / respawn mana --------------------------------------------------------------------

	public static final double MANA_STEAL_SHARE = 0.10;
	public static final int MANA_STEAL_CAP = 20;

	/** A Speedrunner killing a Hunter takes a share of the Hunter's mana. Before {@link #onDeath} zeroes it. */
	public static void stealMana(Player victim, @Nullable Player killer) {
		if(!active() || !manaSteal || killer == null || !isSpeedrunner(killer) || isSpeedrunner(victim)) return;
		try {
			Score from = Plugin.getIntelligence(victim);
			int stolen = Math.min(MANA_STEAL_CAP, (int) (from.getScore() * MANA_STEAL_SHARE));
			if(stolen <= 0) return;
			from.setScore(from.getScore() - stolen);
			Score to = Plugin.getIntelligence(killer);
			to.setScore(Math.min(Plugin.maxIntelligence(killer), to.getScore() + stolen));
			killer.sendMessage(Utils.msg("<green>You stole " + stolen + " Intelligence from <name>!",
					Placeholder.unparsed("name", victim.getName())));
		} catch(Exception exception) {
			// the objective is gone; passiveIntel already broadcasts about that
		}
	}

	/** Notes what a dying Hunter gets back, capped by {@code hunter-respawn-mana}. After {@link #stealMana}. */
	public static void noteRespawnMana(Player p) {
		if(!active() || hunterRespawnMana <= 0 || isSpeedrunner(p)) return;
		try {
			RESPAWN_MANA.put(p.getUniqueId(), Math.min(hunterRespawnMana, Plugin.getIntelligence(p).getScore()));
		} catch(Exception exception) {
			// the objective is gone; passiveIntel already broadcasts about that
		}
	}

	/** After respawn; clamped to the rung they kept. */
	public static void giveRespawnMana(Player p) {
		Integer mana = RESPAWN_MANA.remove(p.getUniqueId());
		if(mana == null || mana <= 0 || !active()) return;
		try {
			Plugin.getIntelligence(p).setScore(Math.min(mana, Plugin.maxIntelligence(p)));
		} catch(Exception exception) {
			// the objective is gone; passiveIntel already broadcasts about that
		}
	}

	// ---- intelligence ---------------------------------------------------------------------------------

	/**
	 * Raises the ceiling to the best Hyperion carried. Runs every tick off the intelligence loop, which covers
	 * craft, pickup and chest without a hook each. Cheap: material is checked before lore.
	 */
	public static void observe(Player p) {
		if(!active()) return;
		// Death drop isn't always out of the inventory yet; a corpse would re-raise what onDeath just cleared.
		if(p.isDead()) return;
		int best = bestRungIn(p.getInventory());
		if(best > rung(p)) {
			CEILINGS.put(p.getUniqueId(), best);
			save();
		}
	}

	/**
	 * Ceiling drops to {@code kept} (the rung a Hunter keeps), or the Stick when null. Mana and banked regen
	 * ticks zeroed.
	 */
	public static void onDeath(Player p, @Nullable ManhuntTier kept) {
		if(!active()) return;
		if(kept == null) {
			if(CEILINGS.remove(p.getUniqueId()) != null) save();
		} else {
			CEILINGS.put(p.getUniqueId(), kept.ordinal());
			save();
		}
		Plugin.zeroIntelligence(p);
	}

	/** High-water mark, Stick at worst. */
	private static int rung(Player p) {
		return CEILINGS.getOrDefault(p.getUniqueId(), 0);
	}

	/** {@link #FULL_RUNG} for a real Hyperion, -1 for none. */
	private static int bestRungIn(Inventory inventory) {
		int best = -1;
		for(ItemStack item : inventory.getContents()) {
			best = Math.max(best, rungOf(item));
			if(best == FULL_RUNG) break;
		}
		return best;
	}

	/** Manhunt Hyperion's rung, {@link #FULL_RUNG} for a real Hyperion, -1 for anything else. */
	private static int rungOf(@Nullable ItemStack item) {
		if(item == null) return -1;
		if(item.getType() == ManhuntTier.NETHERITE.material() && Scylla.isScylla(item)) return FULL_RUNG;
		ManhuntTier tier = ManhuntTier.of(item);
		return tier == null ? -1 : tier.ordinal();
	}

	public static int maxIntelligence(Player p) {
		if(!active()) return ManhuntTier.FULL_MAX_INTELLIGENCE;
		int rung = rung(p);
		return rung >= FULL_RUNG ? ManhuntTier.FULL_MAX_INTELLIGENCE : ManhuntTier.values()[rung].maxIntelligence();
	}

	public static int ticksPerMana(Player p) {
		if(!active()) return ManhuntTier.FULL_TICKS_PER_MANA;
		int rung = rung(p);
		return rung >= FULL_RUNG ? ManhuntTier.FULL_TICKS_PER_MANA : ManhuntTier.values()[rung].ticksPerMana();
	}
}
