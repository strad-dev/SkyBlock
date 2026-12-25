package items.ingredients;

import misc.SkyblockId;
import misc.Utils;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

public enum Fragment {
	DRAGON("dragon_fragment", "Dragon Fragment", Material.QUARTZ, "the Primal Dragon"),
	ZOMBIE("zombie_fragment", "Zombie Fragment", Material.ROTTEN_FLESH, "the Atoned Horror"),
	GOLEM("golem_fragment", "Golem Fragment", Material.IRON_NUGGET, "the Obfuscated meloG norI"),
	SPIDER("spider_fragment", "Spider Fragment", Material.FERMENTED_SPIDER_EYE, "the Primordial Broodfather"),
	NECROMANCER("necromancer_fragment", "Necromancer Fragment", Material.DISC_FRAGMENT_5, "Hard Mode Sadan"),
	ENDERMAN("enderman_fragment", "Enderman Fragment", Material.END_CRYSTAL, "the Voidcrazed Seraph"),
	WITHER("wither_fragment", "Wither Fragment", Material.WITHER_ROSE, "the Hard Mode Wither Lords");

	private final String id;
	private final String name;
	private final Material material;
	private final String source;

	Fragment(String key, String name, Material material, String source) {
		this.id = "skyblock/ingredient/" + key;
		this.name = name;
		this.material = material;
		this.source = source;
	}

	public String id() {
		return id;
	}

	public String displayName() {
		return name;
	}

	public ItemStack getItem() {
		ItemStack item = new ItemStack(material);

		ItemMeta data = item.getItemMeta();
		data.setEnchantmentGlintOverride(true);
		data.setUnbreakable(true);
		data.displayName(Utils.mm("<dark_purple><bold>" + name));
		data.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_UNBREAKABLE);

		List<Component> lore = new ArrayList<>();
		lore.add(Utils.mm(id));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gray>A shard of power torn from"));
		lore.add(Utils.mm("<gray>" + source + "."));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gray>Surround an item with <yellow>8<gray> of these"));
		lore.add(Utils.mm("<gray>in a crafting table to frag it."));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<dark_purple><bold><obfuscated>a</obfuscated> EPIC <obfuscated>a</obfuscated>"));

		data.lore(lore);
		item.setItemMeta(data);

		return SkyblockId.stamp(item);
	}

	@Nullable
	public static Fragment of(String id) {
		for(Fragment f : values()) {
			if(f.id.equals(id)) return f;
		}
		return null;
	}

	@Nullable
	public static Fragment of(ItemStack item) {
		return item == null ? null : of(Utils.firstLorePlain(item));
	}
}
