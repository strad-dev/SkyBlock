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

public class Wise implements CustomDragon {
	public static final double FOLLOW_UP_CHANCE = 1;
	public static final double FIRST_TIME_FOLLOW_UP_CHANCE = 0.5;

	@Override
	public void whenShootingFireball(DragonFireball fireball) {
		if(!(fireball.getShooter() instanceof EnderDragon dragon)) return;
		CustomDragon.followUp(fireball, CustomDragon.firstTime(dragon) ? FIRST_TIME_FOLLOW_UP_CHANCE : FOLLOW_UP_CHANCE, 1);
	}

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		if(!(e instanceof EnderDragon dragon)) {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}
		boolean first = CustomDragon.firstTime(dragon);

		String name = "<gold><bold>﴾ <red><bold>Wise Dragon<gold><bold> ﴿";

		dragon.addScoreboardTag("WiseDragon");
		Bukkit.broadcast(Utils.msg("<red><bold>The WISE DRAGON has arrived to destroy you using smart tactics!"));
		Bukkit.getLogger().info("The Wise Dragon has been summoned!");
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
