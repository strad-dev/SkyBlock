package mobs.hardmode.generic;

import listeners.CustomDamage;
import listeners.DamageType;
import misc.BossHitters;
import misc.DamageData;
import misc.GuardianBeams;
import misc.Plugin;
import misc.Random;
import misc.Utils;
import mobs.CustomMob;
import net.kyori.adventure.title.Title;
import net.minecraft.world.entity.EntityReference;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.entity.CraftEnderman;
import org.bukkit.entity.*;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.*;

public class VoidcrazedSeraph implements CustomMob {
	private static final Map<Block, Double> beacons = new HashMap<>();

	public record Stats(String name, String tag, double health, double damage, double speed, double dissonance,
			double yangStart, double defuseMultiplier, int[] radiation, int radiationTicks, double radiationDamage) {}

	public static final Stats NORMAL = new Stats("Voidgloom Seraph", "VoidgloomSeraph", 666, 25, 0.35, 15, 444, 0.5, new int[]{333}, 160, 2);
	public static final Stats HARD = new Stats("Voidcrazed Seraph", "VoidcrazedSeraph", 2666, 60, 0.4, 35, 2000, 1, new int[]{1777, 888}, 240, 4);

	private final boolean hard;

	public VoidcrazedSeraph(boolean hard) {
		this.hard = hard;
	}

	private static Stats stats(Entity seraph) {
		return seraph.getScoreboardTags().contains("HardMode") ? HARD : NORMAL;
	}
	private static final int BEAM_LEAD_TICKS = 2;

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		Stats stats = hard ? HARD : NORMAL;
		if(!(e instanceof Enderman enderman)) {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}

		String newName = "<gold><bold>﴾ <red><bold>" + stats.name() + "<gold><bold> ﴿";
		enderman.getAttribute(Attribute.MAX_HEALTH).setBaseValue(stats.health());
		enderman.setHealth(stats.health());
		enderman.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(stats.damage());
		enderman.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(stats.speed());
		Utils.setupBoss(enderman, p, stats.tag());
		if(hard) enderman.addScoreboardTag("HardMode");
		for(int radiation : stats.radiation()) enderman.addScoreboardTag(radiation + "Trigger");
		p.sendMessage(Utils.msg("<red><bold>The Corrupted Pearl calls forth the terrifying " + stats.name() + "!"));
		Bukkit.getLogger().info(p.getName() + " has summoned the " + stats.name() + "!");
		p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0F, 1.0F);
		enderman.setAware(true);
		Utils.scheduleTask(() -> dissonance(enderman), 20);

		net.minecraft.world.entity.monster.Enderman nmsEnderman = ((CraftEnderman) enderman).getHandle();
		nmsEnderman.setPersistentAngerEndTime(2147483647);
		nmsEnderman.setPersistentAngerTarget(EntityReference.of(p.getUniqueId()));
		return newName;
	}

	private static void dissonance(Enderman voidgloom) {
		if(!voidgloom.isDead()) {
			if(!voidgloom.getScoreboardTags().contains("Invulnerable")) {
				Utils.applyToAllNearbyPlayers(voidgloom, 16, p -> CustomDamage.customMobs(p, voidgloom, stats(voidgloom).dissonance(), DamageType.PLAYER_MAGIC));
			}
			Utils.scheduleTask(() -> dissonance(voidgloom), 20);
		}
	}

	private static void yangGlyph(Enderman voidgloom) {
		if(!voidgloom.isDead()) {
			Stats stats = stats(voidgloom);
			if(voidgloom.getHealth() < stats.yangStart()) {
				voidgloom.setCarriedBlock(Material.BEACON.createBlockData());
			}

			Utils.scheduleTask(() -> {
				if(!voidgloom.isDead() && voidgloom.getHealth() < stats.yangStart()) {
					voidgloom.setCarriedBlock(Material.AIR.createBlockData());
					voidgloom.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(0.1);
					Block block = Utils.randomLocation(voidgloom.getLocation(), 16).getBlock();
					block.setType(Material.BEACON);
					beacons.put(block, stats.defuseMultiplier());
					for(int i = 0; i < 200; i += 20) {
						int finalI = i;
						Utils.scheduleTask(() -> {
							if(block.getType() == Material.BEACON) {
								Bukkit.getOnlinePlayers().forEach(p2 -> p2.showTitle(Title.title(Utils.msg("<red><bold>YANG GLYPH"), Utils.msg("<yellow>Mine it or die!!!  <bold>" + (200 - finalI) / 20), Title.Times.times(Duration.ZERO, Duration.ofMillis(21L * 50L), Duration.ZERO))));
								Utils.playGlobalSound(Sound.ENTITY_ARROW_HIT_PLAYER, 2.0F, 0.5F);
							}
						}, i);
					}
					Utils.scheduleTask(() -> {
						if(!voidgloom.isDead() && block.getType() == Material.BEACON) {
							Utils.spawnTNT(voidgloom, block.getLocation(), 0, 64, 1000, new ArrayList<>());
						}
						voidgloom.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(stats.speed());
						block.setType(Material.AIR);
						beacons.remove(block);
					}, 200);
				}
			}, 60);
			Utils.scheduleTask(() -> yangGlyph(voidgloom), 600);
		}
	}

	public static boolean isVoidgloomBeacon(Block b) {
		return beacons.containsKey(b);
	}

	public static double defuseMultiplier(Block b) {
		return beacons.getOrDefault(b, 1.0);
	}

	/**
	 * Clears leftover yang-glyph beacons on death. Setting them to AIR also stops pending countdown titles,
	 * which check the block is still a beacon.
	 */
	public static void cleanup() {
		for(Block b : beacons.keySet()) {
			if(b.getType() == Material.BEACON) {
				b.setType(Material.AIR);
			}
		}
		beacons.clear();
	}

	@Override
	public boolean whenDamaged(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		double landed = CustomDamage.projectedDamage(damagee, damager, originalDamage, type, data);
		Stats stats = stats(damagee);
		int triggered = -1;
		for(int threshold : stats.radiation()) {
			if(damagee.getScoreboardTags().contains(threshold + "Trigger") && damagee.getHealth() - landed < threshold) {
				triggered = threshold;
				break;
			}
		}
		int radiation = triggered;
		if(!damagee.getScoreboardTags().contains("Invulnerable") && !damagee.getScoreboardTags().contains("YangStarted")
				&& damagee.getHealth() - landed < stats.yangStart() && damagee instanceof Enderman seraph) {
			seraph.addScoreboardTag("YangStarted");
			Utils.scheduleTask(() -> yangGlyph(seraph), 1);
		}
		if(damagee.getScoreboardTags().contains("Invulnerable")) {
			if(damager instanceof Player p) {
				p.showTitle(Title.title(Utils.msg(""), Utils.msg("<yellow>You cannot damage the " + stats.name() + "."), Title.Times.times(Duration.ZERO, Duration.ofMillis(20L * 50L), Duration.ZERO)));
			}
			damagee.getWorld().playSound(damagee, Sound.BLOCK_ANVIL_PLACE, 0.5F, 0.5F);
			return false;
		} else if(radiation > 0) {
			if(damager instanceof Player p) BossHitters.record(damagee, p);
			damagee.addScoreboardTag("Invulnerable");
			damagee.removeScoreboardTag(radiation + "Trigger");
			damagee.setHealth(radiation);
			Utils.changeName(damagee);
			damagee.setAI(false);

			// Spinning danger beams
			final int[] tickCounter = {0};
			Location center = damagee.getLocation();
			GuardianBeams beams = new GuardianBeams(center.getWorld(), 6);
			BukkitTask beamTask = Bukkit.getScheduler().runTaskTimer(Plugin.getInstance(), () -> {
				if(!damagee.isValid() || damagee.isDead()) {
					beams.remove();
					return;
				}

				// Calculate rotation angle (full rotation over DURATION ticks)
				double rotationAngle = (tickCounter[0] * 2 * Math.PI) / 240;

				double visualAngle = ((tickCounter[0] + BEAM_LEAD_TICKS) * 2 * Math.PI) / 240;
				for(int height = 0; height < 3; height++) {
					double y = center.getY() + height + 0.5;
					for(int axis = 0; axis < 2; axis++) {
						double angle = (axis * Math.PI / 2) + visualAngle;
						double dx = Math.cos(angle) * 24;
						double dz = Math.sin(angle) * 24;
						beams.set(height * 2 + axis, new Vector(center.getX() + dx, y, center.getZ() + dz), new Vector(center.getX() - dx, y, center.getZ() - dz));
					}
				}
				beams.update();

				// Check collision every 10 ticks
				if(tickCounter[0] % 10 == 0) {
					Set<Player> damagedPlayers = new HashSet<>();
					for(Player player : Bukkit.getOnlinePlayers()) {
						if(!player.getWorld().equals(center.getWorld()) || !BossHitters.hit(damagee, player)) continue;
						Location playerLoc = player.getLocation();

						// Over 24 blocks out takes the beam's damage every 0.5s, so the phase can't be range-cheesed.
						if(playerLoc.distanceSquared(center) > 24.0 * 24.0) {
							CustomDamage.customMobs(player, damagee, stats.radiationDamage(), DamageType.ABSOLUTE);
							damagedPlayers.add(player);
							continue;
						}

						for(int direction = 0; direction < 4; direction++) {
							double angle = (direction * Math.PI / 2) + rotationAngle;

							for(int height = 0; height < 3; height++) {
								double y = center.getY() + height + 0.5;

								for(double distance = 0; distance < 16; distance += 0.2) {
									double x = center.getX() + Math.cos(angle) * distance;
									double z = center.getZ() + Math.sin(angle) * distance;

									Location particleLocation = new Location(center.getWorld(), x, y, z);
									if(!damagedPlayers.contains(player) && playerLoc.distanceSquared(particleLocation) < 1.44) {
										if(Math.abs(playerLoc.getY() - y) < 2.0 || Math.abs(playerLoc.getY() + 1 - y) < 1.0) {
											CustomDamage.customMobs(player, damagee, stats.radiationDamage(), DamageType.ABSOLUTE);
											damagedPlayers.add(player);
										}
									}
								}
							}
						}
					}
				}
				tickCounter[0]++;
			}, 0, 1); // Run every tick

			// Stop the beams after DURATION ticks
			Utils.scheduleTask(() -> {
				beamTask.cancel();
				beams.remove();
				// Re-enable AI after the attack
				damagee.setAI(true);
				damagee.removeScoreboardTag("Invulnerable");
			}, stats.radiationTicks());
			return false;
		}
		Random random = Random.of(damagee.getWorld());
		if(random.nextDouble() < 0.2) {
			damagee.teleport(Utils.randomLocation(damager.getLocation(), 3, damagee.getHeight()));
		}
		return true;
	}

	@Override
	public boolean whenDamaging(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		return true;
	}
}
