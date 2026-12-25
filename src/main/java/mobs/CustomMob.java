package mobs;

import listeners.DamageType;
import misc.DamageData;
import mobs.enderDragons.*;
import mobs.generic.*;
import mobs.hardmode.enderDragons.PrimalDragon;
import mobs.hardmode.generic.*;
import mobs.hardmode.withers.*;
import mobs.hardmode.generic.Sadan;
import mobs.withers.Default;
import org.bukkit.entity.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public interface CustomMob {
	class MobRegistry {
		private static final Map<String, CustomMob> MOBS = new HashMap<>();

		static {
			// Generic mobs
			MOBS.put("RevenantHorror", new RevenantHorror());
			MOBS.put("AtonedHorror", new AtonedHorror());
			MOBS.put("TarantulaBroodfather", new TarantulaBroodfather());
			MOBS.put("PrimordialBroodfather", new PrimordialBroodfather());
			MOBS.put("ConjoinedBrood", new ConjoinedBrood());
			MOBS.put("Chickzilla", new Chickzilla());
			MOBS.put("EnragedChickzilla", new EnragedChickzilla());
			MOBS.put("meloGnorI", new meloGnorI());
			MOBS.put("ObfuscatedmeloGnorI", new ObfuscatedmeloGnorI());
			MOBS.put("Sadan", new Sadan(false));
			MOBS.put("DummySadan", new Sadan(false));
			MOBS.put("TheGiantOne", new Sadan(true));
			MOBS.put("MutantGiant", new MutantGiant());
			MOBS.put("VoidgloomSeraph", new VoidcrazedSeraph(false));
			MOBS.put("VoidcrazedSeraph", new VoidcrazedSeraph(true));
			MOBS.put("InfuriatedSkeleton", new InfuriatedWitherSkeleton());

			// Wither Lords, both difficulties ("HardMode" tag)
			MOBS.put("Maxor", new Maxor());
			MOBS.put("Storm", new Storm());
			MOBS.put("Goldor", new Goldor());
			MOBS.put("Necron", new Necron());
			MOBS.put("WitherKing", new WitherKing());

			// Dragons
			MOBS.put("HolyDragon", new Holy());
			MOBS.put("OldDragon", new Old());
			MOBS.put("ProtectorDragon", new Protector());
			MOBS.put("StrongDragon", new Strong());
			MOBS.put("SuperiorDragon", new Superior());
			MOBS.put("UnstableDragon", new Unstable());
			MOBS.put("WiseDragon", new Wise());
			MOBS.put("YoungDragon", new Young());
			MOBS.put("PrimalDragon", new PrimalDragon());

			// Wither Skeletons
			MOBS.put("Power", new WitherSkeletonPower());
			MOBS.put("Fire", new WitherSkeletonFire());
			MOBS.put("Ice", new WitherSkeletonIce());
			MOBS.put("Soul", new WitherSkeletonSoul());
			MOBS.put("Martial", new WitherSkeletonMartial());
			MOBS.put("GuardSkeleton", new WitherKingSkeleton());

			// Default wither handler
			MOBS.put("DefaultWither", new Default());
		}

		public static CustomMob get(String tag) {
			return MOBS.get(tag);
		}
	}

	static CustomMob getMob(Entity e) {
		if(e != null) {
			for(String tag : e.getScoreboardTags()) {
				CustomMob mob = MobRegistry.get(tag);
				if(mob != null) {
					return mob;
				}
			}

			// Special case for default withers
			if(e instanceof Wither) {
				return MobRegistry.get("DefaultWither");
			}
		}
		return null;
	}

	static CustomMob getMob(String id) {
		return MobRegistry.get(id);
	}

	String onSpawn(Player p, Mob e);

	/**
	 * Handles custom entity behavior when the mob is damaged
	 *
	 * @param damagee        the custom entity
	 * @param damager        the entity dealing damage
	 * @param originalDamage the original damage amount
	 * @param type           the original damage type
	 * @param data           extra data associated with the damage
	 * @return true if the original calculation can proceed; false if not
	 */
	boolean whenDamaged(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data);

	/**
	 * Handles custom entity behavior when the mob deals damage
	 *
	 * @param damagee        the entity taking the damage
	 * @param damager        the custom entity
	 * @param originalDamage the original damage amount
	 * @param type           the original damage type
	 * @param data           extra data associated with the damage
	 * @return true if the original calculation can proceed; false if not
	 */
	boolean whenDamaging(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data);
}