package mobs.hardmode.withers;

import listeners.CustomDamage;
import listeners.DamageType;
import misc.DamageData;
import misc.Utils;
import mobs.CustomMob;
import net.kyori.adventure.title.Title;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.*;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public class WitherSkeletonIce implements CustomMob {
	public static final double SLOW = 0.75;
	public static final double DAMAGE_TAKEN = 1.2;
	public static final double DAMAGE_DEALT = 0.8;

	@Override
	public String onSpawn(Player p, Mob e) {
		e.setCanPickupItems(false);
		WitherSkeleton witherSkeleton;
		if(e instanceof WitherSkeleton) {
			witherSkeleton = (WitherSkeleton) e;
		} else {
			throw new IllegalStateException("Uh oh!  Wrong mob type!");
		}

		Utils.changeName(witherSkeleton, "<gold><bold>﴾ <red><bold>Henchman of Ice<gold><bold> ﴿");
		witherSkeleton.addScoreboardTag("Ice");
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
			WitherKing.defeatHenchman("Ice");
			damagee.remove();
			return false;
		}
		return true;
	}

	@Override
	public boolean whenDamaging(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		if(!damagee.getScoreboardTags().contains("IceSprayed")) {
			items.misc.IceSpray.freeze(damagee, 201, SLOW, DAMAGE_TAKEN, DAMAGE_DEALT);
			damagee.getWorld().playSound(damagee, Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0F, 1.0F);
			damagee.getWorld().spawnParticle(Particle.SNOWFLAKE, damagee.getLocation(), 256);
			if(damagee instanceof Player p) {
				p.showTitle(Title.title(Utils.msg("<aqua><bold>❄ ❅ ❆"), Utils.msg("<blue>Brrrr..."), Title.Times.times(Duration.ZERO, Duration.ofMillis(201L * 50L), Duration.ZERO)));
				p.sendMessage(Utils.msg("<aqua><bold>The Henchman of Ice Ice Sprayed you for 10 seconds!"));
			}
		}
		return true;
	}
}