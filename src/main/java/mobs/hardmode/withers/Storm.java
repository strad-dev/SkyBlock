package mobs.hardmode.withers;

import listeners.CustomDamage;
import listeners.CustomMobs;
import listeners.DamageType;
import misc.DamageData;
import misc.Utils;
import mobs.withers.CustomWither;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.*;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static misc.Utils.teleport;

public class Storm implements CustomWither {
	private static final String name = "<gold><bold>﴾ <red><bold>Storm<gold><bold> ﴿";
	public static final double HEALTH = 300;
	public static final double HARD_HEALTH = 1800;
	public static final double SURVIVAL_2_HEALTH = 900;
	public static final double LIGHTNING_DAMAGE = 6;
	public static final double HARD_LIGHTNING_DAMAGE = 10;
	public static final double SKULL_DAMAGE = 12;
	public static final double HARD_SURVIVAL_1_SKULL_DAMAGE = 15;
	public static final double HARD_SURVIVAL_2_SKULL_DAMAGE = 20;
	public static final double EXPLOSION_DAMAGE = 100;
	public static final double HARD_EXPLOSION_DAMAGE = 350;
	public static final double HARD_SURVIVAL_2_EXPLOSION_DAMAGE = 500;
	private static final int SURVIVAL_TICKS = 300;
	private static final int HARD_SURVIVAL_TICKS = 400;

	private static double lightningDamage(Entity wither) {
		return WitherLords.hard(wither) ? HARD_LIGHTNING_DAMAGE : LIGHTNING_DAMAGE;
	}

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		if(!(e instanceof Wither wither)) {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}
		boolean hard = WitherLords.hard(wither);
		int survival = hard ? HARD_SURVIVAL_TICKS : SURVIVAL_TICKS;

		//noinspection DuplicatedCode
		List<EntityType> immune = new ArrayList<>();
		immune.add(EntityType.WITHER_SKELETON);
		Utils.spawnTNT(wither, wither.getLocation(), 0, 32, 50, immune);
		Utils.playGlobalSound(Sound.ENTITY_WITHER_SPAWN);

		WitherLords.setup(wither, "Storm", hard ? HARD_HEALTH : HEALTH, name);
		wither.setAI(false);
		wither.addScoreboardTag("Invulnerable");
		wither.addScoreboardTag("Survival1");
		if(hard) wither.addScoreboardTag("Survival2Trigger");

		if(hard) {
			spawnGuards(wither);
			spawnLightning(wither);
		} else {
			survivalGuards(wither, survival);
			survivalLightning(wither, survival);
		}
		for(int i = 0; i < survival; i += hard ? 10 : 15) {
			spamSkulls(wither, i);
		}
		Utils.scheduleTask(() -> {
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
			Bukkit.broadcast(Utils.msg(name + "<red><bold>: Are you enjoying the party?  I sure am while watching you suffer!"));
		}, 140);
		Utils.scheduleTask(() -> {
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
			Bukkit.broadcast(Utils.msg(name + "<red><bold>: When I'm not making lightning, I love creating explosions!"));
		}, survival - 120);
		for(int count = 5; count >= 1; count--) {
			int finalCount = count;
			Utils.scheduleTask(() -> Bukkit.getOnlinePlayers().forEach(p2 -> p2.showTitle(Title.title(Utils.msg("<red><bold>" + finalCount), Utils.msg("<yellow><bold>BOOM!"), Title.Times.times(Duration.ZERO, Duration.ofMillis(21L * 50L), Duration.ZERO)))), survival - count * 20L);
		}
		Utils.scheduleTask(() -> {
			Bukkit.getOnlinePlayers().forEach(p2 -> p2.showTitle(Title.title(Utils.msg("<red><bold>BOOM!"), Utils.msg(""), Title.Times.times(Duration.ZERO, Duration.ofMillis(21L * 50L), Duration.ZERO))));
			Utils.spawnTNT(wither, wither.getLocation(), 0, 64, hard ? HARD_EXPLOSION_DAMAGE : EXPLOSION_DAMAGE, immune);
			wither.removeScoreboardTag("Survival1");
			wither.removeScoreboardTag("Invulnerable");
			wither.setAI(true);
			if(!hard) {
				spawnGuards(wither);
				spawnLightning(wither);
			}
		}, survival);

		return name;
	}

	private void survivalGuards(Wither wither, int ticksLeft) {
		if(ticksLeft <= 0 || wither.isDead() || wither.getScoreboardTags().contains("Dead")) return;
		Utils.spawnGuards(wither, 1);
		Utils.scheduleTask(() -> survivalGuards(wither, ticksLeft - 60), 60);
	}

	private void survivalLightning(Wither wither, int ticksLeft) {
		if(ticksLeft <= 0 || wither.isDead() || wither.getScoreboardTags().contains("Dead")) return;
		CustomMobs.spawnLightning(wither, 24, LIGHTNING_DAMAGE);
		Utils.scheduleTask(() -> survivalLightning(wither, ticksLeft - 75), 75);
	}

	private void spawnGuards(Wither wither) {
		if(!wither.isDead() && !wither.getScoreboardTags().contains("Survival2") && !wither.getScoreboardTags().contains("Dead")) {
			if(wither.getScoreboardTags().contains("Survival1")) {
				Utils.spawnGuards(wither, 2);
				Utils.scheduleTask(() -> spawnGuards(wither), 100);
			} else {
				Utils.spawnGuards(wither, 2);
				Utils.scheduleTask(() -> spawnGuards(wither), 300);
			}
		}
	}

	private void spawnMoreGuards(Wither wither) {
		if(!wither.isDead() && !wither.getScoreboardTags().contains("Dead")) {
			if(wither.getScoreboardTags().contains("Survival2")) {
				Utils.spawnGuards(wither, 3);
				Utils.scheduleTask(() -> spawnMoreGuards(wither), 80);
			} else {
				Utils.spawnGuards(wither, 2);
				Utils.scheduleTask(() -> spawnMoreGuards(wither), 300);
			}
		}
	}

	private void spawnLightning(Wither wither) {
		if(!wither.isDead() && !wither.getScoreboardTags().contains("Survival2") && !wither.getScoreboardTags().contains("Dead")) {
			if(wither.getScoreboardTags().contains("Survival1")) {
				CustomMobs.spawnLightning(wither, 24, lightningDamage(wither));
				Utils.scheduleTask(() -> spawnLightning(wither), 65);
			} else {
				CustomMobs.spawnLightning(wither, 16, lightningDamage(wither));
				Utils.scheduleTask(() -> spawnLightning(wither), 200);
			}
		}
	}

	private void spawnMoreLightning(Wither wither) {
		if(!wither.isDead() && !wither.getScoreboardTags().contains("Dead")) {
			if(wither.getScoreboardTags().contains("Survival2")) {
				CustomMobs.spawnLightning(wither, 32, lightningDamage(wither));
				Utils.scheduleTask(() -> spawnMoreLightning(wither), 40);
			} else {
				CustomMobs.spawnLightning(wither, 16, lightningDamage(wither));
				Utils.scheduleTask(() -> spawnMoreLightning(wither), 200);
			}
		}
	}

	private static final double SKULL_SPEED = 0.4;

	private static void fireSkull(Wither wither, Location spawn, Vector dir) {
		Vector d = dir.clone().normalize();
		// A fireball follows its ACCELERATION; velocity alone is overridden each tick and the skull curved
		// back along the wither's facing. Set it in the spawn consumer, before the first tick. Tuned so
		// terminal speed stays ~SKULL_SPEED (drag ~0.95/tick).
		WitherSkull skull = wither.getWorld().spawn(spawn, WitherSkull.class, s -> {
			s.setShooter(wither);
			s.setAcceleration(d.clone().multiply(SKULL_SPEED * 0.05));
		});
		skull.setVelocity(d.clone().multiply(SKULL_SPEED));
	}

	private void spamSkulls(Wither wither, int i) {
		Utils.scheduleTask(() -> {
			if(!wither.isDead()) {
				Player p = Utils.getNearestPlayer(wither);
				Vector directionMain;
				Vector directionLeft;
				Vector directionRight;
				if(p != null && !p.isDead()) {
					directionMain = p.getLocation().toVector().subtract(wither.getLocation().toVector()).normalize();
					directionLeft = p.getLocation().toVector().subtract(wither.getLocation().add(1, 0, 0).toVector()).normalize();
					directionRight = p.getLocation().toVector().subtract(wither.getLocation().add(-1, 0, 0).toVector()).normalize();
				} else {
					directionMain = wither.getLocation().getDirection();
					directionLeft = wither.getLocation().add(1, 0, 0).getDirection();
					directionRight = wither.getLocation().add(-1, 0, 0).getDirection();
				}
				fireSkull(wither, wither.getLocation().add(0, 1.5, 0), directionMain);
				fireSkull(wither, wither.getLocation().add(1, 1.5, 0), directionLeft);
				fireSkull(wither, wither.getLocation().add(-1, 1.5, 0), directionRight);
				Utils.playGlobalSound(Sound.ENTITY_WITHER_SHOOT, 0.75f, 1.0f);
			}
		}, i);
	}

	@Override
	public boolean whenDamaged(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		double landed = CustomDamage.projectedDamage(damagee, damager, originalDamage, type, data);
		if(((Wither) damagee).getInvulnerableTicks() != 0 && type != DamageType.LETHAL_ABSOLUTE || type == DamageType.IFRAME_ENVIRONMENTAL) {
			return false;
		}

		CustomMobs.updateWitherLordFight(true);

		double hp = damagee.getHealth();

		if(damagee.getScoreboardTags().contains("Invulnerable")) {
			Utils.changeName(damagee);
			if(!damagee.getScoreboardTags().contains("Dead")) { // not while the corpse plays out
				if(damager instanceof Player p) {
					p.showTitle(Title.title(Utils.msg("<red><bold>IMMUNE"), Utils.msg("<yellow>You cannot damage Storm!"), Title.Times.times(Duration.ZERO, Duration.ofMillis(20L * 50L), Duration.ZERO)));
				}
				damagee.getWorld().playSound(damagee, Sound.BLOCK_ANVIL_PLACE, 0.5F, 0.5F);
			}
			return false;
		} else if(damagee.getScoreboardTags().contains("Survival2Trigger") && hp - landed < SURVIVAL_2_HEALTH) {
			data.feedbackOnly = true;
			damagee.setHealth(SURVIVAL_2_HEALTH);
			Utils.changeName(damagee);
			damagee.setAI(false);
			damagee.removeScoreboardTag("Survival2Trigger");
			damagee.addScoreboardTag("Survival2");
			damagee.addScoreboardTag("Invulnerable");
			teleport(damagee, 0, false);

			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
			Bukkit.broadcast(Utils.msg(name + "<red><bold>: You think you're funny?  Try surviving this!"));

			spawnMoreGuards((Wither) damagee);
			spawnMoreLightning((Wither) damagee);
			for(int i = 0; i < 400; i += 7) {
				spamSkulls((Wither) damagee, i);
			}
			Utils.scheduleTask(() -> {
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
				Bukkit.broadcast(Utils.msg(name + "<red><bold>: Still alive?  You won’t survive what’s coming!"));
			}, 160);
			Utils.scheduleTask(() -> {
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
				Bukkit.broadcast(Utils.msg(name + "<red><bold>: I wasn't giving my all in that last explosion.  Good luck getting past this one!"));
			}, 320);
			Utils.scheduleTask(() -> Bukkit.getOnlinePlayers().forEach(p2 -> p2.showTitle(Title.title(Utils.msg("<red><bold>3"), Utils.msg("<yellow><bold>BIGGER BOOM!"), Title.Times.times(Duration.ZERO, Duration.ofMillis(21L * 50L), Duration.ZERO)))), 340);
			Utils.scheduleTask(() -> Bukkit.getOnlinePlayers().forEach(p2 -> p2.showTitle(Title.title(Utils.msg("<red><bold>2"), Utils.msg("<yellow><bold>BIGGER BOOM!"), Title.Times.times(Duration.ZERO, Duration.ofMillis(21L * 50L), Duration.ZERO)))), 360);
			Utils.scheduleTask(() -> Bukkit.getOnlinePlayers().forEach(p2 -> p2.showTitle(Title.title(Utils.msg("<red><bold>1"), Utils.msg("<yellow><bold>BIGGER BOOM!"), Title.Times.times(Duration.ZERO, Duration.ofMillis(21L * 50L), Duration.ZERO)))), 380);
			Utils.scheduleTask(() -> {
				Bukkit.getOnlinePlayers().forEach(p2 -> p2.showTitle(Title.title(Utils.msg("<red><bold>BIGGER BOOM!"), Utils.msg(""), Title.Times.times(Duration.ZERO, Duration.ofMillis(21L * 50L), Duration.ZERO))));
				List<EntityType> immune = new ArrayList<>();
				immune.add(EntityType.WITHER_SKELETON);
				Utils.spawnTNT(damagee, damagee.getLocation(), 0, 64, HARD_SURVIVAL_2_EXPLOSION_DAMAGE, immune);
				damagee.removeScoreboardTag("Survival2");
				damagee.removeScoreboardTag("Invulnerable");
				damagee.setAI(true);
			}, 400);
			WitherLords.progress(damagee);
			return false;
		} else if(hp - landed < 1) {
			data.feedbackOnly = true;
			boolean hard = WitherLords.hard(damagee);
			damagee.addScoreboardTag("Invulnerable");
			damagee.addScoreboardTag("Dead");
			damagee.setHealth(1.0);
			damagee.setSilent(true);
			damagee.setAI(false);
			Utils.changeName(damagee);
			WitherLords.progress(damagee);
			Bukkit.broadcast(Utils.msg(name + "<red><bold>: I knew I should have prepared better."));
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
			WitherLords.dropStar(damagee, damager);
			damagee.remove();
			Utils.playGlobalSound(Sound.ENTITY_WITHER_DEATH);
			Utils.spawnTNT(damagee, damagee.getLocation(), 0, 32, 50, new ArrayList<>());
			Utils.scheduleTask(() -> {
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
				Bukkit.broadcast(Utils.msg(name + "<red><bold>: Have fun dealing with the others."));
			}, 40);
			Utils.scheduleTask(() -> {
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
				Bukkit.broadcast(Utils.msg("<gold><bold>﴾ <red><bold>Goldor<gold><bold> ﴿<red><bold>: I hear some vermin prowling around my territory."));
			}, 100);
			Utils.scheduleTask(() -> {
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
				Bukkit.broadcast(Utils.msg("<gold><bold>﴾ <red><bold>Goldor<gold><bold> ﴿<red><bold>: I hope you came prepared for a long fight!"));
			}, 140);
			Utils.scheduleTask(() -> WitherLords.spawnNext(damagee, damager, "Goldor", hard), 160);
			return false;
		}
		return true;
	}

	@Override
	public boolean whenDamaging(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		if(damagee instanceof Wither || damagee instanceof WitherSkeleton) {
			return false;
		}
		boolean hard = WitherLords.hard(damager);
		double lightning = lightningDamage(damager);
		data.onLanded = () -> {
			if(damager.getScoreboardTags().contains("Survival1")) {
				CustomDamage.dealBonus(damagee, damager, hard ? HARD_SURVIVAL_1_SKULL_DAMAGE : SKULL_DAMAGE);
			} else if(damager.getScoreboardTags().contains("Survival2")) {
				CustomDamage.dealBonus(damagee, damager, HARD_SURVIVAL_2_SKULL_DAMAGE);
			}
			CustomMobs.strikeBonus(damagee.getLocation(), lightning);
		};
		return true;
	}

	@Override
	public void whenShootingSkull(WitherSkull skull) {
	}
}
