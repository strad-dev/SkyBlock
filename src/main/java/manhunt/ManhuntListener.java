package manhunt;

import items.weapons.ManhuntHyperion;
import misc.AddRecipes;
import misc.Plugin;
import misc.Utils;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Furnace;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.PiglinBrute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockCookEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PiglinBarterEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.Recipe;
import org.bukkit.persistence.PersistentDataType;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Event-driven Manhunt rules: kits, death reset, upgrade crafts, nether rules. Registered only when on. */
public class ManhuntListener implements Listener {
	private static final NamespacedKey DROPPED_BY = new NamespacedKey(Plugin.getInstance(), "manhunt_dropped_by");

	@EventHandler
	public void onPlayerJoin(PlayerJoinEvent e) {
		Player p = e.getPlayer();
		p.discoverRecipes(AddRecipes.manhuntRecipeKeys(Plugin.getInstance()));
		// Roster is on disk by UUID; this only refreshes the name.
		Manhunt.noteName(p);
		Manhunt.freeOnJoin(p);
		ManhuntGhosts.clearStrayBlind(p);
		Manhunt.equipOnJoin(p);
	}

	/**
	 * A Hunter keeps a copy of their best Hyperion one rung down and still drops the original; a Speedrunner drops
	 * everything and goes back to the Stick. Compasses are kept: a Hunter walking back to their body can't track
	 * anything, and a dropped compass is one a Speedrunner can pick up.
	 */
	@EventHandler(ignoreCancelled = true)
	public void onPlayerDeath(PlayerDeathEvent e) {
		Manhunt.stealMana(e.getEntity(), e.getEntity().getKiller());
		Manhunt.noteRespawnMana(e.getEntity());
		Manhunt.onDeath(e.getEntity(), demoteHyperion(e));
		keepCompasses(e);
		if(Manhunt.active()) e.getDrops().forEach(item -> tagDropper(item, e.getEntity()));
	}

	@EventHandler(ignoreCancelled = true)
	public void onDrop(PlayerDropItemEvent e) {
		if(Manhunt.active()) tagDropper(e.getItemDrop().getItemStack(), e.getPlayer());
	}

	private static void tagDropper(ItemStack item, Player p) {
		if(ManhuntTier.of(item) == null) return;
		item.editPersistentDataContainer(pdc -> pdc.set(DROPPED_BY, PersistentDataType.STRING, p.getUniqueId().toString()));
	}

	/**
	 * Keeps the rung below the Hunter's best Manhunt Hyperion, unenchanted; the original still drops, and only they
	 * get the upgrade back from it ({@link #onPickup}). A Stick is kept, not dropped. Null for a Speedrunner, or a
	 * Hunter who had none (respawn hands out a Stick).
	 */
	@Nullable
	private static ManhuntTier demoteHyperion(PlayerDeathEvent e) {
		Player p = e.getEntity();
		if(!Manhunt.active() || Manhunt.isSpeedrunner(p)) return null;
		ItemStack best = null;
		ManhuntTier bestTier = null;
		for(ItemStack item : e.getDrops()) {
			ManhuntTier tier = ManhuntTier.of(item);
			if(tier != null && (bestTier == null || tier.ordinal() > bestTier.ordinal())) {
				best = item;
				bestTier = tier;
			}
		}
		if(best == null) return null;
		if(bestTier == ManhuntTier.BASE) e.getDrops().remove(best);
		ManhuntTier kept = ManhuntTier.values()[Math.max(bestTier.ordinal() - 1, 0)];
		e.getItemsToKeep().add(ManhuntHyperion.getItem(kept, Map.of(), p));
		return kept;
	}

	/**
	 * Moves compasses from drops to getItemsToKeep (Paper's per-item keepInventory). Must leave the drops too,
	 * or it's kept AND dropped. Whole stack, so target and last fix survive. Default priority, after
	 * {@code PvpLoadoutMenu.onDeath}, which rebuilds the drop list at LOWEST.
	 */
	private static void keepCompasses(PlayerDeathEvent e) {
		Iterator<ItemStack> drops = e.getDrops().iterator();
		while(drops.hasNext()) {
			ItemStack item = drops.next();
			if(Manhunt.isCompass(item)) {
				drops.remove();
				e.getItemsToKeep().add(item);
			}
		}
	}

	/**
	 * Walking over a Manhunt Hyperion you dropped, above your best one, upgrades yours to it, keeping your enchants,
	 * and the drop is used up. The drop's enchants raise yours to their level or are added, replacing conflicting
	 * ones unless yours is Sharpness. Anything else, someone else's drop, or no Manhunt Hyperion to upgrade, is a
	 * normal pickup. Any pickup clears the dropper tag.
	 */
	@EventHandler(ignoreCancelled = true)
	public void onPickup(EntityPickupItemEvent e) {
		if(!Manhunt.active() || !(e.getEntity() instanceof Player p)) return;
		ItemStack stack = e.getItem().getItemStack();
		ManhuntTier dropped = ManhuntTier.of(stack);
		if(dropped == null) return;
		String dropper = stack.getPersistentDataContainer().get(DROPPED_BY, PersistentDataType.STRING);
		if(dropper != null) stack.editPersistentDataContainer(pdc -> pdc.remove(DROPPED_BY));
		if(!p.getUniqueId().toString().equals(dropper)) return;
		PlayerInventory inventory = p.getInventory();
		int slot = -1;
		ManhuntTier own = null;
		for(int i = 0; i < inventory.getSize(); i++) {
			ManhuntTier tier = ManhuntTier.of(inventory.getItem(i));
			if(tier != null && (own == null || tier.ordinal() > own.ordinal())) {
				own = tier;
				slot = i;
			}
		}
		if(own == null || dropped.ordinal() <= own.ordinal()) return;
		e.setCancelled(true);
		Map<Enchantment, Integer> enchants = new HashMap<>(inventory.getItem(slot).getEnchantments());
		e.getItem().getItemStack().getEnchantments().forEach((enchant, level) -> {
			if(enchants.containsKey(enchant)) {
				enchants.merge(enchant, level, Math::max);
				return;
			}
			List<Enchantment> conflicts = enchants.keySet().stream().filter(other -> Utils.enchantsConflict(enchant, other)).toList();
			if(conflicts.contains(Enchantment.SHARPNESS)) return;
			conflicts.forEach(enchants::remove);
			enchants.put(enchant, level);
		});
		inventory.setItem(slot, ManhuntHyperion.getItem(dropped, enchants, p));
		p.playPickupItemAnimation(e.getItem());
		e.getItem().remove();
	}

	/**
	 * Re-kits on the Stick after respawn unless a Hyperion was kept (without it a death left a player with only
	 * their compass), then puts the Hyperion in slot 0 and the compass in slot 1. A tick late: the inventory isn't
	 * settled during the event, and overflow would drop at the death spot.
	 */
	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onInventoryOpen(InventoryOpenEvent e) {
		if(e.getPlayer() instanceof Player p) ManhuntHints.opened(p, e.getInventory());
	}

	@EventHandler
	public void onPlayerRespawn(PlayerRespawnEvent e) {
		Player p = e.getPlayer();
		Utils.scheduleTask(() -> {
			if(p.isOnline()) {
				Manhunt.equip(p);
				Manhunt.arrangeKit(p);
				Manhunt.giveRespawnMana(p);
			}
		}, 1);
	}

	/**
	 * The Stick and Wood rungs are vanilla fuel and Iron/Gold smelt into nuggets; either is a rung gone. A rung in
	 * the input also keeps the furnace unlit, so it doesn't burn fuel on a smelt that's always cancelled.
	 */
	@EventHandler(ignoreCancelled = true)
	public void onFurnaceBurn(FurnaceBurnEvent e) {
		if(ManhuntTier.of(e.getFuel()) != null
				|| e.getBlock().getState(false) instanceof Furnace furnace && ManhuntTier.of(furnace.getInventory().getSmelting()) != null) {
			e.setCancelled(true);
		}
	}

	@EventHandler(ignoreCancelled = true)
	public void onCook(BlockCookEvent e) {
		if(ManhuntTier.of(e.getSource()) != null) e.setCancelled(true);
	}

	/** 1.16.1 table plus four later entries. See {@link ManhuntPiglins#reroll}. */
	@EventHandler(ignoreCancelled = true)
	public void onPiglinBarter(PiglinBarterEvent e) {
		if(!Manhunt.active()) return;
		ManhuntPiglins.reroll(e.getEntity(), e.getOutcome());
	}

	/** No brutes during a match: their axe two-shots a Speedrunner. Swapped for a plain piglin. */
	@EventHandler(ignoreCancelled = true)
	public void onCreatureSpawn(CreatureSpawnEvent e) {
		if(!Manhunt.active() || !(e.getEntity() instanceof PiglinBrute brute)) return;
		e.setCancelled(true);
		ManhuntPiglins.replace(e.getLocation(), brute.isImmuneToZombification(), brute.isPersistenceRequired());
	}

	/**
	 * Brutes from bastions generated before the match never fire a spawn event, so catch them on load. A tick
	 * late: entities are still being added while this runs.
	 */
	@EventHandler
	public void onEntitiesLoad(EntitiesLoadEvent e) {
		if(!Manhunt.active()) return;
		for(Entity entity : e.getEntities()) {
			if(entity instanceof PiglinBrute brute) {
				Utils.scheduleTask(() -> ManhuntPiglins.demote(brute), 1);
			}
		}
	}

	/**
	 * Recipes can only match MATERIAL (no ExactChoice matches a live Hyperion), so the result is voided unless
	 * the grid holds the real rung below, then rebuilt with its enchants. Only place they survive:
	 * {@code KeepEnchantsOnCraft} skips shapeless recipes.
	 * The Stick is also a stick, so it's barred from every recipe but its WOOD upgrade. Higher rungs are swords
	 * no vanilla recipe wants; Netherite deliberately still crafts into a real Hyperion.
	 */
	@EventHandler
	public void onPrepareCraft(PrepareItemCraftEvent e) {
		Recipe recipe = e.getRecipe();
		Upgrade upgrade = recipe instanceof Keyed keyed
				&& keyed.getKey().getNamespace().equals(Plugin.getInstance().getName().toLowerCase(java.util.Locale.ROOT))
				? upgradeOf(keyed.getKey().getKey())
				: null;
		ManhuntTier tier = upgrade == null ? null : upgrade.to();

		// Saving Grace: a Speedrunner's, mid-match, with a teammate to revive.
		if(recipe instanceof Keyed grace && grace.getKey().equals(AddRecipes.savingGraceKey(Plugin.getInstance()))) {
			if(!Manhunt.active() || !(e.getView().getPlayer() instanceof Player p) || !Manhunt.isSpeedrunner(p)
					|| Manhunt.speedrunners().size() < 2) {
				e.getInventory().setResult(null);
			}
			return;
		}

		if(tier != ManhuntTier.WOOD && holdsStick(e.getInventory().getMatrix())) {
			e.getInventory().setResult(null);
			return;
		}

		if(tier == null) return;
		ManhuntTier from = upgrade.from();

		// Rung below and the added swords are always different materials, so this finds the Hyperion anywhere.
		ItemStack input = null;
		for(ItemStack item : e.getInventory().getMatrix()) {
			if(item != null && item.getType() == from.material()) input = item;
		}

		if(ManhuntTier.of(input) != from) {
			e.getInventory().setResult(null);
			return;
		}

		Player viewer = e.getView().getPlayer() instanceof Player p ? p : null;
		e.getInventory().setResult(ManhuntHyperion.getItem(tier, input.getEnchantments(), viewer));
	}

	private static boolean holdsStick(ItemStack[] matrix) {
		for(ItemStack item : matrix) {
			if(ManhuntTier.of(item) == ManhuntTier.BASE) return true;
		}
		return false;
	}

	private record Upgrade(ManhuntTier from, ManhuntTier to) {}

	/** {@code manhunt_<to>} upgrades from the rung below, {@code manhunt_<to>_from_<from>} from {@code from}; else null. */
	private static Upgrade upgradeOf(String key) {
		if(!key.startsWith("manhunt_")) return null;
		String[] parts = key.substring("manhunt_".length()).toUpperCase(java.util.Locale.ROOT).split("_FROM_");
		try {
			ManhuntTier to = ManhuntTier.valueOf(parts[0]);
			if(to == ManhuntTier.BASE) return null;
			ManhuntTier from = parts.length > 1 ? ManhuntTier.valueOf(parts[1]) : ManhuntTier.values()[to.ordinal() - 1];
			return new Upgrade(from, to);
		} catch(IllegalArgumentException exception) {
			return null;
		}
	}
}
