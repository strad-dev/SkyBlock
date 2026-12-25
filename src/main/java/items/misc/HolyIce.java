package items.misc;

import items.Fragged;
import items.AbilityItem;
import misc.Plugin;
import misc.SkyblockId;
import misc.Utils;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class HolyIce implements AbilityItem {
	private static final int MANA_COST = 20;
	private static final int FRAGGED_MANA_COST = 18;
	private static final String COOLDOWN_TAG = "IceCooldown";
	private static final int COOLDOWN = 60;
	/** Share of damage taken under the {@code HolyIce} tag. Read by {@link listeners.CustomDamage#calculateFinalDamage} and the lore. */
	public static final double DAMAGE_TAKEN = 0.25;
	public static final double FRAGGED_DAMAGE_TAKEN = 0.20;
	public static final String ID = "skyblock/combat/holy_ice";

	private static final java.util.Map<java.util.UUID, Double> ACTIVE = new java.util.HashMap<>();
	private static final java.util.Map<java.util.UUID, Integer> CASTS = new java.util.HashMap<>();

	public static double damageTaken(org.bukkit.entity.Entity e) {
		if(!e.getScoreboardTags().contains("HolyIce")) return 1;
		return ACTIVE.getOrDefault(e.getUniqueId(), DAMAGE_TAKEN);
	}
	/** How long the tag is up. */
	public static final long DURATION = 20L;

	public static ItemStack getItem() {
		return getItem(false);
	}

	public static ItemStack getItem(boolean fragged) {
		double taken = fragged ? FRAGGED_DAMAGE_TAKEN : DAMAGE_TAKEN;
		ItemStack holyIce = new ItemStack(Material.DIAMOND);

		ItemMeta data = holyIce.getItemMeta();
		data.setEnchantmentGlintOverride(true);
		data.setMaxStackSize(1);
		data.setUnbreakable(true);
		data.displayName(Utils.mm(Fragged.name("<blue>Holy Ice", fragged)));
		AttributeModifier attackDamage = new AttributeModifier(new NamespacedKey(Plugin.getInstance(), "HolyIceModifier"), -1000, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND);
		data.addAttributeModifier(Attribute.ATTACK_DAMAGE, attackDamage);
		data.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_UNBREAKABLE);

		List<Component> lore = new ArrayList<>();
		lore.add(Utils.mm(Fragged.id(ID, fragged)));
		lore.add(Utils.mm(""));
		lore.addAll(Utils.statLore(data));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gold>Ability: Splash Yo Face <green><bold>RIGHT CLICK"));
		lore.add(Utils.mm("<gray>Take <green>" + Utils.percent(1 - taken) + "<gray> less damage"));
		lore.add(Utils.mm("<gray>for <green>" + DURATION / 20 + "<gray> second!"));
		lore.add(Utils.mm("<dark_gray>Intelligence Cost: <dark_aqua>" + (fragged ? FRAGGED_MANA_COST : MANA_COST)));
		lore.add(Utils.mm("<dark_gray>Cooldown: <green>" + COOLDOWN / 20 + "s"));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<blue><bold><obfuscated>a</obfuscated> RARE <obfuscated>a</obfuscated>"));

		data.lore(lore);
		holyIce.setItemMeta(data);

		return SkyblockId.stamp(holyIce);
	}

	@Override
	public boolean hasLeftClickAbility() {
		return false;
	}

	@Override
	public boolean onRightClick(Player p) {
		boolean fragged = Fragged.is(p.getInventory().getItemInMainHand());
		p.addScoreboardTag("HolyIce");
		ACTIVE.put(p.getUniqueId(), fragged ? FRAGGED_DAMAGE_TAKEN : DAMAGE_TAKEN);
		int cast = org.bukkit.Bukkit.getCurrentTick();
		CASTS.put(p.getUniqueId(), cast);
		Utils.scheduleTask(() -> {
			if(CASTS.getOrDefault(p.getUniqueId(), -1) != cast) return;
			p.removeScoreboardTag("HolyIce");
			ACTIVE.remove(p.getUniqueId());
			CASTS.remove(p.getUniqueId());
		}, DURATION);
		p.getWorld().spawnParticle(Particle.DRIPPING_WATER, p.getEyeLocation(), 256);
		p.getWorld().playSound(p, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, org.bukkit.SoundCategory.PLAYERS, 0.5F, 1.0F);
		return true;
	}

	@Override
	public boolean onLeftClick(Player p) {
		return false;
	}

	public int manaCost() {
		return MANA_COST;
	}

	@Override
	public int manaCost(ItemStack item) {
		return Fragged.is(item) ? FRAGGED_MANA_COST : MANA_COST;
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
