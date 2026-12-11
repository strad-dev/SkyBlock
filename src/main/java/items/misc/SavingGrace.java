package items.misc;

import items.AbilityItem;
import manhunt.ManhuntGhosts;
import misc.MinecraftFont;
import misc.SkyblockId;
import misc.Utils;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Manhunt revive: opens the ghost picker; used up when a teammate is picked, not on open. */
public class SavingGrace implements AbilityItem {
	public static final String ID = "skyblock/manhunt/saving_grace";

	public static ItemStack getItem() {
		ItemStack item = new ItemStack(Material.NETHER_STAR);
		ItemMeta data = item.getItemMeta();
		data.displayName(Utils.mm("<red>Saving Grace"));

		List<Component> lore = new ArrayList<>();
		lore.add(Utils.mm(ID));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gold>Ability: Revive <green><bold>RIGHT CLICK"));
		lore.addAll(MinecraftFont.wrapLore("<gray>Pick a dead teammate. After 5 seconds they come back to life on you, starting from scratch. Consumed on use."));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<red><bold><obfuscated>a</obfuscated> VERY SPECIAL ITEM <obfuscated>a</obfuscated>"));

		data.lore(lore);
		item.setItemMeta(data);

		return SkyblockId.stamp(item);
	}

	public static boolean isSavingGrace(@Nullable ItemStack item) {
		return ID.equals(Utils.firstLorePlain(item));
	}

	@Override
	public boolean hasLeftClickAbility() {
		return false;
	}

	@Override
	public boolean onRightClick(Player p) {
		return ManhuntGhosts.openMenu(p);
	}

	@Override
	public boolean onLeftClick(Player p) {
		return false;
	}

	@Override
	public int manaCost() {
		return 0;
	}

	@Override
	public String cooldownTag() {
		return "";
	}

	@Override
	public int cooldown() {
		return 0;
	}
}
