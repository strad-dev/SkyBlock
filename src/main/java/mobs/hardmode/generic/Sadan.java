package mobs.hardmode.generic;

import listeners.CustomDamage;
import listeners.DamageType;
import misc.BossBarManager;
import misc.DamageData;
import misc.Utils;
import mobs.CustomMob;
import net.kyori.adventure.util.TriState;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.List;

public class Sadan implements CustomMob {
	private static final String name = "<gold><bold>﴾ <red><bold>Sadan<gold><bold> ﴿";
	// Hitbox heights for Utils.getNearestValidBlockYAt. SCALE is applied after spawn, so scaled heights go here.
	private static final double TERRACOTTA_HEIGHT = 1.95;    // husk
	private static final double GOLEM_HEIGHT = 2.7;
	private static final double GIANT_HEIGHT = 1.95 * 6.0;   // zombie at SCALE 6

	public record Stats(int terracottaBase, int terracottaPerPlayer, double terracottaHealth, double terracottaDamage,
			double terracottaSpeed, int golemBase, int golemPerPlayer, double golemHealth, double golemDamage,
			double golemSpeed, double giantHealth, double giantDamage, double giantSpeed, double diamondGiantDamage,
			double bigfootDamage, double lasrDamage, double sadanHealth, double sadanDamage, double sadanSpeed,
			double swordSwingDamage, double groundSlamDamage, double laserEyesDamage, boolean doubleAnvilRain) {}

	public static final Stats NORMAL = new Stats(8, 2, 100, 15, 0.4, 4, 0, 150, 25, 0.4,
			200, 25, 0.5, 35, 25, 4, 400, 39, 0.6, 45, 35, 6, false);
	public static final Stats HARD = new Stats(16, 4, 500, 40, 0.5, 5, 1, 800, 60, 0.5,
			1200, 60, 0.6, 90, 70, 8, 3000, 94, 0.75, 120, 90, 11, true);

	private final boolean hard;

	public Sadan(boolean hard) {
		this.hard = hard;
	}

	private static Stats stats(Entity sadan) {
		return sadan.getScoreboardTags().contains("HardMode") ? HARD : NORMAL;
	}

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		if(!(e instanceof Zombie zombie)) {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}

		zombie.getEquipment().clear();
		zombie.setAdult();
		zombie.eject();
		double health = (hard ? HARD : NORMAL).sadanHealth();
		zombie.getAttribute(Attribute.MAX_HEALTH).setBaseValue(health);
		zombie.setHealth(health);
		zombie.getAttribute(Attribute.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
		zombie.getAttribute(Attribute.SCALE).setBaseValue(0.625);
		Utils.setupBoss(zombie, p, "DummySadan", "Invulnerable");
		if(hard) zombie.addScoreboardTag("HardMode");
		zombie.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, -1, 255));
		Bukkit.getLogger().info(p.getName() + " has initiated the " + (hard ? "Hard Mode " : "") + "Sadan fight!");
		zombie.setAI(false);
		zombie.setSilent(true);
		BossBarManager.createBossBar(zombie, BarColor.RED, BarStyle.SOLID);

		sendChatMessage("So you have decided to awaken my true form... now you wish to defy me?");
		Utils.scheduleTask(() -> sendChatMessage("The audacity!  I have been the ruler of this world for a hundred years!"), 60);
		Utils.scheduleTask(() -> sendChatMessage("I am the bridge between this realm and the world below!  You shall not pass!"), 120);
		Utils.scheduleTask(() -> {
			sendChatMessage("My Terracotta Army is using some of the finest souls: old warriors and wizards!");
			spawnSwarmMobs(zombie);
		}, 180);

		antiFire(zombie);
		return name;
	}

	private static void antiFire(Zombie sadan) {
		if(!sadan.isDead()) {
			sadan.setVisualFire(TriState.FALSE);
			sadan.setFireTicks(0);
			Utils.scheduleTask(() ->  antiFire(sadan), 1);
		}
	}

	private static void spawnSwarmMobs(Zombie sadan) {
		Stats stats = stats(sadan);
		List<Entity> players = sadan.getNearbyEntities(64, 64, 64).stream().filter(e -> e instanceof Player).toList();
		List<Husk> terracottas = new ArrayList<>();
		List<IronGolem> golems = new ArrayList<>();

		int terracottaCount = stats.terracottaBase() + players.size() * stats.terracottaPerPlayer();
		int golemCount = stats.golemBase() + players.size() * stats.golemPerPlayer();

		if(players.isEmpty()) {
			// Everything piles onto one spot, so make room for the tallest of them (the golems).
			Location l = sadan.getLocation();
			l.setY(Utils.getNearestValidBlockYAt(l, GOLEM_HEIGHT));
			for(int i = 0; i < terracottaCount; i++) {
				terracottas.add(spawnTerracotta(l, stats));
			}

			for(int i = 0; i < golemCount; i++) {
				golems.add(spawnGolem(l, stats));
			}
		} else {
			int index = 0;
			for(int i = 0; i < terracottaCount; i++) {
				Location l = Utils.randomLocation(players.get(index).getLocation(), 8, TERRACOTTA_HEIGHT);
				terracottas.add(spawnTerracotta(l, stats));
				index = (index + 1) % players.size();
			}
			index = 0;
			for(int i = 0; i < golemCount; i++) {
				Location l = Utils.randomLocation(players.get(index).getLocation(), 8, GOLEM_HEIGHT);
				golems.add(spawnGolem(l, stats));
				index = (index + 1) % players.size();
			}
		}

		Utils.playGlobalSound(Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 2.0F, 2.0F);
		double maxHealth = terracottas.size() * stats.terracottaHealth() + golems.size() * stats.golemHealth();
		sadan.getAttribute(Attribute.MAX_HEALTH).setBaseValue(maxHealth);
		sadan.setHealth(maxHealth);
		Utils.changeName(sadan);
		updateHealthSwarm(sadan, terracottas, golems, 0);
	}

	private static Husk spawnTerracotta(Location l, Stats stats) {
		Husk terracotta = (Husk) l.getWorld().spawnEntity(l, EntityType.HUSK);
		terracotta.setCanPickupItems(false);
		terracotta.setAdult();
		terracotta.eject();

		EntityEquipment equipment = terracotta.getEquipment();
		equipment.clear();
		equipment.setItemInMainHand(new ItemStack(Material.POPPY));

		terracotta.getAttribute(Attribute.MAX_HEALTH).setBaseValue(stats.terracottaHealth());
		terracotta.setHealth(stats.terracottaHealth());
		Utils.changeName(terracotta, "<gold><bold>﴾ <red><bold>Terracotta<gold><bold> ﴿");
		terracotta.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(stats.terracottaDamage());
		terracotta.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(stats.terracottaSpeed());
		Utils.setupBoss(terracotta, Utils.getNearestPlayer(terracotta), "Terracotta");
		if(stats == HARD) terracotta.addScoreboardTag("HardMode");

		return terracotta;
	}

	private static IronGolem spawnGolem(Location l, Stats stats) {
		IronGolem ironGolem = (IronGolem) l.getWorld().spawnEntity(l, EntityType.IRON_GOLEM);
		ironGolem.setCanPickupItems(false);

		EntityEquipment equipment = ironGolem.getEquipment();
		equipment.setItemInMainHand(new ItemStack(Material.POPPY));

		ironGolem.getAttribute(Attribute.MAX_HEALTH).setBaseValue(stats.golemHealth());
		ironGolem.setHealth(stats.golemHealth());
		Utils.changeName(ironGolem, "<gold><bold>﴾ <red><bold>Woke Golem<gold><bold> ﴿");
		ironGolem.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(stats.golemDamage());
		ironGolem.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(stats.golemSpeed());
		Utils.setupBoss(ironGolem, Utils.getNearestPlayer(ironGolem), "WokeGolem");
		if(stats == HARD) ironGolem.addScoreboardTag("HardMode");

		return ironGolem;
	}

	private static void updateHealthSwarm(Zombie sadan, List<Husk> terracottas, List<IronGolem> golems, int dead) {
		if(dead >= terracottas.size() + golems.size()) {
			sendChatMessage("ENOUGH!");
			sadan.setHealth(1.0);
			Utils.changeName(sadan);
			Utils.scheduleTask(() -> sendChatMessage("My giants!  Unleashed!"), 60);
			Utils.scheduleTask(() -> spawnGiants(sadan), 120);
		} else {
			double currentHP = 0;
			dead = 0;
			for(Husk terracotta : terracottas) {
				if(terracotta.getHealth() <= 0 || terracotta.isDead()) {
					dead++;
				} else {
					currentHP += terracotta.getHealth();
					leashToSadan(terracotta, sadan);
				}
			}
			for(IronGolem golem : golems) {
				if(golem.getHealth() <= 0 || golem.isDead()) {
					dead++;
				} else {
					currentHP += golem.getHealth();
					leashToSadan(golem, sadan);
				}
			}
			sadan.setHealth(Math.max(1, Math.min(currentHP, sadan.getAttribute(Attribute.MAX_HEALTH).getValue())));
			Utils.changeName(sadan);
			int finalDead = dead;
			Utils.scheduleTask(() -> updateHealthSwarm(sadan, terracottas, golems, finalDead), 1);
		}
	}

	private static void spawnGiants(Zombie sadan) {
		Stats stats = stats(sadan);
		List<Zombie> giants = new ArrayList<>();

		for(int i = 0; i < 4; i++) {
			Zombie giant = spawnGiant(sadan, stats);
			giants.add(giant);
			switch(i) {
				case 0 -> Utils.scheduleTask(() -> jollyPinkGiant(giant, false), 80);
				case 1 -> Utils.scheduleTask(() -> diamondGiant(giant, false), 160);
				case 2 -> Utils.scheduleTask(() -> bigfoot(giant, false), 240);
				case 3 -> Utils.scheduleTask(() -> lasr(giant, false), 320);
			}
		}
		double maxHealth = giants.size() * stats.giantHealth();
		sadan.getAttribute(Attribute.MAX_HEALTH).setBaseValue(maxHealth);
		sadan.setHealth(maxHealth);
		Utils.changeName(sadan);
		Utils.playGlobalSound(Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 2.0F, 2.0F);
		updateHealthGiants(sadan, giants, 0);
	}

	private static Zombie spawnGiant(Zombie sadan, Stats stats) {
		Zombie zombie = (Zombie) sadan.getWorld().spawnEntity(Utils.randomLocation(sadan.getLocation(), 12, GIANT_HEIGHT), EntityType.ZOMBIE);
		zombie.setCanPickupItems(false);
		zombie.setAdult();
		zombie.eject();

		EntityEquipment equipment = zombie.getEquipment();
		equipment.clear();
		equipment.setItem(EquipmentSlot.HEAD, setArmorColor(new ItemStack(Material.LEATHER_HELMET)));
		equipment.setItem(EquipmentSlot.CHEST, setArmorColor(new ItemStack(Material.LEATHER_CHESTPLATE)));
		equipment.setItem(EquipmentSlot.LEGS, setArmorColor(new ItemStack(Material.LEATHER_LEGGINGS)));
		equipment.setItem(EquipmentSlot.FEET, setArmorColor(new ItemStack(Material.LEATHER_BOOTS)));
		equipment.setHelmetDropChance(0);
		equipment.setChestplateDropChance(0);
		equipment.setLeggingsDropChance(0);
		equipment.setBootsDropChance(0);

		zombie.getAttribute(Attribute.MAX_HEALTH).setBaseValue(stats.giantHealth());
		zombie.setHealth(stats.giantHealth());
		Utils.changeName(zombie, "<gold><bold>﴾ <red><bold>Mutant Giant<gold><bold> ﴿");
		zombie.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(stats.giantDamage());
		zombie.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(stats.giantSpeed());
		zombie.getAttribute(Attribute.ARMOR).setBaseValue(-7.0);
		zombie.getAttribute(Attribute.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
		zombie.getAttribute(Attribute.SCALE).setBaseValue(6.0);
		Utils.setupBoss(zombie, Utils.getNearestPlayer(zombie), "MutantGiant");
		if(stats == HARD) zombie.addScoreboardTag("HardMode");

		return zombie;
	}

	private static void jollyPinkGiant(Zombie giant, boolean finalPhase) {
		if(!giant.isDead()) {
			boolean doubleLayer = finalPhase && stats(giant).doubleAnvilRain();
			Player p = Utils.getNearestPlayer(giant, 64);
			if(p != null) {
				Block b = p.getLocation().getBlock();
				int x = b.getX() - (finalPhase ? 3 : 2);
				int y = b.getY() + 21;
				int z = b.getZ() - (finalPhase ? 3 : 2);

				for(int i = x; i < x + (finalPhase ? 7 : 5); i++) {
					for(int j = z; j < z + (finalPhase ? 7 : 5); j++) {
						Block temp = p.getWorld().getBlockAt(i, y, j);
						Utils.spawnAnvil(temp.getLocation());
						if(doubleLayer) {
							Utils.spawnAnvil(temp.getRelative(0, 21, 0).getLocation());
						}
					}
				}
				p.playSound(p, Sound.BLOCK_ANVIL_PLACE, 1.0F, 1.0F);
			}
			Utils.scheduleTask(() -> jollyPinkGiant(giant, finalPhase), finalPhase ? 200 : 320);
		}
	}

	private static void diamondGiant(Zombie giant, boolean finalPhase) {
		if(!giant.isDead()) {
			Stats stats = stats(giant);
			Player p = Utils.getNearestPlayer(giant, 64);
			if(p != null) {
				p.playSound(p, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.0F, 1.0F);
				giant.swingMainHand();
				CustomDamage.customMobs(p, giant, finalPhase ? stats.swordSwingDamage() : stats.diamondGiantDamage(), DamageType.MELEE);
			}
			Utils.scheduleTask(() -> diamondGiant(giant, finalPhase), finalPhase ? 200 : 320);
		}
	}

	private static void bigfoot(Zombie giant, boolean finalPhase) {
		if(!giant.isDead()) {
			Stats stats = stats(giant);
			Utils.applyToAllNearbyPlayers(giant, 64, p -> {
				Location l = p.getLocation();
				l.setY(l.getY() - 1);
				p.teleport(l);
				CustomDamage.customMobs(p, giant, finalPhase ? stats.groundSlamDamage() : stats.bigfootDamage(), DamageType.PLAYER_MAGIC);
			});
			Utils.playGlobalSound(Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 1.0F, 2.0F);
			Utils.scheduleTask(() -> bigfoot(giant, finalPhase), finalPhase ? 200 : 320);
		}
	}

	private static void lasr(Zombie giant, boolean finalPhase) {
		// Giants Phase: Every 10 ticks for 80 ticks (9 total procs)
		// Sadan Phase: Every 5 ticks for 40 ticks (9 total procs)
		if(!giant.isDead()) {
			Stats stats = stats(giant);
			double damage = finalPhase ? stats.laserEyesDamage() : stats.lasrDamage();
			for(int i = 0; i <= (finalPhase ? 40 : 80); i += (finalPhase ? 5 : 10)) {
				Utils.scheduleTask(() -> {
					Utils.shootBeam(giant, Utils.getNearestPlayer(giant, 64), Color.RED, 64, 1, damage);
					Utils.playGlobalSound(Sound.ENTITY_GUARDIAN_DEATH, 1.0F, 2.0F);
				}, i);
			}
			Utils.scheduleTask(() -> lasr(giant, finalPhase), finalPhase ? 200 : 320);
		}
	}

	private static void updateHealthGiants(Zombie sadan, List<Zombie> giants, int dead) {
		if(dead >= giants.size()) {
			Stats stats = stats(sadan);
			ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
			sword.addEnchantment(Enchantment.KNOCKBACK, 2);

			EntityEquipment equipment = sadan.getEquipment();
			equipment.setItemInMainHand(sword);
			equipment.setItem(EquipmentSlot.HEAD, setArmorColor(new ItemStack(Material.LEATHER_HELMET)));
			equipment.setItem(EquipmentSlot.CHEST, setArmorColor(new ItemStack(Material.LEATHER_CHESTPLATE)));
			equipment.setItem(EquipmentSlot.LEGS, setArmorColor(new ItemStack(Material.LEATHER_LEGGINGS)));
			equipment.setItem(EquipmentSlot.FEET, setArmorColor(new ItemStack(Material.LEATHER_BOOTS)));
			equipment.setItemInMainHandDropChance(0);
			equipment.setHelmetDropChance(0);
			equipment.setChestplateDropChance(0);
			equipment.setLeggingsDropChance(0);
			equipment.setBootsDropChance(0);

			sadan.getAttribute(Attribute.MAX_HEALTH).setBaseValue(stats.sadanHealth());
			sadan.setHealth(stats.sadanHealth());
			sadan.getAttribute(Attribute.ARMOR).setBaseValue(-7.0);
			sadan.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(stats.sadanDamage());
			sadan.getAttribute(Attribute.SCALE).setBaseValue(6.0);
			sadan.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(stats.sadanSpeed());
			sadan.removePotionEffect(PotionEffectType.INVISIBILITY);

			Utils.changeName(sadan);

			// Sink him 12 blocks under the floor, then float him back up (loop below).
			Location l = sadan.getLocation();
			l.setY(Utils.getNearestBlockYAt(l) - 12);
			sadan.teleport(l);
			Utils.playGlobalSound(Sound.ENTITY_HORSE_ARMOR, 2.0F, 0.5F);
			for(int i = 10; i < 260; i += 10) {
				Utils.scheduleTask(() -> {
					l.setY(l.getY() + 0.5);
					sadan.teleport(l);
					Utils.playGlobalSound(Sound.ENTITY_HORSE_ARMOR, 2.0F, 0.5F);
				}, i);
			}

			sendChatMessage("You did it.  I understand you now, you have earned my respect.");
			Utils.scheduleTask(() -> sendChatMessage("If only you had become my disciples instead of this incompetent bunch."), 60);
			Utils.scheduleTask(() -> sendChatMessage("Maybe in a nother life.  Until then, meet my ultimate corpse."), 120);
			Utils.scheduleTask(() -> sendChatMessage("I'm sorry but I need to concentrate.  I wish it didn't have to come to this."), 180);
			Utils.scheduleTask(() -> {
				sadan.setAI(true);
				sadan.setSilent(false);
				sadan.setTarget(Utils.getNearestPlayer(sadan));
				sadan.removeScoreboardTag("Invulnerable");
				sadan.removeScoreboardTag("DummySadan");
				sadan.addScoreboardTag("TheGiantOne");

				Utils.scheduleTask(() -> jollyPinkGiant(sadan, true), 50);
				Utils.scheduleTask(() -> diamondGiant(sadan, true), 100);
				Utils.scheduleTask(() -> bigfoot(sadan, true), 150);
				Utils.scheduleTask(() -> lasr(sadan, true), 200);
				Utils.playGlobalSound(Sound.ENTITY_WITHER_SPAWN, 1.0F, 1.0F);
			}, 320);
		} else {
			double currentHP = 0;
			dead = 0;
			for(Zombie zombie : giants) {
				if(zombie.getHealth() <= 0 || zombie.isDead()) {
					dead++;
				} else {
					currentHP += zombie.getHealth();
					leashToSadan(zombie, sadan);
				}
			}
			sadan.setHealth(Math.clamp(currentHP, 1, sadan.getAttribute(Attribute.MAX_HEALTH).getValue()));
			Utils.changeName(sadan);
			int finalDead = dead;
			Utils.scheduleTask(() -> updateHealthGiants(sadan, giants, finalDead), 1);
		}
	}

	private static ItemStack setArmorColor(ItemStack helmet) {
		LeatherArmorMeta helmetMeta = (LeatherArmorMeta) helmet.getItemMeta();
		helmetMeta.setColor(Color.BLACK);
		helmet.setItemMeta(helmetMeta);
		return helmet;
	}

	// Yanks a submob back if it strays over 96 blocks from Sadan. Runs off the per-tick health loops.
	private static void leashToSadan(LivingEntity submob, Zombie sadan) {
		if(submob.getWorld().equals(sadan.getWorld()) && submob.getLocation().distanceSquared(sadan.getLocation()) > 96.0 * 96.0) {
			submob.teleport(sadan.getLocation());
		}
	}

	private static void sendChatMessage(String message) {
		Bukkit.broadcast(Utils.msg(name + "<red><bold>: " + message));
		Utils.playGlobalSound(Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR);
	}

	@Override
	public boolean whenDamaged(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		return !damagee.getScoreboardTags().contains("Invulnerable") && !(damager instanceof FallingBlock);
	}

	@Override
	public boolean whenDamaging(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		return true;
	}
}
