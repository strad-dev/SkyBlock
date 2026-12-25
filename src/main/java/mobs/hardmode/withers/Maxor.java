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

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class Maxor implements CustomWither {
	private static final String name = "<gold><bold>﴾ <red><bold>Maxor<gold><bold> ﴿";
	/** Crystal hitbox is 2 tall and hovers 1 off the floor, so 3 clear. */
	private static final double CRYSTAL_CLEARANCE = 3.0;
	public static final double HEALTH = 300;
	public static final double HARD_HEALTH = 1500;
	private static final int[] CRYSTALS = {150};
	private static final int[] HARD_CRYSTALS = {1200, 600};
	private static final long GUARD_TICKS = 300;

	private static final Map<UUID, Integer> crystalsSpawned = new HashMap<>();

	private static int[] crystals(Entity wither) {
		return WitherLords.hard(wither) ? HARD_CRYSTALS : CRYSTALS;
	}

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		if(!(e instanceof Wither wither)) {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}
		boolean hard = WitherLords.hard(wither);

		//noinspection DuplicatedCode
		List<EntityType> immune = new ArrayList<>();
		immune.add(EntityType.WITHER_SKELETON);
		Utils.spawnTNT(wither, wither.getLocation(), 0, 32, 50, immune);
		Utils.playGlobalSound(Sound.ENTITY_WITHER_SPAWN);

		WitherLords.setup(wither, "Maxor", hard ? HARD_HEALTH : HEALTH, name);
		for(int crystal : crystals(wither)) wither.addScoreboardTag(crystal + "Crystal");
		crystalsSpawned.put(wither.getUniqueId(), 0);

		if(hard) Utils.scheduleTask(() -> spawnGuards(wither), GUARD_TICKS);

		return name;
	}

	private void spawnGuards(Wither wither) {
		if(!wither.isDead() && !wither.getScoreboardTags().contains("Dead")) {
			Utils.spawnGuards(wither, 2);
			Utils.scheduleTask(() -> spawnGuards(wither), GUARD_TICKS);
		}
	}

	private void spawnCrystal(Wither wither, int threshold) {
		wither.removeScoreboardTag(threshold + "Crystal");
		int index = crystalsSpawned.merge(wither.getUniqueId(), 1, Integer::sum);
		// NEAREST valid floor. The old top-down scan from y=319 put the crystal on the roof of an enclosed arena,
		// unreachable, so the fight never left its invulnerable phase.
		Location l = Utils.randomLocation(wither.getLocation(), 16, CRYSTAL_CLEARANCE);
		if(l.clone().subtract(0, 1, 0).getBlock().getType().isSolid()) {
			l.add(0, 1, 0);
			EnderCrystal crystal = (EnderCrystal) wither.getWorld().spawnEntity(l, EntityType.END_CRYSTAL);
			crystal.customName(Utils.msg("<red><bold>Energy Crystal"));
			crystal.addScoreboardTag("SkyblockBoss");
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
			if(index == 1) {
				Bukkit.broadcast(Utils.msg(name + "<red><bold>: HAHAHA!  GOOD LUCK GETTING AROUND MY TRICKS!"));
				Utils.scheduleTask(() -> {
					if(wither.getScoreboardTags().contains("Invulnerable") && crystalsSpawned.getOrDefault(wither.getUniqueId(), 0) == index) {
						Bukkit.broadcast(Utils.msg(name + "<red><bold>: ARE YOU REALLY THIS BAD?!  CAN YOU NOT SEE EXPLOSIVES AROUND YOU?!"));
					}
				}, 600L);
			} else {
				Bukkit.broadcast(Utils.msg(name + "<red><bold>: IF YOU FAIL ONCE, YOU SHOULD SIMPLY TRY AGAIN!"));
			}
			wither.setHealth(threshold);
			wither.addScoreboardTag("Invulnerable");
			Utils.scheduleTask(() -> wither.addScoreboardTag("InvulnerableReminder"), 60L);
			Bukkit.broadcast(Utils.msg("<yellow>An Energy Crystal has spawned!  Maybe it is useful?"));
			return;
		}
		// No floor (open void): randomLocation falls back to a bare Y, so skip the crystal and give the phase free.
		WitherLords.progress(wither);
		Bukkit.broadcast(Utils.msg("<red>Oops!  Unable to summon a crystal!  Take it for free."));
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
			if(damager instanceof Player p && p.getScoreboardTags().contains("HasCrystal")) {
				damagee.removeScoreboardTag("Invulnerable");
				damagee.removeScoreboardTag("InvulnerableReminder");
				Bukkit.broadcast(Utils.msg(name + "<red><bold>: OUCH!  HOW DID YOU FIGURE IT OUT???"));
				List<EntityType> immune = new ArrayList<>();
				immune.add(EntityType.WITHER_SKELETON);
				Utils.spawnTNT(damagee, damagee.getLocation(), 0, 8, 10, immune);
				p.removeScoreboardTag("HasCrystal");
				Utils.changeName(damagee);
			} else {
				if(!damagee.getScoreboardTags().contains("Dead")) {
					if(damager instanceof Player p) {
						p.showTitle(Title.title(Utils.msg("<red><bold>IMMUNE"), Utils.msg("<yellow>You cannot damage Maxor!"), Title.Times.times(Duration.ZERO, Duration.ofMillis(20L * 50L), Duration.ZERO)));
					}
					damagee.getWorld().playSound(damagee, Sound.BLOCK_ANVIL_PLACE, 0.5F, 0.5F);
				}
			}
			if(damagee.getScoreboardTags().contains("InvulnerableReminder") && !damagee.getScoreboardTags().contains("Dead")) {
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
				Bukkit.broadcast(Utils.msg(name + "<red><bold>: YOUR WEAK, PUNY ATTACKS CANNOT GET AROUND MY TRICKS!"));
				damagee.removeScoreboardTag("InvulnerableReminder");
			}
			return false;
		}
		for(int crystal : crystals(damagee)) {
			if(damagee.getScoreboardTags().contains(crystal + "Crystal") && hp - landed < crystal) {
				data.feedbackOnly = true;
				spawnCrystal((Wither) damagee, crystal);
				Utils.changeName(damagee);
				return false;
			}
		}
		if(hp - landed < 1) {
			data.feedbackOnly = true;
			boolean hard = WitherLords.hard(damagee);
			damagee.addScoreboardTag("Invulnerable");
			damagee.addScoreboardTag("Dead");
			damagee.setHealth(1.0);
			damagee.setSilent(true);
			damagee.setAI(false);
			Utils.changeName(damagee);
			WitherLords.progress(damagee);
			crystalsSpawned.remove(damagee.getUniqueId());
			Bukkit.broadcast(Utils.msg(name + "<red><bold>: HOW DID YOU DEFEAT ME?!?!?!"));
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
			WitherLords.dropStar(damagee, damager);
			damagee.remove();
			Utils.playGlobalSound(Sound.ENTITY_WITHER_DEATH);
			Utils.spawnTNT(damagee, damagee.getLocation(), 0, 32, 50, new ArrayList<>());
			Utils.scheduleTask(() -> {
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
				Bukkit.broadcast(Utils.msg(name + "<red><bold>: THIS IS ONLY THE BEGINNING!!!"));
			}, 40);
			Utils.scheduleTask(() -> {
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
				Bukkit.broadcast(Utils.msg("<gold><bold>﴾ <red><bold>Storm<gold><bold> ﴿<red><bold>: It seems that you have defeated my brother."));
			}, 100);
			Utils.scheduleTask(() -> {
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
				Bukkit.broadcast(Utils.msg("<gold><bold>﴾ <red><bold>Storm<gold><bold> ﴿<red><bold>: No worries, the party is just getting started!"));
			}, 140);
			Utils.scheduleTask(() -> WitherLords.spawnNext(damagee, damager, "Storm", hard), 160);
			return false;
		}
		return true;
	}

	@Override
	public boolean whenDamaging(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		return true;
	}

	@Override
	public void whenShootingSkull(WitherSkull skull) {

	}
}
