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

public class Young implements CustomDragon {
	public static final double FLY_SPEED = 2;
	public static final double FIRST_TIME_FLY_SPEED = 1.5;
	public static final double FIREBALL_SPEED = 3;
	public static final double FIRST_TIME_FIREBALL_SPEED = 2;

	@Override
	public void whenShootingFireball(DragonFireball fireball) {
		if(!(fireball.getShooter() instanceof EnderDragon dragon)) return;
		CustomDragon.speedUp(fireball, CustomDragon.firstTime(dragon) ? FIRST_TIME_FIREBALL_SPEED : FIREBALL_SPEED);
	}

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		if(!(e instanceof EnderDragon dragon)) {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}
		boolean first = CustomDragon.firstTime(dragon);

		String name = "<gold><bold>﴾ <red><bold>Young Dragon<gold><bold> ﴿";
		CustomDragon.setFlySpeed(dragon, first ? FIRST_TIME_FLY_SPEED : FLY_SPEED);
		dragon.addScoreboardTag("YoungDragon");
		Bukkit.broadcast(Utils.msg("<red><bold>The YOUNG DRAGON has arrived to destroy nons 1 second faster!"));
		Bukkit.getLogger().info("The Young Dragon has been summoned!");
		return name;
	}

	@Override
	public boolean whenDamaged(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		return true;
	}

	@Override
	public boolean whenDamaging(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {

		return true;
	}
}
