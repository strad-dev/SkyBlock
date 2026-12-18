package pvp;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * PvP stats, in memory. Flushed to shared {@code pvp-stats.json} on a timer (per-hit updates would thrash
 * disk) and at once on kills, deaths, duel results. pvp server is the only writer; others read it directly.
 */
public class PvpStats {
	/** Scoreboard tag for players that never get an entry (the network's duel bots). Their opponent's side still counts. */
	public static final String EXEMPT_TAG = "stats_exempt";
	public static final String ALIAS_TAG = "stats_as:";

	private final Path file;
	private final boolean enabled;
	private Data data;
	private boolean dirty;

	public PvpStats(PvpConfig cfg) {
		this.enabled = cfg.statsEnabled();
		this.file = cfg.statsFile();
		this.data = PvpJson.load(file, Data.class, null);
		if (data == null || data.players == null) {
			data = new Data();
			data.players = new LinkedHashMap<>();
		}
	}

	public void start(JavaPlugin plugin) {
		Bukkit.getScheduler().runTaskTimer(plugin, this::flush, 100L, 100L);
	}

	public void flush() {
		if (enabled && dirty) {
			PvpJson.save(file, data);
			dirty = false;
		}
	}

	public boolean enabled() {
		return enabled;
	}

	private static boolean exempt(Player p) {
		return p.getScoreboardTags().contains(EXEMPT_TAG);
	}

	private Entry entry(Player p) {
		for (String tag : p.getScoreboardTags()) {
			if (!tag.startsWith(ALIAS_TAG)) continue;
			String[] parts = tag.substring(ALIAS_TAG.length()).split(":", 2);
			try {
				return entry(UUID.fromString(parts[0]), parts.length > 1 ? parts[1] : null);
			} catch (IllegalArgumentException ignored) {
			}
		}
		return entry(p.getUniqueId(), p.getName());
	}

	private Entry entry(UUID id, String name) {
		Entry e = data.players.computeIfAbsent(id.toString(), k -> new Entry());
		if (name != null) e.name = name;
		return e;
	}

	// ===== FFA =====
	public void recordKill(Player killer, Player victim) {
		if (!enabled || exempt(killer) && exempt(victim)) return;
		if (!exempt(killer)) {
			Entry k = entry(killer);
			k.kills++;
			k.killStreak++;
			k.bestKillStreak = Math.max(k.bestKillStreak, k.killStreak);
		}
		if (!exempt(victim)) {
			Entry v = entry(victim);
			v.deaths++;
			v.killStreak = 0;
		}
		dirty = true;
		flush();
	}

	public void recordDeath(Player victim) {
		if (!enabled || exempt(victim)) return;
		Entry v = entry(victim);
		v.deaths++;
		v.killStreak = 0;
		dirty = true;
		flush();
	}

	// ===== 1v1 =====
	public void recordDuel(Player winner, Player loser) {
		if (!enabled || exempt(winner) && exempt(loser)) return;
		if (!exempt(winner)) {
			Entry w = entry(winner);
			w.wins++;
			w.matches++;
			w.winStreak++;
			w.bestWinStreak = Math.max(w.bestWinStreak, w.winStreak);
			w.kills++;   // 1v1 counts toward overall kills/deaths
		}
		if (!exempt(loser)) {
			Entry l = entry(loser);
			l.losses++;
			l.matches++;
			l.winStreak = 0;
			l.deaths++;
		}
		dirty = true;
		flush();
	}

	// ===== combat (frequent, flushed on the timer) =====
	public void addDamage(Player dealer, Player taker, double amount) {
		if (!enabled || exempt(dealer) && exempt(taker)) return;
		if (!exempt(dealer)) entry(dealer).damageDealt += amount;
		if (!exempt(taker)) entry(taker).damageTaken += amount;
		dirty = true;
	}

	public void addHit(Player dealer, boolean arrow) {
		if (!enabled || exempt(dealer)) return;
		Entry e = entry(dealer);
		e.hitsLanded++;
		if (arrow) e.arrowsLanded++;
		dirty = true;
	}

	public void reportCombo(Player p, int combo) {
		if (!enabled || exempt(p)) return;
		Entry e = entry(p);
		if (combo > e.longestCombo) {
			e.longestCombo = combo;
			dirty = true;
		}
	}

	/** Swing/shot, landed or not: accuracy denominator. */
	public void addHitAttempt(Player p) {
		if (!enabled || exempt(p)) return;
		entry(p).hitAttempts++;
		dirty = true;
	}

	/** Flag a landed hit as crit and/or into i-frames. */
	public void addHitFlags(Player p, boolean critical, boolean iframe) {
		if (!enabled || exempt(p)) return;
		Entry e = entry(p);
		if (critical) e.criticalHits++;
		if (iframe) e.iframeHits++;
		dirty = true;
	}

	public void addIntelligenceUsed(Player p, int amount) {
		if (!enabled || amount <= 0 || exempt(p)) return;
		entry(p).intelligenceUsed += amount;
		dirty = true;
	}

	public void addHealed(Player p, int amount) {
		if (!enabled || amount <= 0 || exempt(p)) return;
		entry(p).hpHealed += amount;
		dirty = true;
	}

	public void addFoodEaten(Player p) {
		if (!enabled || exempt(p)) return;
		entry(p).foodEaten++;
		dirty = true;
	}

	// ===== on-disk shapes (also read by StatsCommand) =====
	public static class Data {
		public Map<String, Entry> players = new LinkedHashMap<>();
	}

	public static class Entry {
		public String name = "";
		// FFA
		public int kills, deaths, killStreak, bestKillStreak;
		// 1v1
		public int wins, losses, matches, winStreak, bestWinStreak;
		// combat
		public double damageDealt, damageTaken;
		public int hitsLanded, arrowsLanded, longestCombo;
		public int hitAttempts, criticalHits, iframeHits;
		public int intelligenceUsed, hpHealed, foodEaten;

		public double kd() {
			return deaths == 0 ? kills : (double) kills / deaths;
		}

		public double wl() {
			return losses == 0 ? wins : (double) wins / losses;
		}
	}
}
