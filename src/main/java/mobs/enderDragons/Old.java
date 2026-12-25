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

public class Old implements CustomDragon {
	public static final double HEALTH = 300;
	public static final double FIRST_TIME_HEALTH = 250;

	@Override
	public void whenShootingFireball(DragonFireball fireball) {

	}

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		if(!(e instanceof EnderDragon dragon)) {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}
		boolean first = CustomDragon.firstTime(dragon);

		String name = "<gold><bold>﴾ <red><bold>Old Dragon<gold><bold> ﴿";
		double health = first ? FIRST_TIME_HEALTH : HEALTH;
		dragon.getAttribute(Attribute.MAX_HEALTH).setBaseValue(health);
		dragon.setHealth(health);
		dragon.addScoreboardTag("OldDragon");
		Bukkit.broadcast(Utils.msg("<red><bold>The OLD DRAGON has arrived for one last battle!"));
		Bukkit.getLogger().info("The Old Dragon has been summoned!");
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
