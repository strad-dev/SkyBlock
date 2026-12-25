package items.weapons;

import items.Fragged;
import items.CustomItem;
import misc.Plugin;
import misc.SkyblockId;
import misc.Utils;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class Claymore implements CustomItem {
	public static final String ID = "skyblock/combat/dark_claymore";
	/** Before enchants. Quoted on the lore. */
	private static final double BASE_DAMAGE = 9;
	private static final double FRAGGED_BASE_DAMAGE = 9.5;
	private static final double RANGE = 2;
	private static final double FRAGGED_RANGE = 2.1;

	public static ItemStack getItem() {
		return getItem(Map.of());
	}

	/** Enchants go on here, not by the caller after; that was the lore desync. */
	public static ItemStack getItem(Map<Enchantment, Integer> enchants) {
		return getItem(enchants, false);
	}

	public static ItemStack getItem(Map<Enchantment, Integer> enchants, boolean fragged) {
		ItemStack claymore = new ItemStack(Material.STONE_SWORD);

		ItemMeta data = claymore.getItemMeta();
		data.setUnbreakable(true);
		data.displayName(Utils.mm(Fragged.name("<light_purple>Dark Claymore", fragged)));
		AttributeModifier attackSpeed = new AttributeModifier(new NamespacedKey(Plugin.getInstance(), "claymoreModifier"), 100, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND);
		AttributeModifier attackDamage = new AttributeModifier(new NamespacedKey(Plugin.getInstance(), "claymoreModifierDmg"), fragged ? FRAGGED_BASE_DAMAGE : BASE_DAMAGE, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND);
		AttributeModifier attackRange = new AttributeModifier(new NamespacedKey(Plugin.getInstance(),  "claymoreModifierRange"), fragged ? FRAGGED_RANGE : RANGE, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND);
		data.addAttributeModifier(Attribute.ATTACK_DAMAGE, attackDamage);
		data.addAttributeModifier(Attribute.ATTACK_SPEED, attackSpeed);
		data.addAttributeModifier(Attribute.ENTITY_INTERACTION_RANGE, attackRange);
		data.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);

		List<Component> lore = new ArrayList<>();
		lore.add(Utils.mm(Fragged.id(ID, fragged)));
		lore.add(Utils.mm(""));
		lore.addAll(Utils.statLore(data, enchants));
		lore.addAll(Utils.bonusDamageLore(enchants));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gray><italic>That thing was too big to be"));
		lore.add(Utils.mm("<gray><italic>called a sword, it was more like"));
		lore.add(Utils.mm("<gray><italic>a large hunk of stone."));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<light_purple><bold><obfuscated>a</obfuscated> MYTHIC SWORD <obfuscated>a</obfuscated>"));

		data.lore(lore);
		claymore.setItemMeta(data);
		Utils.setEnchantability(claymore, Utils.SKYBLOCK_ENCHANTABILITY);
		claymore.addUnsafeEnchantments(enchants);

		return SkyblockId.stamp(claymore);
	}
}
