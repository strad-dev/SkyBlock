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

public class Strong implements CustomDragon {
	public static final double BONUS_DAMAGE = 4;
	public static final double FIRST_TIME_BONUS_DAMAGE = 3;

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

		String name = "<gold><bold>﴾ <red><bold>Strong Dragon<gold><bold> ﴿";

		dragon.addScoreboardTag("StrongDragon");
		Bukkit.broadcast(Utils.msg("<red><bold>The STRONG DRAGON has arrived to pulverize you!"));
		Bukkit.getLogger().info("The Strong Dragon has been summoned!");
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
