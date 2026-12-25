package items.misc;

import items.Fragged;
import items.AbilityItem;
import listeners.CustomItems;
import listeners.DamageType;
import misc.Plugin;
import misc.SkyblockId;
import misc.Utils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static listeners.CustomDamage.customMobs;

public class IceSpray implements AbilityItem {
	private static final int MANA_COST = 6;
	private static final String COOLDOWN_TAG = "IceSprayCooldown";
	private static final int COOLDOWN = 100;
	/** Burst damage; slow and {@code IceSprayed} tag length. */
	public static final double DAMAGE = 1;
	public static final int RADIUS = 6;
	public static final long SLOW_TICKS = 101L;
	/** Damage a frozen enemy takes and deals. Read by {@link listeners.CustomDamage#calculateFinalDamage} and the lore. */
	public static final double DAMAGE_TAKEN_BONUS = 1.1;
	public static final double DAMAGE_DEALT_PENALTY = 0.90;
	public static final double FRAGGED_DAMAGE = 1.5;
	public static final long FRAGGED_SLOW_TICKS = 111L;
	public static final double FRAGGED_DAMAGE_TAKEN_BONUS = 1.15;
	public static final double FRAGGED_DAMAGE_DEALT_PENALTY = 0.85;
	public static final double SLOW = 0.5;
	public static final String ID = "skyblock/combat/ice_spray_wand";

	private record Freeze(double taken, double dealt, int cast) {}

	private static final java.util.Map<java.util.UUID, Freeze> FROZEN = new java.util.HashMap<>();

	public static void freeze(LivingEntity e, long ticks, double slow, double taken, double dealt) {
		Utils.iceSpraySlow(e, ticks, slow);
		e.addScoreboardTag("IceSprayed");
		int cast = Bukkit.getCurrentTick();
		java.util.UUID id = e.getUniqueId();
		FROZEN.put(id, new Freeze(taken, dealt, cast));
		Utils.scheduleTask(() -> {
			Freeze f = FROZEN.get(id);
			if(f != null && f.cast() != cast) return;
			FROZEN.remove(id);
			e.removeScoreboardTag("IceSprayed");
		}, ticks);
	}

	public static double damageTaken(Entity e) {
		if(!e.getScoreboardTags().contains("IceSprayed")) return 1;
		Freeze f = FROZEN.get(e.getUniqueId());
		return f == null ? DAMAGE_TAKEN_BONUS : f.taken();
	}

	public static double damageDealt(Entity e) {
		if(!e.getScoreboardTags().contains("IceSprayed")) return 1;
		Freeze f = FROZEN.get(e.getUniqueId());
		return f == null ? DAMAGE_DEALT_PENALTY : f.dealt();
	}

	public static double damage(boolean fragged) {
		return fragged ? FRAGGED_DAMAGE : DAMAGE;
	}

	private static String seconds(long ticks) {
		return Utils.damageNumber((double) ticks / 10 / 2.0);
	}

	public static ItemStack getItem() {
		return getItem(false);
	}

	public static ItemStack getItem(boolean fragged) {
		long ticks = fragged ? FRAGGED_SLOW_TICKS : SLOW_TICKS;
		double taken = fragged ? FRAGGED_DAMAGE_TAKEN_BONUS : DAMAGE_TAKEN_BONUS;
		double dealt = fragged ? FRAGGED_DAMAGE_DEALT_PENALTY : DAMAGE_DEALT_PENALTY;
		ItemStack iceSpray = new ItemStack(Material.STICK);

		ItemMeta data = iceSpray.getItemMeta();
		data.setEnchantmentGlintOverride(true);
		data.setMaxStackSize(1);
		data.setUnbreakable(true);
		data.displayName(Utils.mm(Fragged.name("<gold>Ice Spray Wand", fragged)));
		AttributeModifier attackDamage = new AttributeModifier(new NamespacedKey(Plugin.getInstance(), "IceSprayWandModifier"), -1000, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND);
		data.addAttributeModifier(Attribute.ATTACK_DAMAGE, attackDamage);
		data.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_UNBREAKABLE);

		List<Component> lore = new ArrayList<>();
		lore.add(Utils.mm(Fragged.id(ID, fragged)));
		lore.add(Utils.mm(""));
		lore.addAll(Utils.statLore(data));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gold>Ability: Ice Spray <green><bold>RIGHT CLICK"));
		lore.add(Utils.mm("<gray>Produces a ring of ice around"));
		lore.add(Utils.mm("<gray>the caster that deals <red>" + Utils.damageNumber(damage(fragged)) + "<gray> damage"));
		lore.add(Utils.mm("<gray>to enemies within <green>" + RADIUS + "<gray> blocks"));
		lore.add(Utils.mm("<gray>and halves their speed for <green>" + seconds(ticks)));
		lore.add(Utils.mm("<gray> seconds!  Frozen enemies take"));
		lore.add(Utils.mm("<red>+" + Utils.percent(taken - 1) + "<gray> increased damage"));
		lore.add(Utils.mm("<gray>and deal <red>-" + Utils.percent(1 - dealt) + "<gray> damage!"));
		lore.add(Utils.mm("<dark_gray>Intelligence Cost: <dark_aqua>" + MANA_COST));
		lore.add(Utils.mm("<dark_gray>Cooldown: <green>" + COOLDOWN / 20 + "s"));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gold><bold><obfuscated>a</obfuscated> LEGENDARY WAND <obfuscated>a</obfuscated>"));

		data.lore(lore);
		iceSpray.setItemMeta(data);

		return SkyblockId.stamp(iceSpray);
	}

	@Override
	public boolean hasLeftClickAbility() {
		return false;
	}

	@Override
	public boolean onRightClick(Player p) {
		boolean fragged = Fragged.is(p.getInventory().getItemInMainHand());
		long ticks = fragged ? FRAGGED_SLOW_TICKS : SLOW_TICKS;
		Location l = p.getEyeLocation();
		p.getWorld().spawnParticle(Particle.SNOWFLAKE, l, 256);
		List<Entity> entities = (List<Entity>) p.getWorld().getNearbyEntities(l, RADIUS, RADIUS, RADIUS);
		List<EntityType> doNotKill = CustomItems.createList();
		int damage = 0;
		int alreadyDebuffed = 0;
		for(Entity entity : entities) {
			if(!doNotKill.contains(entity.getType()) && entity instanceof LivingEntity entity1 && !entity.equals(p) && entity1.getHealth() > 0) {
				if(entity instanceof Player target && (target.getGameMode().equals(GameMode.CREATIVE) || target.getGameMode().equals(GameMode.SPECTATOR))) {
					continue;
				}
				if(entity1.getScoreboardTags().contains("IceSprayed")) {
					alreadyDebuffed++;
				} else {
					damage += 1;
					customMobs(entity1, p, damage(fragged), DamageType.PLAYER_MAGIC);
					freeze(entity1, ticks, SLOW, fragged ? FRAGGED_DAMAGE_TAKEN_BONUS : DAMAGE_TAKEN_BONUS,
							fragged ? FRAGGED_DAMAGE_DEALT_PENALTY : DAMAGE_DEALT_PENALTY);
					if(entity1 instanceof Player enemy) {
						enemy.showTitle(Title.title(Utils.msg("<aqua><bold>❄ ❅ ❆"), Utils.msg("<blue>Brrrr..."), Title.Times.times(Duration.ZERO, Duration.ofMillis(ticks * 50L), Duration.ZERO)));
						enemy.sendMessage(Utils.msg("<aqua><bold>" + p.getName() + " has Ice Sprayed you for " + seconds(ticks) + " seconds!"));
					}
				}
			}
		}
		if(damage > 0) {
			p.sendMessage(Utils.msg("<red>Your Ice Spray debuffed " + damage + " enemies."));
		}
		if(alreadyDebuffed > 0) {
			p.sendMessage(Utils.msg("<red>" + alreadyDebuffed + " enemies have already been debuffed."));
		}
		p.playSound(p, Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0F, 1.0F);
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
	public String cooldownTag() {
		return COOLDOWN_TAG;
	}

	@Override
	public int cooldown() {
		return COOLDOWN;
	}
}
