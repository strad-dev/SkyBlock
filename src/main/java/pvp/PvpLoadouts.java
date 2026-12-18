package pvp;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.*;

/**
 * One PvP loadout per player at {@code pvp.duel.loadouts-file}: default {@code plugins/SkyBlock/pvp-loadouts.json}
 * (per-server), or shared {@code ~/data/pvp-loadouts.json} on the network so it follows the player.
 *
 * Reads are cached until the file's modified time or size changes, so an edit from another server's
 * {@code /pvploadout} still shows at the next duel. Writes are read-modify-write (fresh load, change one player,
 * atomic save).
 *
 * 41 slots: [0..35] main, [36] helmet, [37] chestplate, [38] leggings, [39] boots, [40] off-hand.
 */
public final class PvpLoadouts {
	public static final int SLOTS = 41;

	private final Path file;

	public PvpLoadouts(Path file) {
		this.file = file;
	}

	private Data cached;
	private FileTime cachedTime;
	private long cachedSize = -1;

	private Data load() {
		Data d = PvpJson.load(file, Data.class, new Data());
		if (d.players == null) d.players = new HashMap<>();
		return d;
	}

	private Data cached() {
		FileTime time = null;
		long size = -1;
		try {
			if (file != null && Files.exists(file)) {
				time = Files.getLastModifiedTime(file);
				size = Files.size(file);
			}
		} catch (IOException ignored) {
		}
		if (cached == null || !Objects.equals(time, cachedTime) || size != cachedSize) {
			cached = load();
			cachedTime = time;
			cachedSize = size;
		}
		return cached;
	}

	public boolean has(UUID uuid) {
		return cached().players.containsKey(uuid.toString());
	}

	/** Saved 41-slot loadout, or null if none. */
	public ItemStack[] get(UUID uuid) {
		List<String> ser = cached().players.get(uuid.toString());
		return ser == null ? null : fromSer(ser);
	}

	public void set(UUID uuid, ItemStack[] arr) {
		Data data = load();
		data.players.put(uuid.toString(), toSer(arr));
		PvpJson.save(file, data);
		cached = null;
	}

	public void clear(UUID uuid) {
		Data data = load();
		if (data.players.remove(uuid.toString()) != null) PvpJson.save(file, data);
		cached = null;
	}

	// ===== array <-> json =====
	private static List<String> toSer(ItemStack[] arr) {
		List<String> out = new ArrayList<>(SLOTS);
		for (int i = 0; i < SLOTS; i++) out.add(PvpItemSerial.toB64(arr != null && i < arr.length ? arr[i] : null));
		return out;
	}

	private static ItemStack[] fromSer(List<String> ser) {
		ItemStack[] arr = new ItemStack[SLOTS];
		if (ser != null) for (int i = 0; i < SLOTS && i < ser.size(); i++) arr[i] = PvpItemSerial.fromB64(ser.get(i));
		return arr;
	}

	/** Replace their inventory with a 41-slot loadout. At duel start. */
	public static void apply(Player p, ItemStack[] arr) {
		PlayerInventory inv = p.getInventory();
		for (int i = 0; i < 36; i++) inv.setItem(i, arr[i]);
		inv.setHelmet(arr[36]);
		inv.setChestplate(arr[37]);
		inv.setLeggings(arr[38]);
		inv.setBoots(arr[39]);
		inv.setItemInOffHand(arr[40] == null ? new ItemStack(Material.AIR) : arr[40]);
		p.updateInventory();
	}

	/** On disk: uuid -> 41 base64 slots (null = empty). */
	public static class Data {
		public Map<String, List<String>> players = new HashMap<>();
	}
}
