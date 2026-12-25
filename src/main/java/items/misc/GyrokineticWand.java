package items.misc;

import items.Fragged;
import items.AbilityItem;
import misc.Plugin;
import misc.Random;
import misc.SkyblockId;
import misc.Utils;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.*;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class GyrokineticWand implements AbilityItem {
	private static final int MANA_COST = 50;
	private static final int FRAGGED_MANA_COST = 45;
	public static final String ID = "skyblock/combat/gyro";
	private static final String COOLDOWN_TAG = "GyroCooldown";
	private static final int COOLDOWN = 600;

	public static ItemStack getItem() {
		return getItem(false);
	}

	public static ItemStack getItem(boolean fragged) {
		ItemStack gyro = new ItemStack(Material.BLAZE_ROD);

		ItemMeta data = gyro.getItemMeta();
		data.setMaxStackSize(1);
		data.setUnbreakable(true);
		data.displayName(Utils.mm(Fragged.name("<dark_purple>Gyrokinetic Wand", fragged)));
		AttributeModifier attackDamage = new AttributeModifier(new NamespacedKey(Plugin.getInstance(), "GyroModifier"), -1000, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND);
		data.addAttributeModifier(Attribute.ATTACK_DAMAGE, attackDamage);
		data.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);

		List<Component> lore = new ArrayList<>();
		lore.add(Utils.mm(Fragged.id(ID, fragged)));
		lore.add(Utils.mm(""));
		lore.addAll(Utils.statLore(data));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gold>Ability: Gravity Storm <green><bold>LEFT CLICK"));
		lore.add(Utils.mm("<gray>Creates a large <dark_purple>rift<gray> at the aimed"));
		lore.add(Utils.mm("<gray>location, pulling all mobs together."));
		lore.add(Utils.mm("<dark_gray>Intelligence Cost: <dark_aqua>" + (fragged ? FRAGGED_MANA_COST : MANA_COST)));
		lore.add(Utils.mm("<dark_gray>Cooldown: <green>" + COOLDOWN / 20 + "s"));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<dark_purple><bold><obfuscated>a</obfuscated> EPIC <obfuscated>a</obfuscated>"));

		data.lore(lore);
		gyro.setItemMeta(data);

		return SkyblockId.stamp(gyro);
	}

	@Override
	public boolean hasLeftClickAbility() {
		return true;
	}

	@Override
	public boolean onRightClick(Player p) {
		return false;
	}

	@Override
	public boolean onLeftClick(Player p) {
		RayTraceResult location = p.rayTraceBlocks(25);
		if(location == null) {
			return false;
		}
		Location rift = location.getHitPosition().toLocation(p.getWorld());
		p.getWorld().spawnParticle(Particle.PORTAL, rift, 128);
		rift.setY(rift.getY() + 1);
		rift.add(0, 0, 0);
		new BukkitRunnable() {
			float pitch = 0.5f;

			@Override
			public void run() {
				if(pitch >= 2.0f) {
					cancel();
					return;
				}
				p.playSound(rift, Sound.ENTITY_ENDERMAN_TELEPORT, 2.0f, pitch);
				pitch += 0.025f;
			}
		}.runTaskTimer(Plugin.getInstance(), 0L, 1L);

Material[] blockTypes = {Material.OBSIDIAN, Material.PURPLE_CONCRETE, Material.PURPLE_STAINED_GLASS};
		World world = Objects.requireNonNull(rift.getWorld());
		List<BlockDisplay> blocks = new ArrayList<>();
		List<Vector> startPositions = new ArrayList<>();

		for(double angle = 0; angle < Math.PI * 2; angle += Math.PI / 32) {
			double x = rift.getX() + Math.cos(angle) * 10;
			double z = rift.getZ() + Math.sin(angle) * 10;
			Location blockLoc = new Location(world, x, airAbove(world, x, rift.getY(), z), z);

			Material blockType = blockTypes[(int) (Random.of(world).nextDouble() * blockTypes.length)];
			blocks.add(world.spawn(blockLoc, BlockDisplay.class, d -> {
				d.setBlock(blockType.createBlockData());
				d.setTransformation(new Transformation(new Vector3f(-0.5f, 0, -0.5f), new AxisAngle4f(), new Vector3f(1, 1, 1), new AxisAngle4f()));
				d.setTeleportDuration(2);
				d.setPersistent(false);
			}));
			startPositions.add(blockLoc.toVector());
		}

		new BukkitRunnable() {
			int tick = 0;
			final double TOTAL_TICKS = 60.0; // 3 seconds
			final double CONVERGE_TICKS = 40.0; // 2 seconds to converge

			@Override
			public void run() {
				if(tick >= TOTAL_TICKS) {
					blocks.forEach(block -> {
						if(block.isValid()) {
							block.remove();
						}
					});
					cancel();
					return;
				}

				double progress = Math.min(tick / CONVERGE_TICKS, 1.0);

				for(int i = 0; i < blocks.size(); i++) {
					BlockDisplay block = blocks.get(i);
					if(!block.isValid()) continue;

					Vector startLoc = startPositions.get(i);

					// Linear interpolation between start and rift
					Vector direction = rift.toVector().subtract(startLoc);
					Vector currentPos = startLoc.clone().add(direction.multiply(progress));

					if(progress < 1.0) {
						// Add constant wobble effect
						Vector wobble = new Vector(
								(Random.of(world).nextDouble() - 0.5) * 4,
								(Random.of(world).nextDouble() - 0.5) * 4,
								(Random.of(world).nextDouble() - 0.5) * 4
						);

						currentPos.add(wobble);
					} else {
						// Keep blocks at center with slight wobble
						Vector wobble = new Vector(
								(Random.of(world).nextDouble() - 0.5) * 2,
								(Random.of(world).nextDouble() - 0.5) * 2,
								(Random.of(world).nextDouble() - 0.5) * 2
						);
						currentPos = rift.toVector().add(wobble);
					}

					// Ensure minimum height above ground
					currentPos.setY(Math.max(currentPos.getY(), airAbove(world, currentPos.getX(), rift.getY(), currentPos.getZ())));

					Location now = block.getLocation();
					block.teleport(now.add(currentPos.subtract(now.toVector()).multiply(0.3)));
				}

				tick++;
			}
		}.runTaskTimer(Plugin.getInstance(), 0L, 1L);


		for(Entity e : rift.getWorld().getNearbyEntities(rift, 10, 10, 10)) {
			if(e instanceof LivingEntity entity && !(e.equals(p))) {
				// Boss entities (withers, ender dragons) are immune to the Gyrokinetic Wand.
				if(entity instanceof Wither || entity instanceof EnderDragon) {
					continue;
				}
				// Don't gyro players in creative or spectator mode.
				if(entity instanceof Player pl && (pl.getGameMode() == GameMode.CREATIVE || pl.getGameMode() == GameMode.SPECTATOR)) {
					continue;
				}
				new BukkitRunnable() {
					int tick = 0;

					@Override
					public void run() {
						if(tick >= 60) { // 3 seconds * 20 ticks
							cancel();
							return;
						}

						if(tick < 10) { // First 0.5 seconds - pull in
							Location entityLoc = entity.getLocation();
							double x = (rift.getX() - entityLoc.getX()) / 5;
							double y = (rift.getY() - entityLoc.getY()) / 5;
							double z = (rift.getZ() - entityLoc.getZ()) / 5;
							entity.setVelocity(new Vector(x, y, z));
						} else { // Next 2.5 seconds - keep at rift, preserving the mob's own facing (don't snap yaw/pitch)
							Location dest = rift.clone();
							dest.setYaw(entity.getLocation().getYaw());
							dest.setPitch(entity.getLocation().getPitch());
							entity.teleport(dest);
						}

						tick++;
					}
				}.runTaskTimer(Plugin.getInstance(), 0L, 1L);
			}
		}
		return true;
	}

	private static double airAbove(World world, double x, double fromY, double z) {
		int bx = Location.locToBlock(x);
		int bz = Location.locToBlock(z);
		double y = fromY;
		while(!world.getBlockAt(bx, Location.locToBlock(y), bz).getType().isAir() && y < world.getMaxHeight()) {
			y++;
		}
		return y + 0.05;
	}

	@Override
	public int manaCost() {
		return MANA_COST;
	}

	@Override
	public int manaCost(ItemStack item) {
		return Fragged.is(item) ? FRAGGED_MANA_COST : MANA_COST;
	}

	@Override
	public String cooldownTag() {
		return COOLDOWN_TAG;
	}

	@Override
	public int cooldown() {
		return COOLDOWN;
	}
}