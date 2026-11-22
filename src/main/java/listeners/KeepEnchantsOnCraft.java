package listeners;

import misc.AddRecipes;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;

public class KeepEnchantsOnCraft implements Listener {
	@EventHandler(priority = EventPriority.HIGH)
	public void onPrepareCraft(PrepareItemCraftEvent e) {
		// Manhunt upgrades are SHAPELESS, so grid slot 4 is whatever went there, usually a sword whose enchants
		// don't belong on the result. Those carry enchants across in ManhuntListener.onPrepareCraft.
		if(e.getRecipe() == null || AddRecipes.isManhuntRecipe(e.getRecipe())) return;
		CraftingInventory grid = e.getInventory();
		ItemStack[] matrix = grid.getMatrix();
		ItemStack result = grid.getResult();
		if(matrix.length <= 4 || matrix[4] == null || result == null || result.isEmpty()) return;
		if(matrix[4].getEnchantments().isEmpty()) return;
		ItemStack enchanted = result.clone();
		enchanted.addUnsafeEnchantments(matrix[4].getEnchantments());
		grid.setResult(enchanted);
	}
}
