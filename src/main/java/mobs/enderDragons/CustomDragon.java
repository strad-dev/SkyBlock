package mobs.enderDragons;

import listeners.CustomDamage;
import misc.Plugin;
import misc.Random;
import misc.Utils;
import mobs.CustomMob;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.boss.DragonBattle;
import org.bukkit.craftbukkit.entity.CraftEnderDragon;
import org.bukkit.entity.DragonFireball;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

public interface CustomDragon extends CustomMob {
	String FIRST_TIME = "FirstTime";
	String FOLLOW_UP = "FollowUp";
	double SUPERIOR_CHANCE = 0.05;
	long FOLLOW_UP_DELAY = 40;

	static CustomDragon spawnRandom(World world) {
		Random random = Random.of(world);
		if(random.nextDouble() < SUPERIOR_CHANCE) {
			return new Superior();
		}
		return switch(random.nextInt(7)) {
			case 0 -> new Unstable();
			case 1 -> new Strong();
			case 2 -> new Holy();
			case 3 -> new Protector();
			case 4 -> new Young();
			case 5 -> new Old();
			default -> new Wise();
		};
	}

	static boolean isFirstDragon(World world) {
		DragonBattle battle = world.getEnderDragonBattle();
		return battle != null && !battle.hasBeenPreviouslyKilled();
	}

	static boolean firstTime(Entity dragon) {
		return dragon.getScoreboardTags().contains(FIRST_TIME);
	}

	static NamespacedKey flySpeedKey() {
		return new NamespacedKey(Plugin.getInstance(), "fly_speed");
	}

	static void setFlySpeed(EnderDragon dragon, double multiplier) {
		dragon.getPersistentDataContainer().set(flySpeedKey(), PersistentDataType.DOUBLE, multiplier);
	}

	static double flySpeed(EnderDragon dragon) {
		Double speed = dragon.getPersistentDataContainer().get(flySpeedKey(), PersistentDataType.DOUBLE);
		return speed == null ? 1 : speed;
	}

	static void speedUp(DragonFireball fireball, double multiplier) {
		if(multiplier == 1) return;
		fireball.setAcceleration(fireball.getAcceleration().multiply(multiplier));
		fireball.setVelocity(fireball.getVelocity().multiply(multiplier));
	}

	static void regenerate(EnderDragon dragon, long ticksPerHp) {
		Utils.scheduleTask(() -> {
			if(!dragon.isValid() || dragon.isDead() || CustomDamage.isDyingDragon(dragon)) return;
			double max = dragon.getAttribute(Attribute.MAX_HEALTH).getValue();
			if(dragon.getHealth() < max) {
				dragon.setHealth(Math.min(max, dragon.getHealth() + 1));
				Utils.changeName(dragon);
			}
			regenerate(dragon, ticksPerHp);
		}, ticksPerHp);
	}

	static void followUp(DragonFireball original, double chance, double speed) {
		if(original.getScoreboardTags().contains(FOLLOW_UP) || !(original.getShooter() instanceof EnderDragon dragon)) return;
		if(Random.of(original.getWorld()).nextDouble() >= chance) return;
		Vector fallback = original.getAcceleration().clone();
		Utils.scheduleTask(() -> {
			if(!dragon.isValid() || dragon.isDead() || CustomDamage.isDyingDragon(dragon)) return;
			net.minecraft.world.entity.boss.enderdragon.EnderDragon nms = ((CraftEnderDragon) dragon).getHandle();
			Location head = new Location(dragon.getWorld(), nms.head.getX(), nms.head.getY(0.5) + 0.5, nms.head.getZ());
			Player target = Utils.getNearestPlayer(dragon, 128);
			Vector dir = target != null ? target.getEyeLocation().toVector().subtract(head.toVector()) : fallback;
			if(dir.lengthSquared() < 1.0E-7) return;
			dir.normalize();
			Location spawn = head.add(dir.clone().multiply(2));
			dragon.getWorld().spawn(spawn, DragonFireball.class, f -> {
				f.addScoreboardTag(FOLLOW_UP);
				f.setShooter(dragon);
				f.setAcceleration(dir.clone().multiply(0.1 * speed));
				f.setVelocity(dir.clone().multiply(0.1 * speed));
			});
			dragon.getWorld().playSound(head, org.bukkit.Sound.ENTITY_ENDER_DRAGON_SHOOT, 2.0F, 1.0F);
		}, FOLLOW_UP_DELAY);
	}

	void whenShootingFireball(DragonFireball fireball);
}
