package mobs.hardmode.enderDragons;

import listeners.CustomDamage;
import listeners.DamageType;
import misc.BossHitters;
import misc.DamageData;
import misc.Random;
import misc.Utils;
import mobs.enderDragons.CustomDragon;
import net.kyori.adventure.title.Title;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.craftbukkit.entity.CraftEnderDragon;
import org.bukkit.entity.*;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Set;

public class PrimalDragon implements CustomDragon {
	private static final String name = "<gold><bold>﴾ <red><bold>Primal Dragon<gold><bold> ﴿";
	private static Location FREEZE_LOCATION;
	private static PositionMoveRotation NMS_FREEZE_LOCATION;
	private static final Location[] PERCHED_TNT_RAIN_LOCATIONS = new Location[8];
	private static final int PERCH_MAX_DAMAGE = 50;
	private static final int SEARCH_RADIUS_SQUARED = 16384; // 128^2
	private static final int TRICK_RADIUS_SQUARED = 250000; // 500^2
	private static final double ZEALOT_HEIGHT = 2.9;        // enderman hitbox - fed to Utils.getNearestValidBlockYAt
	private static double perchedDamageAccumulated = 0;

	public static final double HEALTH = 2000;
	private static final int[] BREAKPOINTS = {1600, 1200, 800, 400};
	private static final int[] FORCED_PERCHES = {1800, 1400, 1000, 600, 200};
	private static final String[] PHASES = {"1600Trigger", "1200Trigger", "800Trigger", "400Trigger", "final"};
	private static final double[] EXPLOSION_DAMAGE = {100, 150, 200, 300, 400};
	private static final double[] RANGED_MULTIPLIER = {0.20, 0.16, 0.13, 0.10, 0.075};
	private static final double[] MAGIC_MULTIPLIER = {0.50, 0.40, 0.35, 0.30, 0.25};
	private static final double[] DEFAULT_MULTIPLIER = {0.80, 0.70, 0.60, 0.55, 0.50};
	private static final int[] FIREBALL_DELAY = {50, 40, 30, 20, 15};
	private static final int FINAL_PERCHED_FIREBALL_DELAY = 25;
	private static final double FINAL_FIREBALL_SPEED = -0.5;
	private static final int[] TNT_DELAY = {0, 40, 30, 20, 15};
	private static final int[] TNT_FUSE = {0, 20, 16, 12, 8};
	private static final double[] TNT_DAMAGE = {0, 30, 40, 50, 60};
	private static final double FINAL_PERCHED_TNT_DAMAGE = 45;
	private static final int EXTREME_TNT_DELAY = 30, EXTREME_TNT_PERCHED_DELAY = 40, EXTREME_TNT_FUSE = 10;
	private static final double EXTREME_TNT_DAMAGE = 45, EXTREME_TNT_PERCHED_DAMAGE = 35;
	private static final int[] ZEALOT_DELAY = {0, 0, 600, 400, 300};
	private static final int[] ZEALOTS = {0, 0, 2, 2, 3};
	private static final int[] BRUISERS = {0, 0, 0, 1, 1};
	private static final int SMACK_DELAY = 200, FINAL_SMACK_DELAY = 160;
	private static final double SMACK_VELOCITY = -1;
	private static final int FINAL_TRICK_FIRST = 200, FINAL_TRICK_DELAY = 600;

	@Override
	public void whenShootingFireball(DragonFireball fireball) {

	}

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		if(!(e instanceof EnderDragon dragon)) {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}

		FREEZE_LOCATION = new Location(dragon.getWorld(), 0.5, 70, 0.5);
		NMS_FREEZE_LOCATION = new PositionMoveRotation(new Vec3(0.5, 70, 0.5), // position
				Vec3.ZERO, // delta movement (we handle this separately)
				0, // yaw
				0  // pitch
		);
		double[][] perchedTntRainOffsets = {{3.5, 0.5}, {2.5, 2.5}, {0.5, 3.5}, {-1.5, 2.5}, {-2.5, 0.5}, {-1.5, -1.5}, {0.5, -2.5}, {2.5, -1.5}};
		for(int i = 0; i < perchedTntRainOffsets.length; i++) {
			Location l = new Location(dragon.getWorld(), perchedTntRainOffsets[i][0], 62, perchedTntRainOffsets[i][1]);
			Integer bedrock = highestBedrockY(l);
			if(bedrock != null) l.setY(bedrock + 1);
			PERCHED_TNT_RAIN_LOCATIONS[i] = l;
		}
		dragon.setPhase(EnderDragon.Phase.HOVER);
		dragon.getAttribute(Attribute.MAX_HEALTH).setBaseValue(HEALTH);
		dragon.setHealth(HEALTH);
		dragon.addScoreboardTag("PrimalDragon");
		dragon.addScoreboardTag("HardMode");
		dragon.addScoreboardTag("SkyblockBoss");
		dragon.addScoreboardTag("Invulnerable");
		for(int breakpoint : BREAKPOINTS) dragon.addScoreboardTag(breakpoint + "Trigger");
		for(int perch : FORCED_PERCHES) dragon.addScoreboardTag(perch + "Perch");
		dragon.setPersistent(true);
		dragon.setPersistenceRequired(true);
		dragon.setSilent(true);
		Bukkit.getLogger().info("The Primal Dragon has been summoned!");

		dragon.teleport(FREEZE_LOCATION);
		dialogue("For centuries, I have seen my kind be easily killed off one by one.");
		Utils.scheduleTask(() -> dialogue("Swords, bows, maces.  Even beds, somehow, have made quick work of them."), 60);
		Utils.scheduleTask(() -> dialogue("But it all ends here.  I have been slowly gaining power to avenge them."), 120);
		Utils.scheduleTask(() -> dialogue("You will never survive what's coming, and will finally pay the price!"), 180);
		Utils.scheduleTask(() -> {
			dragon.setAI(true);
			dragon.setSilent(false);
			dragon.removeScoreboardTag("Invulnerable");
			dragon.setPhase(EnderDragon.Phase.CIRCLING);
			Utils.spawnTNT(dragon, FREEZE_LOCATION, 0, 128, EXPLOSION_DAMAGE[0], new ArrayList<>());
			fireballSpam(dragon);
		}, 240);
		return name;
	}

	private static int phaseIndex(EnderDragon dragon) {
		for(int i = 0; i < BREAKPOINTS.length; i++) {
			if(dragon.getScoreboardTags().contains(BREAKPOINTS[i] + "Trigger")) return i;
		}
		return BREAKPOINTS.length;
	}

	@Override
	public boolean whenDamaged(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		EnderDragon dragon = (EnderDragon) damagee;
		double actualDamage = unfair(dragon, originalDamage, type, data);
		double hp = dragon.getHealth();
		if(dragon.getPhase().equals(EnderDragon.Phase.SEARCH_FOR_BREATH_ATTACK_TARGET) || dragon.getPhase().equals(EnderDragon.Phase.ROAR_BEFORE_ATTACK) || dragon.getPhase().equals(EnderDragon.Phase.BREATH_ATTACK)) {
			perchedDamageAccumulated += actualDamage;
			if(perchedDamageAccumulated >= PERCH_MAX_DAMAGE) {
				dragon.setPhase(EnderDragon.Phase.LEAVE_PORTAL);
				perchedDamageAccumulated = 0;
			}
		} else {
			perchedDamageAccumulated = 0;
		}
		if(dragon.getScoreboardTags().contains("Invulnerable") || dragon.getScoreboardTags().contains("Dead")) {
			if(damager instanceof Player p) {
				if(!dragon.getScoreboardTags().contains("Dead")) {
					p.showTitle(Title.title(Utils.msg("<red><bold>IMMUNE"), Utils.msg("<yellow>You cannot damage Primal Dragon!"), Title.Times.times(Duration.ZERO, Duration.ofMillis(20L * 50L), Duration.ZERO)));
				}
				damager.getWorld().playSound(damager, Sound.BLOCK_ANVIL_PLACE, 0.5F, 0.5F);
			}
			return false;
		}
		for(int i = 0; i < BREAKPOINTS.length; i++) {
			int breakpoint = BREAKPOINTS[i];
			if(dragon.getScoreboardTags().contains(breakpoint + "Trigger") && hp - actualDamage < breakpoint) {
				breakpoint(dragon, i);
				return false;
			}
		}
		if(hp - actualDamage <= 0) {
			Player p;
			if(damager instanceof Player p1) {
				p = p1;
			} else {
				p = Utils.getNearestPlayer(damagee);
			}

			Utils.playGlobalSound(Sound.UI_TOAST_CHALLENGE_COMPLETE);
			BossHitters.grant("skyblock:defeat_primal_dragon", dragon, p);

			dragon.addScoreboardTag("Dead");
			dialogue("Centuries of training down the drain...");
			Utils.scheduleTask(() -> dialogue("Your power is unmatched.  I commend you for that."), 60);
			Utils.scheduleTask(() -> dialogue("I hope you will stop killing my kind, but when has asking nicely ever worked?"), 120);
			return true;
		}
		for(int perch : FORCED_PERCHES) {
			if(dragon.getScoreboardTags().contains(perch + "Perch") && hp - actualDamage < perch) {
				dragon.removeScoreboardTag(perch + "Perch");
				dragon.setPhase(EnderDragon.Phase.FLY_TO_PORTAL);
				break;
			}
		}
		CustomDamage.calculateFinalDamage(dragon, damager, actualDamage, type, data);
		return false;
	}

	private static void breakpoint(EnderDragon dragon, int index) {
		int phase = index + 1;
		freezeDragon(dragon, BREAKPOINTS[index]);
		long resume = 120;
		switch(phase) {
			case 1 -> {
				dialogue("Still think it's easy?");
				Utils.scheduleTask(() -> dialogue("Good luck escaping my explosives!"), 60);
			}
			case 2 -> {
				dialogue("It seems that I cannot take you on alone.");
				Utils.scheduleTask(() -> dialogue("Fortunately, I have made a few friends here!"), 60);
			}
			case 3 -> {
				dialogue("I am amazed you survived that.");
				Utils.scheduleTask(() -> dialogue("But I'm getting impatient.  It's time to begin playing dirty."), 60);
			}
			default -> {
				dialogue("Enough!  I did not want to do this, but you leave me no choice!");
				Utils.scheduleTask(() -> dialogue("I have held back, hoping that you would see the error in your ways."), 60);
				Utils.scheduleTask(() -> dialogue("I was wrong.  Prepare to face my true power."), 120);
				Utils.scheduleTask(() -> dialogue("I present to you... my Final Trick."), 180);
				resume = 240;
			}
		}
		Utils.scheduleTask(() -> {
			dragon.removeScoreboardTag("Invulnerable");
			dragon.setAI(true);
			dragon.setPhase(EnderDragon.Phase.CIRCLING);
			Utils.spawnTNT(dragon, FREEZE_LOCATION, 0, 128, EXPLOSION_DAMAGE[phase], new ArrayList<>());
			fireballSpam(dragon);
			tntRain(dragon);
			if(phase >= 2) summonZealots(dragon);
			if(phase >= 3) smack(dragon);
			if(phase >= 4) {
				extremeTNTRainPlayer(dragon);
				Utils.scheduleTask(() -> theFinalTrick(dragon), FINAL_TRICK_FIRST);
			}
			dragon.setSilent(false);
		}, resume);
	}

	private static void freezeDragon(EnderDragon dragon, double newHealth) {
		if(newHealth > 0) {
			dragon.setHealth(newHealth);
		}
		Utils.changeName(dragon);

		dragon.setPhase(EnderDragon.Phase.HOVER);
		dragon.removeScoreboardTag((int) newHealth + "Trigger");
		dragon.addScoreboardTag("Invulnerable");
		dragon.setSilent(true);

		// Get NMS dragon entity
		net.minecraft.world.entity.boss.enderdragon.EnderDragon nmsDragon = ((CraftEnderDragon) dragon).getHandle();

		// 4. Stop all movement
		nmsDragon.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
		nmsDragon.setYRot(0);
		nmsDragon.setXRot(0);

		// 6. Teleport the dragon
		nmsDragon.teleportTo(FREEZE_LOCATION.getX(), FREEZE_LOCATION.getY(), FREEZE_LOCATION.getZ());

		// 7. Force client sync
		ClientboundTeleportEntityPacket packet = ClientboundTeleportEntityPacket.teleport(nmsDragon.getId(), NMS_FREEZE_LOCATION, Set.of(), false);
		Utils.broadcastPacket(packet);

		// 8. Update dragon parts to prevent desync
		net.minecraft.world.entity.boss.enderdragon.EnderDragonPart[] parts = nmsDragon.getSubEntities();
		for(EnderDragonPart part : parts) {
			part.setPos(FREEZE_LOCATION.getX(), FREEZE_LOCATION.getY(), FREEZE_LOCATION.getZ());
			ClientboundTeleportEntityPacket partPacket = ClientboundTeleportEntityPacket.teleport(part.getId(), NMS_FREEZE_LOCATION, Set.of(), false);
			Utils.broadcastPacket(partPacket);
		}
	}

	private static Integer highestBedrockY(Location l) {
		World world = l.getWorld();
		for(int y = world.getMaxHeight() - 1; y >= world.getMinHeight(); y--) {
			if(world.getBlockAt(l.getBlockX(), y, l.getBlockZ()).getType() == Material.BEDROCK) return y;
		}
		return null;
	}

	private static void dialogue(String message) {
		Bukkit.broadcast(Utils.msg(name + "<reset><red><bold>: " + message));
		Utils.playGlobalSound(Sound.ENTITY_ENDER_DRAGON_GROWL);
	}

	/**
	 * Calculates the damage the Dragon should take after being affected by the Unfair! ability
	 */
	private static double unfair(EnderDragon damagee, double originalDamage, DamageType type, DamageData data) {
		int phase = phaseIndex(damagee);
		if(data.isTermArrow || type == DamageType.RANGED_SPECIAL) {
			return originalDamage * RANGED_MULTIPLIER[phase];
		} else if(type == DamageType.PLAYER_MAGIC) {
			return originalDamage * MAGIC_MULTIPLIER[phase];
		} else {
			return originalDamage * DEFAULT_MULTIPLIER[phase];
		}
	}

	private static boolean stopped(EnderDragon dragon) {
		return dragon.getScoreboardTags().contains("Invulnerable") || dragon.isDead();
	}

	private static void fireballSpam(EnderDragon dragon) {
		if(stopped(dragon)) return;

		int phase = phaseIndex(dragon);
		boolean last = phase == PHASES.length - 1;
		int delay = last && !notPerching(dragon) ? FINAL_PERCHED_FIREBALL_DELAY : FIREBALL_DELAY[phase];

		Utils.scheduleTask(() -> {
			if(stopped(dragon) || phaseIndex(dragon) != phase) return;

			if(notPerching(dragon)) {
				shootFireballAtNearestPlayer(dragon);
			} else if(last) {
				dropFireballsOnAllPlayers(dragon);
			}
			fireballSpam(dragon);
		}, delay);
	}

	private static void shootFireballAtNearestPlayer(EnderDragon dragon) {
		Player p = Utils.getNearestPlayer(dragon, 128);
		if(p != null && p.getLocation().distanceSquared(dragon.getLocation()) < SEARCH_RADIUS_SQUARED) {
			Vector direction = p.getLocation().add(0, 1, 0).subtract(dragon.getLocation()).toVector().normalize();
			DragonFireball fireball = (DragonFireball) dragon.getWorld().spawnEntity(dragon.getLocation().add(direction.clone().multiply(5)), EntityType.DRAGON_FIREBALL);
			fireball.setVelocity(direction.clone().multiply(0.2));
			fireball.setDirection(direction);
			p.playSound(dragon, Sound.ENTITY_ENDER_DRAGON_SHOOT, 1.0f, 1.0f);
		}
	}

	private static void dropFireballsOnAllPlayers(EnderDragon dragon) {
		for(Player p : dragon.getWorld().getPlayers()) {
			if(p.getLocation().distanceSquared(dragon.getLocation()) < SEARCH_RADIUS_SQUARED) {
				DragonFireball fireball = (DragonFireball) dragon.getWorld().spawnEntity(p.getLocation().add(0, 20, 0), EntityType.DRAGON_FIREBALL);
				fireball.setDirection(new Vector(0, FINAL_FIREBALL_SPEED, 0));
				p.playSound(dragon, Sound.ENTITY_ENDER_DRAGON_SHOOT, 1.0f, 1.0f);
			}
		}
		for(Location l : PERCHED_TNT_RAIN_LOCATIONS) {
			DragonFireball fireball = (DragonFireball) dragon.getWorld().spawnEntity(l, EntityType.DRAGON_FIREBALL);
			fireball.setDirection(new Vector(0, FINAL_FIREBALL_SPEED, 0));
		}
	}

	private static void tntRain(EnderDragon dragon) {
		if(stopped(dragon)) return;

		int phase = phaseIndex(dragon);
		boolean last = phase == PHASES.length - 1;
		int fuse = TNT_FUSE[phase];

		Utils.scheduleTask(() -> {
			if(stopped(dragon) || phaseIndex(dragon) != phase) return;

			if(notPerching(dragon)) {
				// Flying TNT rain - drop it on the ground under the dragon
				Location l = dragon.getLocation();
				l.setY(Utils.getNearestValidBlockYAt(l, 1.0));
				Utils.spawnTNT(dragon, l, fuse, 8, TNT_DAMAGE[phase], new ArrayList<>());
			} else if(last) {
				// Perched TNT only in final phase
				for(Location l : PERCHED_TNT_RAIN_LOCATIONS) {
					Utils.spawnTNT(dragon, l, fuse, 4, FINAL_PERCHED_TNT_DAMAGE, new ArrayList<>());
				}
			}

			tntRain(dragon);
		}, TNT_DELAY[phase]);
	}

	private static void extremeTNTRainPlayer(EnderDragon dragon) {
		Utils.scheduleTask(() -> {
			if(!stopped(dragon)) {
				Player p = Utils.getNearestPlayer(dragon, 128);
				if(p != null && p.getLocation().distanceSquared(dragon.getLocation()) < SEARCH_RADIUS_SQUARED) {
					Utils.spawnTNT(dragon, p.getLocation(), EXTREME_TNT_FUSE, 6,
							notPerching(dragon) ? EXTREME_TNT_DAMAGE : EXTREME_TNT_PERCHED_DAMAGE, new ArrayList<>());
				}
				extremeTNTRainPlayer(dragon);
			}
		}, notPerching(dragon) ? EXTREME_TNT_DELAY : EXTREME_TNT_PERCHED_DELAY);
	}

	private static void summonZealots(EnderDragon dragon) {
		if(stopped(dragon)) return;
		int phase = phaseIndex(dragon);
		Utils.scheduleTask(() -> {
			if(stopped(dragon) || phaseIndex(dragon) != phase) return;
			spawnZealots(dragon, ZEALOTS[phase], BRUISERS[phase]);
			summonZealots(dragon);
		}, ZEALOT_DELAY[phase]);
	}

	private static void spawnZealots(EnderDragon dragon, int zealots, int bruisers) {
		Player p = Utils.getNearestPlayer(dragon, 128);
		Location spawnLoc;
		if(p != null && p.getLocation().distanceSquared(dragon.getLocation()) < SEARCH_RADIUS_SQUARED) {
			spawnLoc = Utils.randomLocation(p.getLocation(), 16, ZEALOT_HEIGHT);
		} else {
			spawnLoc = dragon.getLocation().clone();
			spawnLoc.setY(Utils.getNearestValidBlockYAt(spawnLoc, ZEALOT_HEIGHT));
		}
		for(int i = 0; i < zealots; i++) {
			Enderman enderman = (Enderman) dragon.getWorld().spawnEntity(spawnLoc, EntityType.ENDERMAN);
			enderman.setCanPickupItems(false);
			enderman.getAttribute(Attribute.MAX_HEALTH).setBaseValue(66.0);
			enderman.setHealth(66.0);
			enderman.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(15.0);
			enderman.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(0.4);
			Utils.setupBoss(enderman, p);
			Utils.changeName(enderman, "<gold><bold>﴾ <red><bold>Zealot<gold><bold> ﴿");
		}
		for(int i = 0; i < bruisers; i++) {
			Enderman enderman = (Enderman) dragon.getWorld().spawnEntity(spawnLoc, EntityType.ENDERMAN);
			enderman.setCanPickupItems(false);
			enderman.getAttribute(Attribute.MAX_HEALTH).setBaseValue(133.0);
			enderman.setHealth(133.0);
			enderman.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(25.0);
			enderman.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(0.5);
			Utils.setupBoss(enderman, p);
			Utils.changeName(enderman, "<gold><bold>﴾ <red><bold>Zealot Bruiser<gold><bold> ﴿");
		}
	}

	private static void smack(EnderDragon dragon) {
		if(stopped(dragon)) return;
		int phase = phaseIndex(dragon);
		Utils.scheduleTask(() -> {
			if(stopped(dragon) || phaseIndex(dragon) != phase) return;
			for(Player p : dragon.getWorld().getPlayers()) {
				if(!p.isGliding() || p.getLocation().distanceSquared(dragon.getLocation()) >= SEARCH_RADIUS_SQUARED) continue;
				Vector v = p.getVelocity();
				for(Firework rocket : p.getWorld().getEntitiesByClass(Firework.class)) {
					if(p.equals(rocket.getAttachedTo())) rocket.remove();
				}
				p.setGliding(false);
				p.setVelocity(new Vector(v.getX(), SMACK_VELOCITY, v.getZ()));
				p.playSound(p, Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 2.0F, 0.5F);
				p.playSound(p, Sound.ENTITY_ENDER_DRAGON_FLAP, 2.0F, 0.8F);
				p.showTitle(Title.title(Utils.msg(""), Utils.msg("<red><bold>SMACK!"), Title.Times.times(Duration.ZERO, Duration.ofMillis(20L * 50L), Duration.ZERO)));
			}
			smack(dragon);
		}, phase == PHASES.length - 1 ? FINAL_SMACK_DELAY : SMACK_DELAY);
	}

	private static void theFinalTrick(EnderDragon dragon) {
		if(!stopped(dragon)) {
			// Crystals hover 10-15 above the ground, so snap to the surface first and then lift off it.
			Location spawnLoc = Utils.randomLocation(new Location(dragon.getWorld(), 0, 64, 0), 24);
			spawnLoc.setY(spawnLoc.getY() + 10 + Random.of(dragon.getWorld()).nextInt(6));
			dragon.getWorld().spawnEntity(spawnLoc, EntityType.END_CRYSTAL);
			dragon.setHealth(dragon.getHealth() + 10);
			for(Player p2 : Bukkit.getOnlinePlayers()) {
				Location l = p2.getLocation();
				if(p2.getWorld().getEnvironment() != World.Environment.THE_END || l.getX() * l.getX() + l.getZ() * l.getZ() > TRICK_RADIUS_SQUARED) continue;
				p2.showTitle(Title.title(Utils.msg("<yellow><bold>IT'S A TRICK!"), Utils.msg("<red>?<gold>?<blue>?"), Title.Times.times(Duration.ZERO, Duration.ofMillis(40L * 50L), Duration.ZERO)));
				p2.playSound(p2, Sound.ENTITY_ARROW_HIT_PLAYER, 1.0f, 0.5f);
			}
			Utils.changeName(dragon);
			Utils.scheduleTask(() -> theFinalTrick(dragon), FINAL_TRICK_DELAY);
		}
	}

	private static boolean notPerching(EnderDragon dragon) {
		return !dragon.getPhase().equals(EnderDragon.Phase.LAND_ON_PORTAL) && !dragon.getPhase().equals(EnderDragon.Phase.SEARCH_FOR_BREATH_ATTACK_TARGET) && !dragon.getPhase().equals(EnderDragon.Phase.ROAR_BEFORE_ATTACK) && !dragon.getPhase().equals(EnderDragon.Phase.BREATH_ATTACK);
	}

	@Override
	public boolean whenDamaging(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		return true;
	}
}
