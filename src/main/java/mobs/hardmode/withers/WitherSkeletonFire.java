package mobs.hardmode.withers;

import listeners.CustomDamage;
import listeners.DamageType;
import misc.DamageData;
import misc.Utils;
import mobs.CustomMob;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class WitherSkeletonFire implements CustomMob {
	public static final double AURA_DAMAGE = 4;
	public static final int AURA_RADIUS = 64;
	public static final long AURA_TICKS = 20;
	public static final int AURA_FIRE_TICKS = 60;

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		WitherSkeleton witherSkeleton;
		if(e instanceof WitherSkeleton) {
			witherSkeleton = (WitherSkeleton) e;
		} else {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}

		Utils.changeName(witherSkeleton, "<gold><bold>﴾ <red><bold>Henchman of Fire<gold><bold> ﴿");
		witherSkeleton.addScoreboardTag("Fire");
		ItemStack sword = new ItemStack(Material.NETHERITE_SWORD);
		sword.addUnsafeEnchantment(Enchantment.SHARPNESS, WitherKing.HENCHMAN_SHARPNESS);
		sword.addUnsafeEnchantment(Enchantment.FIRE_ASPECT, 5);
		witherSkeleton.getEquipment().setItemInMainHand(sword);

		walkOnFire(witherSkeleton);
		Utils.scheduleTask(() -> lavaAura(witherSkeleton), AURA_TICKS);

		return "";
	}

	private void lavaAura(WitherSkeleton witherSkeleton) {
		if(witherSkeleton.isDead() || !witherSkeleton.isValid()) return;
		Utils.applyToAllNearbyPlayers(witherSkeleton, AURA_RADIUS, p -> {
			CustomDamage.customMobs(p, witherSkeleton, AURA_DAMAGE, DamageType.PLAYER_MAGIC);
			p.setFireTicks(Math.max(p.getFireTicks(), AURA_FIRE_TICKS));
		});
		Utils.scheduleTask(() -> lavaAura(witherSkeleton), AURA_TICKS);
	}

	private void walkOnFire(WitherSkeleton witherSkeleton) {
		if(!witherSkeleton.isDead()) {
			Block b = witherSkeleton.getLocation().add(0, 1, 0).getBlock();
			if(b.getType() != Material.AIR) {
				b.setType(Material.FIRE);
			}
			Utils.scheduleTask(() -> walkOnFire(witherSkeleton), 5);
		}
	}

	@Override
	public boolean whenDamaged(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		double landed = CustomDamage.projectedDamage(damagee, damager, originalDamage, type, data);
		if(damagee.getHealth() - landed < 1) {
			List<EntityType> immune = new ArrayList<>();
			immune.add(EntityType.WITHER_SKELETON);
			immune.add(EntityType.WITHER);
			Utils.spawnTNT(damagee, damagee.getLocation(), 0, 12, WitherKing.HENCHMAN_DEATH_DAMAGE, immune);
			WitherKing.defeatHenchman("Fire");
			damagee.remove();
			return false;
		}
		return true;
	}

	@Override
	public boolean whenDamaging(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		return true;
	}
}
