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

public class Holy implements CustomDragon {
	public static final long REGEN_TICKS = 20;
	public static final long FIRST_TIME_REGEN_TICKS = 40;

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

		String name = "<gold><bold>﴾ <red><bold>Holy Dragon<gold><bold> ﴿";
		CustomDragon.regenerate(dragon, first ? FIRST_TIME_REGEN_TICKS : REGEN_TICKS);
		dragon.addScoreboardTag("HolyDragon");
		Bukkit.broadcast(Utils.msg("<red><bold>The HOLY DRAGON has arrived to cleanse the world of evil!"));
		Bukkit.getLogger().info("The Holy Dragon has been summoned!");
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
