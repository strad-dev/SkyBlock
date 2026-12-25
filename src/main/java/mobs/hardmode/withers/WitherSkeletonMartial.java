package mobs.hardmode.withers;

import listeners.CustomDamage;
import listeners.DamageType;
import misc.DamageData;
import misc.Utils;
import mobs.CustomMob;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class WitherSkeletonMartial implements CustomMob {
	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		WitherSkeleton witherSkeleton;
		if(e instanceof WitherSkeleton) {
			witherSkeleton = (WitherSkeleton) e;
		} else {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}

		Utils.changeName(witherSkeleton, "<gold><bold>﴾ <red><bold>Henchman of Martial Arts<gold><bold> ﴿");
		witherSkeleton.addScoreboardTag("Martial");

		ItemStack sword = new ItemStack(Material.NETHERITE_SWORD);
		sword.addUnsafeEnchantment(Enchantment.SHARPNESS, WitherKing.HENCHMAN_SHARPNESS);
		sword.addUnsafeEnchantment(Enchantment.KNOCKBACK, 20);
		witherSkeleton.getEquipment().setItemInMainHand(sword);

		return "";
	}

	@Override
	public boolean whenDamaged(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		double landed = CustomDamage.projectedDamage(damagee, damager, originalDamage, type, data);
		if(damagee.getHealth() - landed < 1) {
			List<EntityType> immune = new ArrayList<>();
			immune.add(EntityType.WITHER_SKELETON);
			immune.add(EntityType.WITHER);
			Utils.spawnTNT(damagee, damagee.getLocation(), 0, 12, WitherKing.HENCHMAN_DEATH_DAMAGE, immune);
			WitherKing.defeatHenchman("Martial");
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
