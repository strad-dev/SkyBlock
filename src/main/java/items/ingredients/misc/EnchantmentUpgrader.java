package items.ingredients.misc;

import io.papermc.paper.datacomponent.DataComponentTypes;
import items.ingredients.Ingredients;
import misc.SkyblockId;
import misc.Utils;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class EnchantmentUpgrader implements Ingredients {
	// Paper wearing the template's model: a real template prints "Applies to / Ingredients" from its item code, which
	// no tooltip component hides, and would work as a netherite upgrade in a smithing table.
	public static ItemStack getItem() {
		ItemStack upgrader = new ItemStack(Material.PAPER);

		ItemMeta data = upgrader.getItemMeta();
		data.setEnchantmentGlintOverride(true);
		data.displayName(Utils.mm("<gold><bold>Exceedingly Rare Enchantment Upgrader"));

		List<Component> lore = new ArrayList<>();
		lore.add(Utils.mm("skyblock/ingredient/enchantment_upgrader"));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gray><italic>The item name is long both as a reference"));
		lore.add(Utils.mm("<gray><italic>but also because the devs found it funny."));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gold><bold><obfuscated>a</obfuscated> LEGENDARY <obfuscated>a</obfuscated>"));

		data.lore(lore);
		upgrader.setItemMeta(data);
		upgrader.setData(DataComponentTypes.ITEM_MODEL, NamespacedKey.minecraft("netherite_upgrade_smithing_template"));

		return SkyblockId.stamp(upgrader);
	}
}