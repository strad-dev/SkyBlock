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

public class Unstable implements CustomDragon {
	public static final double LIGHTNING_CHANCE = 0.5;
	public static final double FIRST_TIME_LIGHTNING_CHANCE = 1.0 / 3;

	@Override
	public void whenShootingFireball(DragonFireball fireball) {
		if(!(fireball.getShooter() instanceof EnderDragon dragon)) return;
		if(Random.of(fireball.getWorld()).nextDouble() < (CustomDragon.firstTime(dragon) ? FIRST_TIME_LIGHTNING_CHANCE : LIGHTNING_CHANCE)) {
			spawnLightning(fireball, 64);
		}
	}

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		if(!(e instanceof EnderDragon dragon)) {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}
		boolean first = CustomDragon.firstTime(dragon);

		String name = "<gold><bold>﴾ <red><bold>Unstable Dragon<gold><bold> ﴿";
		spawnLightning(dragon, 128);
		dragon.addScoreboardTag("UnstableDragon");
		Bukkit.broadcast(Utils.msg("<red><bold>The UNSTABLE DRAGON has arrived to cause chaos!"));
		Bukkit.getLogger().info("The Unstable Dragon has been summoned!");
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
