package items.weapons;

import items.Fragged;
import items.AbilityItem;
import listeners.CustomDamage;
import listeners.DamageType;
import misc.Plugin;
import misc.SkyblockId;
import misc.Utils;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class SwordOfBadHealth implements AbilityItem {
	private static final String COOLDOWN_TAG = "BadHealthCooldown";
	private static final int COOLDOWN = 100;
	/** {@code DAMAGE_BONUS} is read by {@link CustomDamage#calculateFinalDamage}; all three are quoted by the lore. */
	public static final double HEALTH_COST = 1;
	public static final double DAMAGE_BONUS = 1.2;
	public static final double FRAGGED_DAMAGE_BONUS = 1.25;
	public static final long BUFF_TICKS = 100L;
	public static final long FRAGGED_BUFF_TICKS = 110L;
	public static final String ID = "skyblock/combat/sword_of_bad_health";

	private static final java.util.Map<java.util.UUID, Double> buffs = new java.util.HashMap<>();
	private static final java.util.Map<java.util.UUID, Integer> casts = new java.util.HashMap<>();

	public static double damageMultiplier(org.bukkit.entity.Entity e) {
		if(!e.getScoreboardTags().contains("BadHealthBuffed")) return 1;
		return buffs.getOrDefault(e.getUniqueId(), DAMAGE_BONUS);
	}

	/** Before enchants. Quoted on the lore. */
	private static final double BASE_DAMAGE = 1;

	public static ItemStack getItem() {
		return getItem(Map.of());
	}

	/** Enchants go on here, not by the caller after; that was the lore desync. */
	public static ItemStack getItem(Map<Enchantment, Integer> enchants) {
		return getItem(enchants, false);
	}

	public static ItemStack getItem(Map<Enchantment, Integer> enchants, boolean fragged) {
		double bonus = fragged ? FRAGGED_DAMAGE_BONUS : DAMAGE_BONUS;
		long ticks = fragged ? FRAGGED_BUFF_TICKS : BUFF_TICKS;
		ItemStack swordOfBadHealth = new ItemStack(Material.WOODEN_SWORD);

		ItemMeta data = swordOfBadHealth.getItemMeta();
		data.setUnbreakable(true);
		data.displayName(Utils.mm(Fragged.name("<blue>Sword of Bad Health", fragged)));
		AttributeModifier attackSpeed = new AttributeModifier(new NamespacedKey(Plugin.getInstance(), "badHealthModifier"), 100, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND);
		AttributeModifier attackDamage = new AttributeModifier(new NamespacedKey(Plugin.getInstance(), "badHealthModifierDmg"), BASE_DAMAGE, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND);
		data.addAttributeModifier(Attribute.ATTACK_DAMAGE, attackDamage);
		data.addAttributeModifier(Attribute.ATTACK_SPEED, attackSpeed);
		data.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);

		List<Component> lore = new ArrayList<>();
		lore.add(Utils.mm(Fragged.id(ID, fragged)));
		lore.add(Utils.mm(""));
		lore.addAll(Utils.statLore(data, enchants));
		lore.addAll(Utils.bonusDamageLore(enchants));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gold>Ability: Bad Health <green><bold>RIGHT CLICK"));
		lore.add(Utils.mm("<gray>Use <red>" + Utils.damageNumber(HEALTH_COST) + "<gray> health"));
		lore.add(Utils.mm("<gray>to gain <red>+" + Utils.percent(bonus - 1)
				+ " Damage<gray> for <green>" + Utils.damageNumber(ticks / 20.0) + "s<gray>."));
		lore.add(Utils.mm("<dark_gray>Health Cost: <red>" + Utils.damageNumber(HEALTH_COST)));
		lore.add(Utils.mm("<dark_gray>Cooldown: <green>" + COOLDOWN / 20 + "s"));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<blue><bold><obfuscated>a</obfuscated> RARE SWORD <obfuscated>a</obfuscated>"));

		data.lore(lore);
		swordOfBadHealth.setItemMeta(data);
		swordOfBadHealth.addUnsafeEnchantments(enchants);

		return SkyblockId.stamp(swordOfBadHealth);
	}

	@Override
	public boolean hasLeftClickAbility() {
		return false;
	}

	@Override
	public boolean onRightClick(Player p) {
		// Absolute damage, so armour can't soak it.
		double cost = HEALTH_COST;
		boolean fragged = Fragged.is(p.getInventory().getItemInMainHand());
		double bonus = fragged ? FRAGGED_DAMAGE_BONUS : DAMAGE_BONUS;
		long ticks = fragged ? FRAGGED_BUFF_TICKS : BUFF_TICKS;
		if(p.getHealth() > cost) {
			CustomDamage.calculateFinalDamage(p, p, cost, DamageType.ABSOLUTE);
			p.addScoreboardTag("BadHealthBuffed");
			buffs.put(p.getUniqueId(), bonus);
			int cast = org.bukkit.Bukkit.getCurrentTick();
			casts.put(p.getUniqueId(), cast);
			Utils.scheduleTask(() -> {
				if(casts.getOrDefault(p.getUniqueId(), -1) != cast) return;
				p.removeScoreboardTag("BadHealthBuffed");
				buffs.remove(p.getUniqueId());
				casts.remove(p.getUniqueId());
			}, ticks);
			p.getWorld().playSound(p, Sound.ENTITY_GENERIC_EAT, org.bukkit.SoundCategory.PLAYERS, 2.0F, 1.0F);
			p.sendMessage(Utils.msg("<red>Ouch!  That hurt!  But you have buffed your damage by "
					+ Utils.percent(bonus - 1) + " for " + Utils.damageNumber(ticks / 20.0) + " seconds!"));
			return true;
		} else {
			p.sendMessage(Utils.msg("<red>You do not have enough Health to use this ability!"));
			return false;
		}
	}

	@Override
	public boolean onLeftClick(Player p) {
		return false;
	}

	public int manaCost() {
		return 0;
	}

	@Override
	public String cooldownTag() {
		return COOLDOWN_TAG;
	}

	@Override
	public int cooldown() {
		return COOLDOWN;
	}
}
