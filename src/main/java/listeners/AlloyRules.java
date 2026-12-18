package listeners;

import misc.Plugin;
import misc.Utils;
import org.bukkit.Keyed;
import org.bukkit.block.Crafter;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;

public class AlloyRules implements Listener {
	private static final String ALLOY = "skyblock/ingredient/alloy";

	@EventHandler
	public void onPrepareCraft(PrepareItemCraftEvent e) {
		if(blocked(e.getRecipe(), e.getInventory().getMatrix())) e.getInventory().setResult(null);
	}

	@EventHandler(ignoreCancelled = true)
	public void onPlace(BlockPlaceEvent e) {
		if(ALLOY.equals(Utils.firstLorePlain(e.getItemInHand()))) e.setCancelled(true);
	}

	@EventHandler(ignoreCancelled = true)
	public void onCrafterCraft(CrafterCraftEvent e) {
		if(e.getBlock().getState(false) instanceof Crafter crafter
				&& blocked(e.getRecipe(), crafter.getInventory().getContents())) {
			e.setCancelled(true);
		}
	}

	private static boolean blocked(Recipe recipe, ItemStack[] grid) {
		if(recipe instanceof Keyed keyed && keyed.getKey().getNamespace()
				.equals(Plugin.getInstance().getName().toLowerCase(java.util.Locale.ROOT))) return false;
		for(ItemStack item : grid) {
			if(ALLOY.equals(Utils.firstLorePlain(item))) return true;
		}
		return false;
	}
}
