package items.misc;

import items.Fragged;
import items.AbilityItem;
import misc.Plugin;
import misc.SkyblockId;
import misc.Utils;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import listeners.CustomDamage;
import listeners.CustomItems;
import listeners.DamageType;
import misc.MinecraftFont;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Vector;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

public class TacticalInsertion implements AbilityItem {
	private static final int MANA_COST = 15;
	public static final double DAMAGE_SHARE = 0.50;
	public static final double FRAGGED_DAMAGE_SHARE = 0.55;
	public static final double RADIUS = 4;
	public static final String ID = "skyblock/combat/tactical_insertion";
	private static final String COOLDOWN_TAG = "TacCooldown";
	private static final int COOLDOWN = 400;

	public static ItemStack getItem() {
		return getItem(false, null);
	}

	public static double damageShare(boolean fragged) {
		return fragged ? FRAGGED_DAMAGE_SHARE : DAMAGE_SHARE;
	}

	public static double meleeDamage(@Nullable Player p) {
		if(p == null) return Utils.meleeDamageWith(null, null);
		double best = Utils.meleeDamageWith(p, null);
		for(int slot = 0; slot < 9; slot++) {
			ItemStack item = p.getInventory().getItem(slot);
			if(item != null && !item.isEmpty()) best = Math.max(best, Utils.meleeDamageWith(p, item));
		}
		return best;
	}

	public static double burnDamage(@Nullable Player p, boolean fragged) {
		return meleeDamage(p) * damageShare(fragged);
	}

	public static ItemStack getItem(boolean fragged, @Nullable Player p) {
		ItemStack tac = new ItemStack(Material.BLAZE_ROD);

		ItemMeta data = tac.getItemMeta();
		data.setMaxStackSize(1);
		data.setUnbreakable(true);
		data.displayName(Utils.mm(Fragged.name("<dark_purple>Tactical Insertion", fragged)));
		AttributeModifier attackDamage = new AttributeModifier(new NamespacedKey(Plugin.getInstance(), "TacModifier"), -1000, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND);
		data.addAttributeModifier(Attribute.ATTACK_DAMAGE, attackDamage);
		data.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);

		List<Component> lore = new ArrayList<>();
		lore.add(Utils.mm(Fragged.id(ID, fragged)));
		lore.add(Utils.mm(""));
		lore.addAll(Utils.statLore(data));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gold>Ability: Gorilla Tactics <green><bold>RIGHT CLICK"));
		lore.add(Utils.mm("<gray>Marks your location and teleports"));
		lore.add(Utils.mm("<gray>back there after <green>3s"));
		lore.add(Utils.mm(""));
		lore.addAll(MinecraftFont.wrapLore("<gray>On coming back, <gold>burn<gray> all enemies within <aqua>" + Utils.damageNumber(RADIUS)
				+ "<gray> blocks, dealing <red>" + Utils.tenthNumber(burnDamage(p, fragged)) + "<gray> damage to them."));
		lore.add(Utils.mm("<dark_gray>Intelligence Cost: <dark_aqua>" + MANA_COST));
		lore.add(Utils.mm("<dark_gray>Cooldown: <green>" + COOLDOWN / 20 + "s"));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<dark_purple><bold><obfuscated>a</obfuscated> EPIC <obfuscated>a</obfuscated>"));

		data.lore(lore);
		tac.setItemMeta(data);

		return SkyblockId.stamp(tac);
	}

	@Override
	public boolean hasLeftClickAbility() {
		return false;
	}

	@Override
	public boolean onRightClick(Player p) {
		Location l = p.getLocation();
		boolean fragged = Fragged.is(p.getInventory().getItemInMainHand());
		p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, 1.0F, 0.707107F);
		p.playSound(p, Sound.ITEM_FLINTANDSTEEL_USE, 1.0F, 1.0F);
		Utils.scheduleTask(() -> p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, 1.0F, 0.793701F), 10);
		Utils.scheduleTask(() -> p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, 1.0F, 0.890899F), 20);
		Utils.scheduleTask(() -> p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, 1.0F, 0.943874F), 30);
		Utils.scheduleTask(() -> p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, 1.0F, 1F), 40);
		Utils.scheduleTask(() -> p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, 1.0F, 1.059463F), 50);
		Utils.scheduleTask(() -> {
			p.playSound(p, Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 1.0F, 1.0F);
			Utils.noRotateTeleport(p, l);
			p.setVelocity(new Vector(0, 0, 0));
			Utils.scheduleTask(() -> p.getWorld().spawnParticle(Particle.FLAME, p.getLocation(), 128), 1);
			burn(p, burnDamage(p, fragged));
		}, 60);
		Utils.scheduleTask(() -> p.playSound(p, Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 1.0F, 1.0F), 63);
		Utils.scheduleTask(() -> p.playSound(p, Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 1.0F, 1.0F), 66);
		return true;
	}

	private static void burn(Player p, double damage) {
		if(damage <= 0 || !p.isOnline() || p.isDead()) return;
		Location centre = p.getLocation();
		List<EntityType> doNotKill = CustomItems.createList();
		for(Entity entity : p.getWorld().getNearbyEntities(centre, RADIUS, RADIUS, RADIUS)) {
			if(entity.equals(p) || doNotKill.contains(entity.getType()) || !(entity instanceof LivingEntity target) || target.getHealth() <= 0) continue;
			if(target.getLocation().distanceSquared(centre) > RADIUS * RADIUS) continue;
			CustomDamage.customMobs(target, p, damage, DamageType.PLAYER_MAGIC);
		}
	}

	@Override
	public boolean onLeftClick(Player p) {
		return false;
	}

	@Override
	public int manaCost() {
		return MANA_COST;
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