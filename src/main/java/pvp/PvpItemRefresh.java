package pvp;

import listeners.ItemReloader;
import misc.Utils;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Keeps a SAVED loadout ({@link PvpLoadouts}) in step with current item definitions; saved items are frozen
 * copies, and only the palette is rebuilt ({@link PvpLoadoutMenu#palette()}) every open.
 *
 * Same job as the network's {@code pvp.PvpItemRefresh}, but with the real items: a SkyBlock item goes through
 * {@link ItemReloader#refreshItem}, which keeps stack size (and glint items free of real enchants). Enchants are
 * the template's exactly (the editor can't enchant), so a kit enchant removed is removed from saved copies too.
 * Plain vanilla entries match a template by material. An item that resolves to nothing is LEFT AS IS, never deleted.
 */
public final class PvpItemRefresh {
	private PvpItemRefresh() {}

	/** Up-to-date 41-slot array (null if none saved) plus how many slots changed. */
	public record Result(ItemStack[] arr, int updated) {}

	/** Load, refresh every item, re-save if anything changed. */
	public static Result refreshSaved(PvpLoadouts loadouts, UUID uuid) {
		ItemStack[] arr = loadouts == null ? null : loadouts.get(uuid);
		if (arr == null) return new Result(null, 0);
		int updated = refreshAll(arr);
		if (updated > 0) loadouts.set(uuid, arr);
		return new Result(arr, updated);
	}

	/** Refresh a 41-slot array in place; returns slots changed. */
	public static int refreshAll(ItemStack[] arr) {
		if (arr == null) return 0;
		Map<String, ItemStack> templates = templates();
		int changed = 0;
		for (int i = 0; i < arr.length; i++) {
			ItemStack fresh = refresh(arr[i], templates);
			if (fresh != null) {
				arr[i] = fresh;
				changed++;
			}
		}
		return changed;
	}

	/** Current version of a saved item, or null if already current or it resolves to nothing. */
	public static ItemStack refresh(ItemStack saved, Map<String, ItemStack> templates) {
		if (saved == null || saved.getType().isAir()) return null;
		ItemStack tmpl = templates.get(key(saved));
		ItemStack base = saved.clone();
		if (tmpl != null) {
			for (Enchantment e : saved.getEnchantments().keySet()) base.removeEnchantment(e);
			base.addUnsafeEnchantments(tmpl.getEnchantments());
		}
		ItemStack fresh = ItemReloader.toFragged(base, null);
		if (fresh == null) fresh = ItemReloader.refreshItem(base); // custom item: rebuilt from its getItem()
		if (fresh == null) {
			if (tmpl == null) return null;                 // vanilla: palette's current version
			fresh = tmpl.clone();
			fresh.setAmount(saved.getAmount());
		}
		ItemReloader.modifyVanillaArmor(fresh); // no-op for skyblock/ items; same fixup as login
		items.VanillaGear.dress(fresh);         // after the enchants: Sharpness/Smite are on its lore
		// isSimilar skips amount, copied above, so this is a full compare.
		return saved.isSimilar(fresh) ? null : fresh;
	}

	/** Current version of every loadout item by {@link #key}: palette first, default kit fills the rest. */
	private static Map<String, ItemStack> templates() {
		Map<String, ItemStack> out = new HashMap<>();
		for (ItemStack it : PvpLoadoutMenu.palette()) put(out, it);
		for (ItemStack it : DuelKit.defaultLoadout()) put(out, it);
		return out;
	}

	private static void put(Map<String, ItemStack> out, ItemStack it) {
		String k = key(it);
		if (k != null) out.putIfAbsent(k, it);
	}

	/** Template key: custom-item ID (first lore line, fragged counted as its base), else material. Null for an empty slot. */
	public static String key(ItemStack it) {
		if (it == null || it.getType().isAir()) return null;
		String id = Utils.firstLorePlain(it).trim();
		return id.startsWith("skyblock/") ? items.Fragged.base(id) : "material:" + it.getType().name();
	}
}
