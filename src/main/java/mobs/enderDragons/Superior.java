package mobs.enderDragons;

import listeners.CustomDamage;
import listeners.DamageType;
import misc.DamageData;
import misc.Random;
import misc.Utils;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;

import static listeners.CustomMobs.spawnLightning;

public class Superior implements CustomDragon {
	public static final double HEALTH = 250;
	public static final double FIRST_TIME_HEALTH = 220;
	public static final double ARMOR = 5;
	public static final double FIRST_TIME_ARMOR = 2.5;
	public static final long REGEN_TICKS = 40;
	public static final long FIRST_TIME_REGEN_TICKS = 60;
	public static final double BONUS_DAMAGE = 3;
	public static final double FIRST_TIME_BONUS_DAMAGE = 2;
	public static final double LIGHTNING_CHANCE = 0.25;
	public static final double FIRST_TIME_LIGHTNING_CHANCE = 0.2;
	public static final double FOLLOW_UP_CHANCE = 2.0 / 3;
	public static final double FIRST_TIME_FOLLOW_UP_CHANCE = 1.0 / 3;
	public static final double FLY_SPEED = 1.5;
	public static final double FIRST_TIME_FLY_SPEED = 4.0 / 3;
	public static final double FIREBALL_SPEED = 7.0 / 3;
	public static final double FIRST_TIME_FIREBALL_SPEED = 5.0 / 3;

	@Override
	public void whenShootingFireball(DragonFireball fireball) {
		if(!(fireball.getShooter() instanceof EnderDragon dragon)) return;
		boolean first = CustomDragon.firstTime(dragon);
		double speed = first ? FIRST_TIME_FIREBALL_SPEED : FIREBALL_SPEED;
		CustomDragon.speedUp(fireball, speed);
		if(Random.of(fireball.getWorld()).nextDouble() < (first ? FIRST_TIME_LIGHTNING_CHANCE : LIGHTNING_CHANCE)) {
			spawnLightning(fireball, 64);
		}
		CustomDragon.followUp(fireball, first ? FIRST_TIME_FOLLOW_UP_CHANCE : FOLLOW_UP_CHANCE, speed);
	}

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		if(!(e instanceof EnderDragon dragon)) {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}
		boolean first = CustomDragon.firstTime(dragon);

		String name = "<gold><bold>﴾ <red><bold>Superior Dragon<gold><bold> ﴿";
		double health = first ? FIRST_TIME_HEALTH : HEALTH;
		dragon.getAttribute(Attribute.MAX_HEALTH).setBaseValue(health);
		dragon.setHealth(health);
		dragon.getAttribute(Attribute.ARMOR).setBaseValue(first ? FIRST_TIME_ARMOR : ARMOR);
		CustomDragon.regenerate(dragon, first ? FIRST_TIME_REGEN_TICKS : REGEN_TICKS);
		CustomDragon.setFlySpeed(dragon, first ? FIRST_TIME_FLY_SPEED : FLY_SPEED);
		dragon.addScoreboardTag("SuperiorDragon");
		Bukkit.broadcast(Utils.msg("<red><bold>The SUPERIOR DRAGON has arrived to utterly destroy you!"));
		Bukkit.getLogger().info("The Superior Dragon has been summoned!");
		return name;
	}

	@Override
	public boolean whenDamaged(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		return true;
	}

	@Override
	public boolean whenDamaging(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		double bonus = CustomDragon.firstTime(damager) ? FIRST_TIME_BONUS_DAMAGE : BONUS_DAMAGE;
		data.onLanded = () -> CustomDamage.dealBonus(damagee, damager, bonus);
		return true;
	}
}
