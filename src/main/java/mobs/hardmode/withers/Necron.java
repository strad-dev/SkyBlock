package mobs.hardmode.withers;

import listeners.CustomDamage;
import listeners.CustomMobs;
import listeners.DamageType;
import misc.DamageData;
import misc.Utils;
import mobs.withers.CustomWither;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static misc.Utils.teleport;

public class Necron implements CustomWither {
	private static final String name = "<gold><bold>﴾ <red><bold>Necron<gold><bold> ﴿";
	public static final double HEALTH = 300;
	public static final double HARD_HEALTH = 2400;
	private static final int[] FRENZIES = {200};
	private static final int[] HARD_FRENZIES = {1920, 600};
	private static final double FRENZY_DAMAGE = 20, FRENZY_STEP = 2.5;
	private static final double HARD_FRENZY_DAMAGE = 80, HARD_FRENZY_STEP = 10;
	private static final int HARD_TELEPORT_RADIUS = 8;

	private static int[] frenzies(Entity wither) {
		return WitherLords.hard(wither) ? HARD_FRENZIES : FRENZIES;
	}

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		if(!(e instanceof Wither wither)) {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}

		List<EntityType> immune = new ArrayList<>();
		immune.add(EntityType.WITHER_SKELETON);
		Utils.spawnTNT(wither, wither.getLocation(), 0, 32, 75, immune);
		wither.getWorld().playSound(wither.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0F, 1.0F);

		WitherLords.setup(wither, "Necron", WitherLords.hard(wither) ? HARD_HEALTH : HEALTH, name);
		for(int frenzy : frenzies(wither)) wither.addScoreboardTag(frenzy + "Frenzy");

		return name;
	}

	private void frenzy(Wither wither, int threshold, boolean first) {
		boolean hard = WitherLords.hard(wither);
		wither.addScoreboardTag("Invulnerable");
		wither.setAI(false);
		Bukkit.getOnlinePlayers().forEach(p -> p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0)));
		Player target = hard ? Utils.getNearestPlayer(wither, 128) : null;
		if(target != null) {
			teleport(wither, target.getLocation(), HARD_TELEPORT_RADIUS, false);
		} else {
			teleport(wither, 16, false);
		}
		double base = hard ? HARD_FRENZY_DAMAGE : FRENZY_DAMAGE;
		double step = hard ? HARD_FRENZY_STEP : FRENZY_STEP;
		for(int i = 0; i < 81; i += 20) {
			int seconds = i / 20;
			Utils.scheduleTask(() -> {
				Utils.playGlobalSound(Sound.ENTITY_GENERIC_EXPLODE, 1.0F, 0.5F);
				Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT, 2.0f, 0.67f);
				Utils.spawnTNT(wither, wither.getLocation(), 0, 8 + seconds, base + seconds * step, new ArrayList<>());
			}, i);
		}
		Utils.scheduleTask(() -> {
			wither.removeScoreboardTag("Invulnerable");
			wither.setAI(true);
		}, 80);

		wither.removeScoreboardTag(threshold + "Frenzy");
		Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
		if(first) {
			Bukkit.broadcast(Utils.msg(name + "<red><bold>: WITNESS MY RAW NUCLEAR POWER!"));
		} else {
			Bukkit.broadcast(Utils.msg(name + "<red><bold>: Sometimes when you have a problem, you just need to destroy it and start again!"));
		}
		wither.setHealth(threshold);
		WitherLords.progress(wither);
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
			if(damager instanceof Player p && !damagee.getScoreboardTags().contains("Dead")) {
				p.showTitle(Title.title(Utils.msg("<red><bold>IMMUNE"), Utils.msg("<yellow>You cannot damage Necron!"), Title.Times.times(Duration.ZERO, Duration.ofMillis(20L * 50L), Duration.ZERO)));
			}
			damagee.getWorld().playSound(damagee, Sound.BLOCK_ANVIL_PLACE, 0.5F, 0.5F);
			return false;
		}
		int[] frenzies = frenzies(damagee);
		for(int i = 0; i < frenzies.length; i++) {
			if(damagee.getScoreboardTags().contains(frenzies[i] + "Frenzy") && hp - landed < frenzies[i]) {
				data.feedbackOnly = true;
				frenzy((Wither) damagee, frenzies[i], i == 0);
				Utils.changeName(damagee);
				return false;
			}
		}
		if(hp - landed < 1) {
			data.feedbackOnly = true;
			damagee.addScoreboardTag("Invulnerable");
			damagee.addScoreboardTag("Dead");
			damagee.setHealth(1.0);
			damagee.setSilent(true);
			damagee.setAI(false);
			Utils.changeName(damagee);
			WitherLords.progress(damagee);
			WitherLords.dropStar(damagee, damager);
			if(WitherLords.hard(damagee)) {
				hardDeath(damagee, damager);
			} else {
				normalDeath(damagee, damager);
			}
			return false;
		}
		return true;
	}

	private void normalDeath(LivingEntity damagee, Entity damager) {
		Player p = WitherLords.killer(damagee, damager);
		int looting = WitherLords.lootingLevel(p);
		Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
		Bukkit.broadcast(Utils.msg(name + "<red><bold>: Decades of preparation gone..."));
		Utils.scheduleTask(() -> {
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
			Bukkit.broadcast(Utils.msg(name + "<red><bold>: I understand your words now, my master."));
		}, 40);
		Utils.scheduleTask(() -> {
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
			Bukkit.broadcast(Utils.msg(name + "<red><bold>: Our reign is well and truly over."));
		}, 80);
		org.bukkit.Location l = damagee.getLocation();
		Utils.scheduleTask(() -> {
			damagee.remove();
			Utils.playGlobalSound(Sound.ENTITY_WITHER_DEATH);
		}, 100);
		Utils.scheduleTask(() -> WitherLords.rollDrops(l, p, looting, false), 200);
	}

	private void hardDeath(LivingEntity damagee, Entity damager) {
		Bukkit.broadcast(Utils.msg(name + "<red><bold>: You have destroyed us... but you have not destroyed our forefather."));
		Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
		damagee.remove();
		Utils.playGlobalSound(Sound.ENTITY_WITHER_DEATH);
		Utils.spawnTNT(damagee, damagee.getLocation(), 0, 32, 75, new ArrayList<>());
		Utils.scheduleTask(() -> {
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT);
			Bukkit.broadcast(Utils.msg(name + "<red><bold>: He is a very powerful being.  If you wish to defeat Him, tread carefully."));
		}, 40);
		Utils.scheduleTask(() -> {
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT, 1.0F, 0.667F);
			Bukkit.broadcast(Utils.msg("<gold><bold>﴾ <red><bold><obfuscated>Wither-King</obfuscated><gold><bold> ﴿<red><bold>: Who dares wake me from my slumber?"));
		}, 100);
		Utils.scheduleTask(() -> {
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT, 1.0F, 0.667F);
			Bukkit.broadcast(Utils.msg("<gold><bold>﴾ <red><bold><obfuscated>Wither-King</obfuscated><gold><bold> ﴿<red><bold>: Foolish players!  You do not know who you are dealing with!"));
		}, 160);
		Utils.scheduleTask(() -> {
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT, 1.0F, 0.667F);
			Bukkit.broadcast(Utils.msg("<gold><bold>﴾ <red><bold><obfuscated>Wither-King</obfuscated><gold><bold> ﴿<red><bold>: I do not wish to fight, but you leave me no choice."));
		}, 220);
		Utils.scheduleTask(() -> {
			Utils.playGlobalSound(Sound.ENTITY_WITHER_AMBIENT, 1.0F, 0.667F);
			Bukkit.broadcast(Utils.msg("<gold><bold>﴾ <red><bold><obfuscated>Wither-King</obfuscated><gold><bold> ﴿<red><bold>: Prepare to meet your ultimate demise."));
		}, 280);
		Utils.scheduleTask(() -> WitherLords.spawnNext(damagee, damager, "WitherKing", true), 320);
	}

	@Override
	public boolean whenDamaging(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		data.onLanded = () -> CustomDamage.dealBonus(damagee, damager, 6);
		return true;
	}

	@Override
	public void whenShootingSkull(WitherSkull skull) {

	}
}
