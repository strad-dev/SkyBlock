package mobs.hardmode.withers;

import listeners.CustomDamage;
import listeners.CustomMobs;
import listeners.DamageType;
import misc.DamageData;
import misc.Utils;
import mobs.CustomMob;
import mobs.withers.CustomWither;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.craftbukkit.entity.CraftWither;
import org.bukkit.entity.*;

import java.util.ArrayList;
import java.util.List;

public class Goldor implements CustomWither {
	private static final String name = "<gold><bold>﴾ <red><bold>Goldor<gold><bold> ﴿";
	public static final double HEALTH = 300;
	public static final double HARD_HEALTH = 2100;
	private static final double AURA_DAMAGE = 10, AURA_CAP = 15, AURA_STEP = 50;
	private static final double HARD_AURA_DAMAGE = 25, HARD_AURA_CAP = 35, HARD_AURA_STEP = 160;

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		if(!(e instanceof Wither wither)) {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}

		//noinspection DuplicatedCode
		List<EntityType> immune = new ArrayList<>();
		immune.add(EntityType.WITHER_SKELETON);
		Utils.spawnTNT(wither, wither.getLocation(), 0, 32, 50, immune);
		Utils.playGlobalSound(Sound.ENTITY_WITHER_SPAWN);

		WitherLords.setup(wither, "Goldor", WitherLords.hard(wither) ? HARD_HEALTH : HEALTH, name);

		damageAll(wither);

		return name;
	}

	private void damageAll(Wither wither) {
		if(!wither.isDead() && !wither.getScoreboardTags().contains("Dead")) {
			boolean hard = WitherLords.hard(wither);
			double lost = wither.getAttribute(Attribute.MAX_HEALTH).getValue() - wither.getHealth();
			double damage = hard ? Math.min(HARD_AURA_CAP, HARD_AURA_DAMAGE + Math.floor(lost / HARD_AURA_STEP))
					: Math.min(AURA_CAP, AURA_DAMAGE + Math.floor(lost / AURA_STEP));
			Utils.spawnTNT(wither, wither.getLocation(), 0, 6, damage, new ArrayList<>());
			Utils.scheduleTask(() -> damageAll(wither), 20);
		}
	}

	@Override
	public boolean whenDamaged(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		double landed = CustomDamage.projectedDamage(damagee, damager, originalDamage, type, data);
		if(((Wither) damagee).getInvulnerableTicks() != 0 && type != DamageType.LETHAL_ABSOLUTE || type == DamageType.IFRAME_ENVIRONMENTAL) {
			return false;
		}

		CustomMobs.updateWitherLordFight(true);

		if(damagee.getScoreboardTags().contains("Invulnerable")) {
			Utils.changeName(damagee);
			return false;
		} else if(damagee.getHealth() - landed < 1) {
			data.feedbackOnly = true;
			damagee.addScoreboardTag("Invulnerable");
			damagee.addScoreboardTag("Dead");
			damagee.setHealth(1.0);
			damagee.setSilent(true);
			damagee.setAI(false);
			Utils.changeName(damagee);
			WitherLords.progress(damagee);
			Bukkit.broadcast(Utils.msg(name + "<red><bold>: How did you break through my shield???"));
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
			WitherLords.dropStar(damagee, damager);
			damagee.remove();
			Utils.playGlobalSound(Sound.ENTITY_WITHER_DEATH);
			Utils.spawnTNT(damagee, damagee.getLocation(), 0, 32, 50, new ArrayList<>());
			Utils.scheduleTask(() -> {
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
				Bukkit.broadcast(Utils.msg(name + "<red><bold>: Either way I don't think you're getting past Necron."));
			}, 40);
			Utils.scheduleTask(() -> {
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
				Bukkit.broadcast(Utils.msg("<gold><bold>﴾ <red><bold>Necron<gold><bold> ﴿<red><bold>: I have heard a lot about you."));
			}, 100);
			Utils.scheduleTask(() -> {
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
				Bukkit.broadcast(Utils.msg("<gold><bold>﴾ <red><bold>Necron<gold><bold> ﴿<red><bold>: Your perseverence is immeasurable, but your journey ends here.  Goodbye."));
			}, 140);
			boolean hard = WitherLords.hard(damagee);
			Utils.scheduleTask(() -> WitherLords.spawnNext(damagee, damager, "Necron", hard), 160);
			return false;
		}
		return true;
	}

	@Override
	public boolean whenDamaging(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		return true;
	}

	@Override
	public void whenShootingSkull(WitherSkull skull) {

	}
}
