package listeners;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import items.misc.HolyIce;
import items.misc.IceSpray;
import items.weapons.RagnarockAxe;
import items.weapons.Scylla;
import items.weapons.SwordOfBadHealth;
import misc.DamageData;
import misc.Plugin;
import misc.Random;
import misc.Utils;
import mobs.CustomMob;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.boss.enderdragon.phases.DragonDeathPhase;
import net.minecraft.world.entity.boss.enderdragon.phases.DragonPhaseInstance;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.hurtingprojectile.Fireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.WitherSkull;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.AbstractWindCharge;
import net.minecraft.world.entity.raid.Raids;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.level.block.SculkSpreader;
import net.minecraft.world.phys.Vec3;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.*;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Score;
import org.bukkit.util.Vector;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.logging.Filter;
import java.util.logging.Logger;

public class CustomDamage implements Listener {

	static net.kyori.adventure.text.Component nextDeathMessage = null;

	// Last tick each entity took Terminator knockback, so a same-tick volley of 3 arrows stacks instead of overwriting.
	private static final Map<Entity, Integer> lastTermKnockbackTick = new WeakHashMap<>();

	// Melee i-frames. A mob keeps one timer per attacking player, every non-player attacker sharing one; a player keeps
	// one timer for everything, vanilla's, with lastHurt (see dealDamage).
	private static final int IFRAME_TICKS = 9;
	private static final UUID SHARED_IFRAMES = new UUID(0, 0);
	private static final Map<Entity, Map<UUID, Integer>> iFramesUntil = new WeakHashMap<>();
	private static final Map<Entity, Double> lastHurt = new WeakHashMap<>();

	private static UUID iFrameKey(Entity damagee, Entity damager) {
		if(damagee instanceof Player) return SHARED_IFRAMES;
		if(damager instanceof Player p) return p.getUniqueId();
		if(damager instanceof Projectile projectile && projectile.getShooter() instanceof Player p) return p.getUniqueId();
		return SHARED_IFRAMES;
	}

	public static boolean inIFrames(Entity damagee, Entity damager) {
		Map<UUID, Integer> timers = iFramesUntil.get(damagee);
		return timers != null && timerActive(timers, iFrameKey(damagee, damager), Bukkit.getCurrentTick());
	}

	public static void setIFrames(Entity damagee, Entity damager) {
		startTimer(iFramesUntil.computeIfAbsent(damagee, k -> new HashMap<>()), iFrameKey(damagee, damager), Bukkit.getCurrentTick());
	}

	static boolean timerActive(Map<UUID, Integer> timers, UUID key, int now) {
		Integer until = timers.get(key);
		return until != null && now < until;
	}

	/** Also drops expired timers, so a victim's map never grows past its live attackers. */
	static void startTimer(Map<UUID, Integer> timers, UUID key, int now) {
		timers.values().removeIf(until -> until <= now);
		timers.put(key, now + IFRAME_TICKS);
	}

	static boolean bypassesIFrames(DamageType type) {
		return type == DamageType.RANGED || type == DamageType.RANGED_SPECIAL || type == DamageType.MAGIC
				|| type == DamageType.PLAYER_MAGIC || type == DamageType.ABSOLUTE || type == DamageType.LETHAL_ABSOLUTE;
	}

	static boolean startsIFrames(DamageType type) {
		return type == DamageType.MELEE || type == DamageType.MELEE_SWEEP || type == DamageType.IFRAME_ENVIRONMENTAL;
	}

	/** blocked: dropped by i-frames. upgrade: a bigger blow inside a player's i-frames, dealing {@code damage}. */
	record IFrameHit(boolean blocked, boolean upgrade, double damage) {}

	/**
	 * Vanilla's rule, players only: a bigger blow inside the i-frames lands what it beats the last one by, with no
	 * flinch or knockback, and doesn't restart them. A mob just ignores it. {@code previous} = the player's lastHurt.
	 */
	static IFrameHit iFrameHit(boolean inIFrames, DamageType type, boolean livePlayer, double previous, double damage) {
		if(!inIFrames || bypassesIFrames(type)) return new IFrameHit(false, false, damage);
		if(livePlayer && damage > previous) return new IFrameHit(false, true, damage - previous);
		return new IFrameHit(true, false, damage);
	}

	public static void clearIFrames(Entity damagee, Entity damager) {
		Map<UUID, Integer> timers = iFramesUntil.get(damagee);
		if(timers != null) timers.remove(iFrameKey(damagee, damager));
	}

	// Stamped on a dragon when its death branch runs; the only way to tell a corpse from a live one. Vanilla animates
	// death at 1 HP (EnderDragon.handleKillingBlow), so isDead() and getHealth() read alive for all 200 ticks.
	public static final String DYING_DRAGON_TAG = "DyingDragon";

	// Vanilla EnderDragon.hurt takes off once a perch has soaked 25% of max health (75 on the 300 HP Old Dragon). Every
	// dragon takes off past a flat 50 instead, counted per perch. Vanilla's counter still runs, right after our handler
	// inside its hurt, so it's pinned out of reach. Primal Dragon has its own (PERCH_MAX_DAMAGE).
	private static final double PERCH_TAKEOFF_DAMAGE = 50;
	private static final Map<EnderDragon, Double> perchDamage = new WeakHashMap<>();
	private static Field sittingDamageReceived;

	private static void notePerchDamage(EnderDragon dragon, double dealt) {
		net.minecraft.world.entity.boss.enderdragon.EnderDragon nms = ((CraftEnderDragon) dragon).getHandle();
		try {
			if(sittingDamageReceived == null) {
				sittingDamageReceived = net.minecraft.world.entity.boss.enderdragon.EnderDragon.class.getDeclaredField("sittingDamageReceived");
				sittingDamageReceived.setAccessible(true);
			}
			sittingDamageReceived.setFloat(nms, -Float.MAX_VALUE);
		} catch(ReflectiveOperationException e) {
			e.printStackTrace();
		}
		if(dragon.getScoreboardTags().contains("PrimalDragon") || !nms.getPhaseManager().getCurrentPhase().isSitting()) return;
		if(addPerchDamage(perchDamage, dragon, dealt)) nms.getPhaseManager().setPhase(EnderDragonPhase.TAKEOFF);
	}

	/** Adds a perched hit; true (and the count cleared) once the perch has taken more than {@link #PERCH_TAKEOFF_DAMAGE}. */
	static <K> boolean addPerchDamage(Map<K, Double> perch, K dragon, double dealt) {
		if(perch.merge(dragon, dealt, Double::sum) <= PERCH_TAKEOFF_DAMAGE) return false;
		perch.remove(dragon);
		return true;
	}

	@EventHandler
	public void onDragonPhase(org.bukkit.event.entity.EnderDragonChangePhaseEvent e) {
		perchDamage.remove(e.getEntity());
	}

	/** True while a dragon plays its death animation: a corpse, takes no damage. */
	public static boolean isDyingDragon(Entity e) {
		return e instanceof EnderDragon && e.getScoreboardTags().contains(DYING_DRAGON_TAG);
	}

	public static void customMobs(LivingEntity damagee, Entity damager, double originalDamage, DamageType type) {
		customMobs(damagee, damager, originalDamage, type, new DamageData(damagee, damager, originalDamage));
	}

	// ================================ melee crits and weapon enchantments ================================
	//
	// Vanilla's crit is weak and unavailable exactly when fighting:
	//   * it multiplies only ATTRIBUTE damage; the enchant bonus is added after (Player.attack: `f *= 1.5f`, then
	//     `f + g`), so a Sharpness VII Claymore crits for 1.5x of 10 plus a flat 7, not 1.5x of 17.
	//   * Player.canCriticalAttack ends with `&& !isSprinting()`, so no crits while chasing anyone.
	//
	// So the crit is decided here: same conditions minus sprint, 1.5x over the WHOLE blow. That buffs enchanted
	// weapons a lot, so Sharpness and Smite/Bane are retuned down below to pay for it. The point is to make the
	// jump-crit worth doing, not to make gear hit harder.

	/** Sharpness per level, replacing vanilla's {@code 0.5 * level + 0.5}. Level 7 is what the duel kit and palette
	 *  hand out, so it gets a round 5, not 4.9. */
	public static double sharpnessBonus(int level) {
		if(level <= 0) return 0;
		return level == 7 ? 5 : level * 0.7;
	}

	/** Smite / Bane vs a matching target, replacing vanilla's {@code 2.5 * level}. On top of Sharpness, which now
	 *  stacks with them: what's left of the old 1.25/level (9 at VII) after Sharpness of the same level. */
	public static double smiteBonus(int level) {
		if(level <= 0) return 0;
		return (level == 7 ? 9 : level * 1.25) - sharpnessBonus(level);
	}

	/**
	 * Vanilla Strength is +3 melee damage per level ({@code effect.strength} ADD_VALUE 3.0 on ATTACK_DAMAGE, per the
	 * 26.2 jar); we pay +2, so this takes 1 per level off every melee blow. It rides on the attribute, so vanilla's
	 * damage number and {@code Utils.meleeDamageWith} both subtract this; the modifier itself is vanilla's, applied
	 * transiently when the effect lands.
	 */
	public static double strengthPenalty(LivingEntity attacker) {
		PotionEffect strength = attacker.getPotionEffect(PotionEffectType.STRENGTH);
		return strength == null ? 0 : strength.getAmplifier() + 1;
	}

	/** Vanilla's bonus, taken off before ours goes on. */
	private static double vanillaSharpnessBonus(int level) {
		return level <= 0 ? 0 : level * 0.5 + 0.5;
	}

	/** @see #vanillaSharpnessBonus */
	private static double vanillaSmiteBonus(int level) {
		return level <= 0 ? 0 : level * 2.5;
	}

	// ================================ the swing's charge ================================
	//
	// Paper zeroes the attack-strength ticker INSIDE Player.attack before the blow lands: onAttack(target) calls
	// resetOnlyAttackStrengthTicker(), and only then does hurtOrSimulate fire our damage event. Vanilla read
	// getAttackStrengthScale once into a local for its crit and enchant bonus, but re-reading the LIVE ticker later
	// gives 0.5/delay: 0.025 on a 20-tick weapon where vanilla had 1.
	//
	// Our own weapons hid it (ATTACK_SPEED +100 puts full charge at ~0.19 ticks, so a zeroed ticker still clamps to
	// 1). Every VANILLA weapon lost its crit and its whole Sharpness retune, since rebuildMelee scales our enchant
	// delta by the same number. So the charge is taken from the event that opens Player.attack, before the reset.

	/** One swing's charge: tick taken, and the scale vanilla judged it by. */
	private record SwingCharge(int tick, float scale) {}

	private static final Map<Player, SwingCharge> swingCharges = new WeakHashMap<>();

	/**
	 * Snapshot the charge before Paper zeroes it: fired first thing in {@code Player.attack}, before {@code onAttack}
	 * resets it, at {@code 0.5f} like vanilla's read. Also fires for spear stabs, which never reset; harmless, since
	 * the snapshot then equals the live ticker.
	 */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onPreAttack(PrePlayerAttackEntityEvent e) {
		ServerPlayer sp = ((CraftPlayer) e.getPlayer()).getHandle();
		swingCharges.put(e.getPlayer(), new SwingCharge(Bukkit.getCurrentTick(), sp.getAttackStrengthScale(0.5f)));
	}

	/**
	 * Charge vanilla judged this swing by: {@link #onPreAttack}'s snapshot if from this tick, else the live
	 * ticker. The fallback covers blows that never went through {@code Player.attack} (a boss, {@code /damage}), where
	 * nothing was reset. An older snapshot is a different swing, so it is refused.
	 */
	private static Vector currentVelocity(Entity e) {
		if(e instanceof Player p) {
			Vec3 m = ((CraftPlayer) p).getHandle().getKnownMovement();
			return new Vector(m.x, m.y, m.z);
		}
		return e.getVelocity();
	}

	private static float attackCharge(Player p) {
		SwingCharge charge = swingCharges.get(p);
		if(charge != null && charge.tick() == Bukkit.getCurrentTick()) return charge.scale();
		return ((CraftPlayer) p).getHandle().getAttackStrengthScale(0.5f);
	}

	/**
	 * {@code Player.canCriticalAttack} from the 26.2 jar minus {@code !isSprinting()} (the rule change: crits while
	 * chasing) and {@code !onGround()} (redundant), plus the {@code getAttackStrengthScale > 0.9} gate that lives beside
	 * the call in {@code Player.attack}. Charge comes from {@link #attackCharge}: the live ticker is already zeroed
	 * here, which refused every vanilla weapon's crit.
	 */
	public static boolean canCrit(Player p, Entity target) {
		if(!(target instanceof LivingEntity)) return false;
		ServerPlayer sp = ((CraftPlayer) p).getHandle();
		return attackCharge(p) > 0.9f
				// Falling already means airborne, so !onGround() is dropped: fallDistance only grows while y-velocity
				// is negative, and Entity.checkFallDamage resets it on the ground. You must connect on the way DOWN;
				// the rising half of a jump does not crit, same as vanilla.
				&& p.getFallDistance() > 0
				&& !sp.onClimbable()
				&& !sp.isInWater()
				&& !sp.isMobilityRestricted()
				&& !sp.isPassenger()
				&& critsEnabled(p.getWorld());
	}

	/**
	 * Half of vanilla's {@code horizontal_blocking_angle}: the cone reaches this many degrees either side of where the
	 * defender looks, so 90 = the 180-degree front arc. Vanilla's default on {@code minecraft:blocks_attacks}; it is
	 * per-item there, but nothing here varies it, so one number covers every shield.
	 */
	private static final double SHIELD_BLOCKING_ANGLE = 90;

	/**
	 * A blocked blow is multiplied by this: a shield takes three quarters off. Ours, not vanilla's: vanilla's
	 * {@code blocks_attacks} is {@code base 0, factor 1}, blocking everything, which is no good when a hit is worth
	 * dozens of hearts. The cone deciding WHETHER it applies is vanilla's.
	 */
	private static final double SHIELD_BLOCK_MULTIPLIER = 0.25;

	/**
	 * Did this blow come from inside the defender's shield cone? Missing before: cancelling the vanilla event skips
	 * {@code LivingEntity.applyItemBlocking}, so a shield blocked from any direction, back included.
	 *
	 * <p>Copied from the 26.2 jar: HORIZONTAL look vector ({@code calculateViewVector(0.0F, getYHeadRot())}, pitch
	 * ignored, so looking at your feet keeps your guard), the vector to the attacker flattened the same way, and no
	 * block when {@code acos(dot)} exceeds the cone ({@code DamageReduction.resolve} returns 0 above it).
	 *
	 * <p>Two departures. {@code acos} is kept even though 90 degrees is just {@code dot >= 0}, so the angle stays a
	 * readable number. And a source with NO position still blocks (vanilla calls it angle PI, no block): here it means
	 * our pipeline lost the attacker, and the block should only go when we know the blow came from behind.
	 */
	private static boolean blockedFromFront(LivingEntity damagee, Location source) {
		if(source == null || !source.getWorld().equals(damagee.getWorld())) return true;

		double yaw = Math.toRadians(damagee.getLocation().getYaw());
		Vector look = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));

		Vector toSource = source.toVector().subtract(damagee.getLocation().toVector()).setY(0);
		// Vanilla's Vec3.normalize returns ZERO below 1e-4, giving angle exactly 90, which `angle > cone` lets
		// through. So standing in the defender's own column blocks.
		if(toSource.lengthSquared() < 1.0E-8) return true;

		double dot = Math.clamp(toSource.normalize().dot(look), -1, 1);
		return Math.acos(dot) <= Math.toRadians(SHIELD_BLOCKING_ANGLE);
	}

	/**
	 * What vanilla does to the defender on a block: the {@code item.shield.block} thud, and an axe disabling the
	 * shield. Both are lost to cancelling the vanilla event (sound in {@code LivingEntity.hurtServer}, disable in
	 * {@code Player.blockUsingItem}), and both call INTO vanilla, so volumes, pitch roll, cooldown length and Paper's
	 * {@code PlayerShieldDisableEvent} are vanilla's own.
	 *
	 * <p>{@code onBlocked} plays the block sound at the defender. Vanilla plays it INSTEAD of the hurt sound; ours
	 * plays on top, since we never suppressed that.
	 *
	 * <p>Axe rule: {@code getSecondsToDisableBlocking()} reads the weapon's {@code disable_blocking_for_seconds} (axes
	 * only: 5s, every tier, no enchant, no roll), and {@code BlocksAttacks.disable} scales it by the shield's
	 * {@code disable_cooldown_scale} (1.0, so 100 ticks), sets the cooldown, drops the block and plays
	 * {@code item.shield.break}. {@code melee} is false for anything shot: vanilla tests the DIRECT entity, then the
	 * projectile, so a bow never disables a shield.
	 *
	 * <p>Only the ACTIVE blocking item is touched, so the 0.25s raise delay is covered ({@code getItemBlockingWith} is
	 * what {@code isBlocking} is built on). Players only, which is all {@code DamageData.isBlocking} reports.
	 */
	private static void onShieldBlock(LivingEntity damagee, Entity damager, boolean melee) {
		if(!(damagee instanceof Player player)) return;

		ServerPlayer nmsPlayer = ((CraftPlayer) player).getHandle();
		net.minecraft.world.item.ItemStack blocking = nmsPlayer.getItemBlockingWith();
		if(blocking == null) return;

		BlocksAttacks blocks = blocking.get(DataComponents.BLOCKS_ATTACKS);
		if(blocks == null) return;

		blocks.onBlocked(nmsPlayer.level(), nmsPlayer);

		if(melee && damager instanceof LivingEntity attacker) {
			net.minecraft.world.entity.LivingEntity nmsAttacker = ((CraftLivingEntity) attacker).getHandle();
			float seconds = nmsAttacker.getSecondsToDisableBlocking();
			if(seconds > 0) blocks.disable(nmsPlayer.level(), nmsPlayer, seconds, blocking, nmsAttacker);
		}

		blocking.hurtAndBreak(1, nmsPlayer, nmsPlayer.getUsedItemHand());
	}

	/** Paper can turn player crits off per world. Then vanilla did not crit either, so both the strip in
	 *  {@link #rebuildMelee} and our multiplier go quiet too. */
	private static boolean critsEnabled(World world) {
		return !((CraftWorld) world).getHandle().paperConfig().entities.behavior.disablePlayerCrits;
	}

	/**
	 * Rebuild one melee blow: take vanilla's enchant bonus and crit back off, put our enchant values on, then multiply
	 * the WHOLE thing by the crit. Unwinds rather than recomputing from the attribute, so everything else vanilla folded
	 * in stays: mace smash, cooldown scaling, the boss difficulty normalisation applied to {@code e.getDamage()} just
	 * before the call.
	 *
	 * <p>Vanilla's bonus is asked of {@code EnchantmentHelper}, so an enchant we don't model (Impaling, datapack ones)
	 * survives as itself. Only the three levels below are swapped.
	 *
	 * <p><b>Mobs get the enchant retune only.</b> They can't crit and their damage isn't always a vanilla swing, so the
	 * delta is just added, like the old Sharpness patch.
	 */
	private static double rebuildMelee(LivingEntity attacker, LivingEntity target, double vanillaDamage, boolean crit, boolean vanillaCrit) {
		ItemStack weapon = attacker.getEquipment() == null ? null : attacker.getEquipment().getItemInMainHand();
		if(weapon == null) return vanillaDamage;

		int sharpness = weapon.getEnchantmentLevel(Enchantment.SHARPNESS);
		int smite = weapon.getEnchantmentLevel(Enchantment.SMITE);
		int bane = weapon.getEnchantmentLevel(Enchantment.BANE_OF_ARTHROPODS);
		net.minecraft.world.entity.Entity nmsTarget = ((CraftEntity) target).getHandle();
		// Smite/Bane only apply to their target type, else the delta is 0. Same tags the enchants use.
		if(!nmsTarget.is(net.minecraft.tags.EntityTypeTags.SENSITIVE_TO_SMITE)) smite = 0;
		if(!nmsTarget.is(net.minecraft.tags.EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS)) bane = 0;

		double delta = (sharpnessBonus(sharpness) - vanillaSharpnessBonus(sharpness))
				+ (smiteBonus(smite) - vanillaSmiteBonus(smite))
				+ (smiteBonus(bane) - vanillaSmiteBonus(bane));

		if(!(attacker instanceof Player p)) {
			// A mob's blow is not always a charged swing, so its Strength comes off unscaled.
			return Math.max(0, vanillaDamage + delta - strengthPenalty(attacker));
		}

		ServerPlayer sp = ((CraftPlayer) p).getHandle();
		ServerLevel level = ((CraftWorld) p.getWorld()).getHandle();
		// Enchant bonus scales with charge, base damage with its square; the crit multiplies their sum.
		float scale = attackCharge(p);
		float attributeDamage = (float) sp.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
		DamageSource source = level.damageSources().playerAttack(sp);
		double vanillaEnchant = scale * (net.minecraft.world.item.enchantment.EnchantmentHelper.modifyDamage(
				level, sp.getWeaponItem(), nmsTarget, source, attributeDamage) - attributeDamage);

		// 1. the blow with no enchants and no crit. Vanilla's own answer, not ours minus sprint: canCrit drops
		// !onGround(), so landing with fallDistance left over undid a crit vanilla never applied.
		double base = vanillaDamage - vanillaEnchant;
		if(vanillaCrit) {
			base /= 1.5; // vanilla's crit, which it applied to this part alone
		}

		// Strength +3 -> +2 per level. It is in the attribute, so inside `base` and charge-scaled like the rest
		// (Player.attack: `attributeDamage * (0.2 + scale^2 * 0.8)`); the penalty is scaled to match, and the
		// crit below multiplies the nerfed blow.
		base -= strengthPenalty(p) * (0.2 + scale * scale * 0.8);

		// 2. our enchantment bonus, then 3. the crit over both.
		double enchant = vanillaEnchant + scale * delta;
		return Math.max(0, (base + enchant) * (crit ? CRIT_MULTIPLIER : 1));
	}

	public static final double CRIT_MULTIPLIER = 1.5;

	/** Hyperion's +4 vs Withers is part of the swing, so a crit multiplies it like the rest (a sweep never crits). */
	static double witherBonus(boolean crit) {
		return Scylla.WITHER_BONUS * (crit ? CRIT_MULTIPLIER : 1);
	}

	/**
	 * Everything but resistance. Knockback (melee only) else Punch, +25% a level; then melee crit x1.2 and sprint x1.5,
	 * a Terminator arrow x0.2 (three in a volley = 60%), a shield block x0.5.
	 */
	static double knockbackModifiers(DamageType type, int knockbackLevel, int punchLevel, boolean crit, boolean sprinting,
									 boolean termArrow, boolean blocking) {
		boolean melee = type == DamageType.MELEE || type == DamageType.MELEE_SWEEP;
		double modifiers = 1;
		if(knockbackLevel > 0 && melee) modifiers += 0.25 * knockbackLevel;
		else if(punchLevel > 0) modifiers += 0.25 * punchLevel;
		if(type == DamageType.MELEE) {
			if(crit) modifiers *= 1.2;
			if(sprinting) modifiers *= 1.5;
		}
		if(termArrow) modifiers *= 0.0833;
		if(blocking) modifiers *= 0.5;
		return modifiers;
	}

	record Knockback(double horizontal, double vertical) {}

	/**
	 * {@code antiKB} = 1 - knockback resistance, above 0. Vertical KB is a sqrt of resistance ONLY (modifiers never
	 * change pop height). Horizontal uses antiKB^0.75 to offset the longer air time of that higher pop, so distance
	 * stays ~linear in resistance (full netherite still lands ~60%) and exactly linear in the modifiers.
	 */
	static Knockback knockback(double antiKB, double modifiers) {
		return new Knockback(0.4 * (antiKB <= 1 ? Math.pow(antiKB, 0.75) : antiKB) * modifiers, 0.4 * Math.sqrt(Math.min(antiKB, 1.0)));
	}

	/**
	 * {@code dir}: horizontal unit vector, damager to target. First hit this tick keeps 15% of the target's momentum
	 * (vanilla's sprint hit keeps 25%); a same-tick Terminator volley ({@code termStack}) adds on, keeping one hit's pop. Vertical pop only when
	 * grounded; an airborne target keeps its Y, like vanilla, so mid-air hits don't cancel a fall or jump.
	 */
	static Vector knockbackVelocity(Vector old, Vector dir, double horizontal, double vertical, boolean onGround, boolean termStack) {
		if(termStack) {
			return new Vector(old.getX() + dir.getX() * horizontal, onGround ? Math.max(old.getY(), vertical) : old.getY(), old.getZ() + dir.getZ() * horizontal);
		}
		return new Vector(old.getX() * 0.15 + dir.getX() * horizontal, onGround ? vertical : old.getY(), old.getZ() * 0.15 + dir.getZ() * horizontal);
	}

	private static final double ARMOR_CURVE_K = 5;

	public static double armorMultiplier(double armor) {
		if(armor < 20) return 1 - Math.max(0, armor) * 0.04;
		return 0.2 * ARMOR_CURVE_K / (armor - 20 + ARMOR_CURVE_K);
	}

	public static double breachMultiplier(double armorMultiplier, double breach) {
		double armorEhp = 1 / armorMultiplier - 1;
		return 1 / (1 + armorEhp * Math.max(0, 1 - breach * 0.15));
	}

	public static double armorPoints(LivingEntity e) {
		AttributeInstance attr = e.getAttribute(Attribute.ARMOR);
		return attr == null ? 0 : attr.getValue();
	}

	public static int protectionLevels(LivingEntity e) {
		EntityEquipment eq = e.getEquipment();
		if(eq == null) return 0;
		int levels = 0;
		for(ItemStack piece : new ItemStack[]{eq.getHelmet(), eq.getChestplate(), eq.getLeggings(), eq.getBoots()}) {
			if(piece != null) levels += piece.getEnchantmentLevel(Enchantment.PROTECTION);
		}
		return levels;
	}

	public static double protectionMultiplier(int levels) {
		return Math.max(0.5, 1 - levels * 0.025);
	}

	/** Fire, Blast and Projectile Protection: vanilla's IV per piece, 5% per level, so a full IV set is 80%. */
	public static final List<Enchantment> TYPED_PROTECTIONS = List.of(
			Enchantment.FIRE_PROTECTION, Enchantment.BLAST_PROTECTION, Enchantment.PROJECTILE_PROTECTION);
	public static final int TYPED_PROTECTION_MAX = 4;
	public static final double TYPED_PROTECTION_PER_LEVEL = 0.05;

	/** Summed over the four armour slots, each piece capped at {@link #TYPED_PROTECTION_MAX}. */
	public static int typedProtectionLevels(LivingEntity e, Enchantment protection) {
		EntityEquipment eq = e.getEquipment();
		if(eq == null) return 0;
		int levels = 0;
		for(ItemStack piece : new ItemStack[]{eq.getHelmet(), eq.getChestplate(), eq.getLeggings(), eq.getBoots()}) {
			if(piece != null) levels += Math.min(TYPED_PROTECTION_MAX, piece.getEnchantmentLevel(protection));
		}
		return levels;
	}

	public static double typedProtectionMultiplier(int levels) {
		return Math.max(0, 1 - levels * TYPED_PROTECTION_PER_LEVEL);
	}

	/**
	 * Does {@code protection} cover this hit? A vanilla hit asks vanilla's damage-type tags (a fireball is fire AND
	 * projectile, as in vanilla). A hit the pipeline made itself has no event: RANGED / RANGED_SPECIAL count as
	 * projectiles, {@link DamageData#explosion} (custom TNT) as an explosion.
	 */
	public static boolean typedProtectionApplies(Enchantment protection, DamageType type, DamageData data) {
		if(data.e != null) {
			org.bukkit.damage.DamageType vanilla = data.e.getDamageSource().getDamageType();
			if(protection.equals(Enchantment.FIRE_PROTECTION)) return org.bukkit.tag.DamageTypeTags.IS_FIRE.isTagged(vanilla);
			if(protection.equals(Enchantment.BLAST_PROTECTION)) return org.bukkit.tag.DamageTypeTags.IS_EXPLOSION.isTagged(vanilla);
			return org.bukkit.tag.DamageTypeTags.IS_PROJECTILE.isTagged(vanilla);
		}
		if(protection.equals(Enchantment.BLAST_PROTECTION)) return data.explosion;
		if(protection.equals(Enchantment.PROJECTILE_PROTECTION)) {
			return type == DamageType.RANGED || type == DamageType.RANGED_SPECIAL;
		}
		return false;
	}

	public static double resistanceMultiplier(LivingEntity e) {
		PotionEffect resistance = e.getPotionEffect(PotionEffectType.RESISTANCE);
		return resistance == null ? 1 : Math.max(0.0, 1 - (resistance.getAmplifier() + 1) * 0.2);
	}

	// Arrow.doPostHurtEffects (protected); the cancelled hit skips it. Base potion included, tipped scale 1/8.
	private static void arrowEffects(net.minecraft.world.entity.projectile.arrow.Arrow arrow, net.minecraft.world.entity.LivingEntity target) {
		net.minecraft.world.entity.Entity source = arrow.getEffectSource();
		float scale = arrow.getPickupItemStackOrigin().getOrDefault(DataComponents.POTION_DURATION_SCALE, 1F);
		arrow.getPotionContents().forEachEffect(effect -> target.addEffect(effect, source, org.bukkit.event.entity.EntityPotionEffectEvent.Cause.ARROW), scale);
	}

	private static void handleTridentHit(Trident trident, DamageData data) {
		ItemStack tridentItem = trident.getItemStack();
		trident.setVelocity(new Vector(0, -0.1, 0)); // Small downward velocity to make it drop

		// Riptide damage bonus (if thrown during rain/water)
		if(tridentItem.containsEnchantment(Enchantment.RIPTIDE)) {
			int riptideLevel = tridentItem.getEnchantmentLevel(Enchantment.RIPTIDE);
			data.originalDamage += riptideLevel * 2; // Bonus damage for riptide
		}
	}

	public static void customMobs(LivingEntity damagee, Entity damager, double originalDamage, DamageType type, DamageData data) {
		// A dragon mid-death is a corpse. Hitting one re-ran the whole death branch (phase flip, dragonDeathTime back
		// to 1, another death sound, XP drop and pin ticker), so a party still swinging restarted the 200-tick animation
		// every hit and it never finished dying. It also re-ran whenDamaged (Primal Dragon replayed its death dialogue and
		// advancement). Refused at both entry points.
		if(isDyingDragon(damagee)) return;
		if(damager instanceof Projectile projectile) {
			originalDamage = data.originalDamage;
			// stop stupidly annoying arrows
			if(projectile instanceof Trident trident) {
				handleTridentHit(trident, data);
			} else if(projectile instanceof AbstractArrow arrow) {
				if(arrow.getPierceLevel() == 0) {
					arrow.remove();
				} else {
					// DO NOT decrement pierce. Vanilla counts its own hits in AbstractArrow.onHitEntity
					// (piercingIgnoreEntityIds, discarded at getPierceLevel() + 1). Lowering it here counted each hit
					// twice: a Terminator arrow (pierce 4, "up to 5 foes") stopped dealing damage after 3 and the 4th
					// phased through.
					//
					// The velocity IS ours to restore: cancelling the event makes hurtOrSimulate return false, and
					// vanilla's miss branch reverses the arrow at 0.2 speed (the bounce off a mob). Scheduler tasks run
					// before entities tick, so next tick lands first; the client still renders one frame of the flip.
					Vector arrowSpeed = arrow.getVelocity();
					Utils.scheduleTask(() -> arrow.setVelocity(arrowSpeed), 1L);
				}
			}

			if(projectile instanceof SpectralArrow) {
				damagee.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 200, 0));
			}

			if(projectile instanceof CraftArrow a) {
				arrowEffects(a.getHandle(), ((CraftLivingEntity) damagee).getHandle());
			}

			if(projectile.getShooter() instanceof LivingEntity temp) {
				damager = temp;
			}
		}

		// apply custom damage to special mobs before going through with general damage
		boolean doContinue = true;
		try {
			CustomMob damageeMob = CustomMob.getMob(damagee);
			CustomMob damagerMob = CustomMob.getMob(damager);

			// this section controls when bosses are damaged
			if(damageeMob != null) {
				doContinue = damageeMob.whenDamaged(damagee, damager, originalDamage, type, data);
			}

			// this section controls when bosses deal damage
			if(damagerMob != null) {
				doContinue = damagerMob.whenDamaging(damagee, damager, originalDamage, type, data);
			}
			if(!data.isBlocking) {
				switch(damager) {
					case Wither ignored when skullImpact(data) -> damagee.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 200, 1));
					case CaveSpider ignored ->
							damagee.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 300, 0));
					case WitherSkeleton ignored when type == DamageType.MELEE ->
							damagee.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 200, 0));
					case Husk ignored -> damagee.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, 200, 0));
					case Shulker ignored ->
							damagee.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 200, 0));
					case null, default -> {
					}
				}
			}
		} catch(NullPointerException exception) {
			// continue
		}

		if((damagee instanceof Player p && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR)) || (damagee instanceof Wither wither && wither.getInvulnerableTicks() > 0)) {
			doContinue = false;
		}

		// PvP layer (config-gated, inert off pvp): no damage in an FFA safezone, a duel countdown, or from an
		// outsider in a duel.
		if(pvp.PvpHooks.shouldBlock(damagee, damager)) {
			doContinue = false;
		}

		if(type == DamageType.LETHAL_ABSOLUTE || doContinue || data.feedbackOnly) {
			calculateFinalDamage(damagee, damager, originalDamage, type, data);
		}
	}

	private static boolean skullImpact(DamageData data) {
		return data.e instanceof org.bukkit.event.entity.EntityDamageByEntityEvent hit
				&& hit.getDamager() instanceof org.bukkit.entity.WitherSkull
				&& hit.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.PROJECTILE;
	}

	public static void calculateFinalDamage(LivingEntity damagee, Entity damager, double finalDamage, DamageType type) {
		calculateFinalDamage(damagee, damager, finalDamage, type, new DamageData(damagee, damager, finalDamage));
	}

	/** A boss's bonus hit, from its {@code DamageData.onLanded}: RANGED, a {@link DamageData#bonus}. */
	public static void dealBonus(LivingEntity damagee, Entity damager, double damage) {
		DamageData data = new DamageData(damagee, damager, damage);
		data.bonus = true;
		calculateFinalDamage(damagee, damager, damage, DamageType.RANGED, data);
	}

	public static final double FALL_FLAT_REDUCTION = 1;
	public static final double FEATHER_FALLING_PER_LEVEL = 0.16;
	public static final double FALL_MULTIPLIER_FLOOR = 0.2;

	public static int featherFallingLevel(LivingEntity e) {
		EntityEquipment eq = e.getEquipment();
		return eq == null ? 0 : eq.getBoots().getEnchantmentLevel(Enchantment.FEATHER_FALLING);
	}

	public static double featherFallingMultiplier(LivingEntity e) {
		return Math.max(FALL_MULTIPLIER_FLOOR, 1 - featherFallingLevel(e) * FEATHER_FALLING_PER_LEVEL);
	}

	public static void calculateFinalDamage(LivingEntity damagee, Entity damager, double finalDamage, DamageType type, DamageData data) {
		if(isDyingDragon(damagee)) return; // see customMobs; a boss's whenDamaged calls in here directly
		dealDamage(damagee, damager, modifiedDamage(damagee, damager, finalDamage, type, data, true), type, data);
	}

	public static double projectedDamage(LivingEntity damagee, Entity damager, double damage, DamageType type, DamageData data) {
		return modifiedDamage(damagee, damager, damage, type, data, false);
	}

	private static double modifiedDamage(LivingEntity damagee, Entity damager, double finalDamage, DamageType type, DamageData data, boolean apply) {
		if(!(DamageType.isAbsoluteDamage(type))) {
			if(curledArmadillo(damagee)) {
				finalDamage = Math.max(0, (finalDamage - 1) / 2);
			}

			// bonus damage to withers from hyperion
			if(damagee instanceof Wither && (type == DamageType.MELEE || type == DamageType.MELEE_SWEEP) && damager instanceof Player p && Scylla.isScylla(p.getInventory().getItemInMainHand())) {
				finalDamage += witherBonus(type == DamageType.MELEE && data != null && data.isCrit);
			}

			// ice spray logic
			finalDamage *= IceSpray.damageTaken(damagee);

			// The share is the Hyperion's, not the tag's - a Manhunt Hyperion shields for as little as 5%.
			if(damagee.getScoreboardTags().contains("WitherShield")) {
				finalDamage *= 1 - Scylla.witherShieldReduction(damagee);
			}

			finalDamage *= HolyIce.damageTaken(damagee);

			if(damager instanceof LivingEntity entity1) {
				finalDamage *= IceSpray.damageDealt(entity1);
				finalDamage *= SwordOfBadHealth.damageMultiplier(entity1);

				finalDamage *= RagnarockAxe.damageMultiplier(entity1);
			}

			// Golden-sword piglins hit too hard for how often they spawn; shave 25%. Multiplicative, so the
			// sword's +3 and any vanilla difficulty scaling in the incoming damage scale with it.
			if(type == DamageType.MELEE && (damager instanceof Piglin piglin
					&& piglin.getEquipment().getItemInMainHand().getType() == Material.GOLDEN_SWORD) || (damager instanceof WitherSkeleton skeleton
					&& skeleton.getEquipment().getItemInMainHand().getType() == Material.STONE_SWORD)) {
				finalDamage *= 0.75;
			}

			if(type == DamageType.MELEE && damager instanceof Piglin piglin
					&& piglin.getEquipment().getItemInMainHand().getType().name().endsWith("_SPEAR")) {
				finalDamage *= 0.8;
			}

			// Thrown (shooter already swapped in by customMobs) or stabbed.
			if(damager instanceof Drowned drowned && (data.isTridentAttack
					|| (type == DamageType.MELEE && drowned.getEquipment().getItemInMainHand().getType() == Material.TRIDENT))) {
				finalDamage *= 0.8;
			}

			// shield logic (for weirdos).  Only a blow from the FRONT counts (blockedFromFront); the multiplier
			// is ours, not vanilla's (SHIELD_BLOCK_MULTIPLIER). Source is the projectile's position if known, else
			// the attacker's; the fallback is for DamageData built off a plain EntityDamageEvent, with no attacker.
			Location shieldSource = data.sourcePosition != null ? data.sourcePosition
					: (damager == null ? null : damager.getLocation());
			if(data.isBlocking && (type == DamageType.MELEE || type == DamageType.MELEE_SWEEP || type == DamageType.RANGED || type == DamageType.RANGED_SPECIAL)
					&& blockedFromFront(damagee, shieldSource)) {
				// Vanilla's test that the block did something: block sound (and no hurt sound) only if it took off > 0.
				boolean reduced = finalDamage > 0;
				finalDamage *= SHIELD_BLOCK_MULTIPLIER;
				// Vanilla only disables blocking on MELEE: it tests the DIRECT entity, a projectile for anything shot.
				if(reduced && apply) onShieldBlock(damagee, damager, type == DamageType.MELEE || type == DamageType.MELEE_SWEEP);
			}

			double breach = 0;
			if(damager instanceof LivingEntity entity && entity.getEquipment().getItemInMainHand().containsEnchantment(Enchantment.BREACH)) {
				breach = entity.getEquipment().getItemInMainHand().getEnchantmentLevel(Enchantment.BREACH);
			}

			boolean affectedByArmor = type == DamageType.MELEE || type == DamageType.MELEE_SWEEP || type == DamageType.RANGED || type == DamageType.RANGED_SPECIAL || type == DamageType.PLAYER_MAGIC || type == DamageType.ENVIRONMENTAL || type == DamageType.IFRAME_ENVIRONMENTAL;
			if(affectedByArmor) {
				finalDamage *= breachMultiplier(armorMultiplier(armorPoints(damagee)), breach);
			}

			finalDamage *= resistanceMultiplier(damagee);

			EntityEquipment eq = damagee.getEquipment();
			if(eq != null) {
				ItemStack helmet = eq.getHelmet();
				ItemStack chestplate = eq.getChestplate();
				ItemStack pants = eq.getLeggings();
				ItemStack boots = eq.getBoots();

				if(affectedByArmor && apply) {
					Utils.damageItem(damagee, helmet, Math.max(0.25, data.originalDamage / 33.33));
					if(chestplate.getType() != Material.ELYTRA) {
						Utils.damageItem(damagee, chestplate, Math.max(0.25, data.originalDamage / 12.5));
					}
					Utils.damageItem(damagee, pants, Math.max(0.25, data.originalDamage / 16.67));
					Utils.damageItem(damagee, boots, Math.max(0.25, data.originalDamage / 33.33));
				}

				finalDamage *= protectionMultiplier(protectionLevels(damagee));
				for(Enchantment protection : TYPED_PROTECTIONS) {
					if(typedProtectionApplies(protection, type, data)) {
						finalDamage *= typedProtectionMultiplier(typedProtectionLevels(damagee, protection));
					}
				}

				if(type == DamageType.FALL) {
					finalDamage *= featherFallingMultiplier(damagee);
					if(finalDamage < 1) {
						finalDamage = 0;
					}
				}
			}
		}
		return finalDamage;
	}

	// The MobEffectInstance.onMobHurt pass LivingEntity.hurtServer runs after a hit lands, which the cancelled event
	// skips: Infested's silverfish never came.
	private static void replayHurtEffects(LivingEntity damagee, DamageData data, double amount) {
		if(amount < 0) return;
		net.minecraft.world.entity.LivingEntity nms = ((CraftLivingEntity) damagee).getHandle();
		if(!(nms.level() instanceof ServerLevel level) || nms.getActiveEffects().isEmpty()) return;
		DamageSource source = data.e != null ? convertBukkitDamageSource(data.e.getDamageSource(), damagee) : nms.damageSources().generic();
		for(net.minecraft.world.effect.MobEffectInstance effect : List.copyOf(nms.getActiveEffects())) {
			effect.onMobHurt(level, nms, source, (float) amount);
		}
	}

	// The cancelled event never reaches the CombatTracker, so a tamed pet's death message to its owner read "Wolf died".
	private static void recordKillingBlow(LivingEntity damagee, Entity damager, DamageData data, double amount) {
		net.minecraft.world.entity.LivingEntity nms = ((CraftLivingEntity) damagee).getHandle();
		DamageSource source;
		if(data.e != null) source = convertBukkitDamageSource(data.e.getDamageSource(), damagee);
		else if(damager instanceof Player p) source = nms.damageSources().playerAttack(((CraftPlayer) p).getHandle());
		else if(damager instanceof LivingEntity le) source = nms.damageSources().mobAttack(((CraftLivingEntity) le).getHandle());
		else source = nms.damageSources().generic();
		nms.getCombatTracker().recordDamage(source, (float) amount);
	}

	// A curled armadillo's 0 is still a HIT in vanilla (Armadillo.hurtServer cuts to (d - 1) / 2, the event still
	// fires): hurt animation, its reduced hurt sound, onMobHurt. dealDamage drops every other 0.
	private static boolean curledArmadillo(LivingEntity e) {
		return e instanceof org.bukkit.entity.Armadillo a && ((CraftArmadillo) a).getHandle().isScared();
	}

	// Armadillo.actuallyHurt's tail, lost to the cancel: an attacker curls it, a panic cause uncurls it.
	private static void armadilloReaction(LivingEntity damagee, Entity damager, DamageData data) {
		if(!(damagee instanceof org.bukkit.entity.Armadillo a)) return;
		net.minecraft.world.entity.animal.armadillo.Armadillo nms = ((CraftArmadillo) a).getHandle();
		if(nms.isNoAi() || nms.isDeadOrDying()) return;
		if(damager instanceof LivingEntity) {
			nms.getBrain().setMemoryWithExpiry(net.minecraft.world.entity.ai.memory.MemoryModuleType.DANGER_DETECTED_RECENTLY, true, 80L);
			if(nms.canStayRolledUp()) nms.rollUp();
		} else if(data.e != null && convertBukkitDamageSource(data.e.getDamageSource(), damagee).is(net.minecraft.tags.DamageTypeTags.PANIC_ENVIRONMENTAL_CAUSES)) {
			nms.rollOut();
		}
	}

	// Undo Armadillo.hurtServer's cut; calculateFinalDamage redoes it, for sweep and every other hit too.
	private static void uncurl(LivingEntity entity, EntityDamageEvent e) {
		if(curledArmadillo(entity)) e.setDamage(e.getDamage() * 2 + 1);
	}

	private static void hurtEffects(LivingEntity damagee, DamageData data, boolean lethal) {
		net.minecraft.world.entity.LivingEntity nms = ((CraftLivingEntity) damagee).getHandle();
		float hurtYaw = 0.0F;
		if(data.sourcePosition != null) {
			double dx = data.sourcePosition.getX() - nms.getX();
			double dz = data.sourcePosition.getZ() - nms.getZ();
			if(dx * dx + dz * dz > 1.0E-7) {
				hurtYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - nms.getYRot() - 90.0);
			}
		}
		damagee.playHurtAnimation(hurtYaw);
		if(!(nms.level() instanceof ServerLevel level)) return;
		DamageSource source = data.e != null ? convertBukkitDamageSource(data.e.getDamageSource(), damagee) : nms.damageSources().generic();
		level.broadcastDamageEvent(nms, source);
		if(lethal) return;
		net.minecraft.sounds.SoundEvent sound = nms.getHurtSound(source);
		if(sound != null) {
			level.playSound(damagee instanceof Player ? nms : null, nms.getX(), nms.getY(), nms.getZ(), sound, nms.getSoundSource(), nms.getSoundVolume(), nms.getVoicePitch());
		}
	}

	private static final Map<DamageCause, String> DOT_COLOURS = Map.of(
			DamageCause.FIRE, "<gold>",
			DamageCause.FIRE_TICK, "<gold>",
			DamageCause.POISON, "<dark_green>",
			DamageCause.WITHER, "<black>");
	private static final int DOT_CREDIT_TICKS = 200;
	private record PlayerHit(UUID player, int tick) {}
	private static final Map<UUID, PlayerHit> lastPlayerHit = new HashMap<>();

	private static void notePlayerHit(LivingEntity damagee, Player attacker) {
		int now = net.minecraft.server.MinecraftServer.currentTick;
		if(lastPlayerHit.size() > 1000) lastPlayerHit.values().removeIf(hit -> now - hit.tick() > DOT_CREDIT_TICKS);
		lastPlayerHit.put(damagee.getUniqueId(), new PlayerHit(attacker.getUniqueId(), now));
	}

	@javax.annotation.Nullable
	static Player recentPlayerHit(LivingEntity damagee) {
		PlayerHit hit = lastPlayerHit.get(damagee.getUniqueId());
		if(hit == null || net.minecraft.server.MinecraftServer.currentTick - hit.tick() > DOT_CREDIT_TICKS) return null;
		return Bukkit.getPlayer(hit.player());
	}

	private static final int KILL_CREDIT_TICKS = 100;

	private static void noteKillCredit(LivingEntity damagee, Entity damager) {
		LivingEntity credit = damager instanceof LivingEntity living ? living
				: damager instanceof Projectile projectile && projectile.getShooter() instanceof LivingEntity shooter ? shooter : null;
		if(credit == null || credit.equals(damagee)) return;
		net.minecraft.world.entity.LivingEntity victim = ((CraftLivingEntity) damagee).getHandle();
		net.minecraft.world.entity.LivingEntity attacker = ((CraftLivingEntity) credit).getHandle();
		victim.setLastHurtByMob(attacker);
		if(attacker instanceof net.minecraft.world.entity.player.Player player) {
			victim.setLastHurtByPlayer(player, KILL_CREDIT_TICKS);
		}
	}

	private static void dealDamage(LivingEntity damagee, Entity damager, double finalDamage, DamageType type, DamageData data) {
		boolean livePlayer = damagee instanceof Player && !damagee.isDead();
		IFrameHit iFrameHit = iFrameHit(inIFrames(damagee, damager) && !data.bonus, type, livePlayer, lastHurt.getOrDefault(damagee, 0.0), finalDamage);
		if(iFrameHit.upgrade()) {
			lastHurt.put(damagee, finalDamage);
		} else if(iFrameHit.blocked() && livePlayer && type == DamageType.MELEE) {
			pvp.PvpHooks.trackHit(damagee, damager, 0.0, false, false, true);
		}
		boolean iFramed = iFrameHit.blocked();
		boolean upgrade = iFrameHit.upgrade();
		finalDamage = iFrameHit.damage();
		double hitDamage = finalDamage;
		boolean lands = (!damagee.isDead() || data.feedbackOnly) && (finalDamage > 0 || type == DamageType.RANGED || type == DamageType.RANGED_SPECIAL || curledArmadillo(damagee)) && !iFramed;
		// Before the hit, where whenDamaging used to deal it; it can kill, hence the second isDead check.
		if(lands && data.onLanded != null) {
			Runnable bonus = data.onLanded;
			data.onLanded = null;
			bonus.run();
		}
		if(lands && (!damagee.isDead() || data.feedbackOnly)) {
			// sweeping edge
			if(type == DamageType.MELEE && damager instanceof LivingEntity temp && temp.getEquipment().getItemInMainHand().containsEnchantment(Enchantment.SWEEPING_EDGE)) {
				int level = temp.getEquipment().getItemInMainHand().getEnchantmentLevel(Enchantment.SWEEPING_EDGE);
				List<Entity> entities = damagee.getNearbyEntities(2, 2, 2);
				List<EntityType> doNotKill = CustomItems.createList();
				for(Entity entity : entities) {
					if(!doNotKill.contains(entity.getType()) && !entity.equals(damager) && entity instanceof LivingEntity entity1 && entity1.getHealth() > 0) {
						customMobs(entity1, damager, data.originalDamage * 0.125 * level, DamageType.MELEE_SWEEP);
					}
				}
			}

			double absorption = damagee.getAbsorptionAmount();
			double oldHealth = damagee.getHealth();

			if(!upgrade && !data.bonus) hurtEffects(damagee, data, !data.feedbackOnly && finalDamage >= oldHealth + absorption);

			// What the blow landed, for abilities that report their own damage (Hyperion implosion counter). Set
			// here since it's the final figure: the absorption split below spends part of it and the health removed
			// is capped by what the target had left.
			data.damageDealt = finalDamage;
			Player numberFor = damager instanceof Player attacker ? attacker
					: damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter ? shooter : null;
			if(damagee instanceof Player hurt) {
				noteKillCredit(damagee, damager);
				if(finalDamage > 0) RagnarockAxe.interrupt(hurt);
			}
			String dotColour = null;
			if(numberFor != null) {
				notePlayerHit(damagee, numberFor);
				misc.BossHitters.record(damagee, numberFor);
			} else if(damager == null && data.e != null && DOT_COLOURS.containsKey(data.e.getCause())) {
				numberFor = recentPlayerHit(damagee);
				dotColour = DOT_COLOURS.get(data.e.getCause());
			}
			if(numberFor != null && (damagee instanceof Mob || damagee instanceof Player && !damagee.equals(numberFor))) {
				if(dotColour != null) {
					misc.DamageNumbers.show(damagee, finalDamage, dotColour, numberFor, damager);
				} else {
					// An i-frame upgrade lands only what it beats the last blow by, but a crit upgrade was still a crit: it
					// gets the crit number for the extra it dealt.
					boolean critNumber = data.isCrit || data.e instanceof EntityDamageByEntityEvent byEntity
							&& byEntity.getDamager() instanceof AbstractArrow arrow && arrow.isCritical();
					misc.DamageNumbers.show(damagee, finalDamage, critNumber, numberFor, damager);
				}
			}
			commands.VanillaDamageCommand.record(damagee, finalDamage);

			// PvP layer (config-gated, inert off the pvp server): record this hit for arena/duel combat stats.
			pvp.PvpHooks.trackHit(damagee, damager, finalDamage,
					type == DamageType.RANGED || type == DamageType.RANGED_SPECIAL,
					data.isCrit, // decided once at the damage event, already in finalDamage
					inIFrames(damagee, damager)); // landed during the victim's i-frames

			// Intelligence for a melee hit. Granted here, at the end of the pipeline, so a swing that deals nothing
			// (soaked to 0, blocked, i-framed, PvP-suppressed) pays nothing, and neither does an i-frame upgrade: only
			// the hit that starts the i-frames pays. Any living target pays, except in a
			// Manhunt, where it must be a player on the OPPOSING team: otherwise a Hunter farms mana off a cow, or two
			// teammates punch each other in a corner and out-regen anyone actually playing.
			if(finalDamage > 0 && type == DamageType.MELEE && !upgrade && damager instanceof Player p
					&& (!manhunt.Manhunt.active()
							|| (damagee instanceof Player victim && manhunt.Manhunt.opposingTeams(p, victim)))
					&& manhunt.Manhunt.claimMeleeIntel(p)) {
				try {
					Score score = Plugin.getIntelligence(p);
					if(score.getScore() < Plugin.maxIntelligence(p)) {
						score.setScore(score.getScore() + 1);
					}
					Plugin.sendIntelligenceBar(p, score);
				} catch(Exception exception) {
					Plugin.getInstance().getLogger().info("Could not find Intelligence objective!  Please do not delete the objective - it breaks the plugin");
					Bukkit.broadcast(Utils.msg("<red>Could not find Intelligence objective!  Please do not delete the objective - it breaks the plugin"));
					return;
				}
			}

			boolean isPhysicalHit = type == DamageType.MELEE || type == DamageType.MELEE_SWEEP || type == DamageType.RANGED || type == DamageType.RANGED_SPECIAL;
			// handle particles and wind burst
			if(damager instanceof Player p) {
				Location particleLoc = damagee.getLocation().add(0, damagee.getHeight() / 2, 0);
				ItemStack weapon = p.getEquipment().getItemInMainHand();

				// Crit particles on the TARGET (Player.crit), sound on the ATTACKER in the PLAYERS category
				// (Player.playServerSideSound), as vanilla does. It used to play from the victim with no category, so
				// it panned wrong and ignored the players slider.
				if(data.isCrit) {
					damagee.getWorld().spawnParticle(Particle.CRIT, particleLoc, 24);
					p.getWorld().playSound(p, Sound.ENTITY_PLAYER_ATTACK_CRIT, SoundCategory.PLAYERS, 1.0F, 1.0F);
				}

				// Enchanted hit particles
				if(!weapon.getEnchantments().isEmpty() && isPhysicalHit) {
					damagee.getWorld().spawnParticle(Particle.ENCHANTED_HIT, particleLoc, Math.min((int) (data.originalDamage * 8), 24));
				}

				// Damage Indicator particles
				if(data.originalDamage > 2 && isPhysicalHit) {
					damagee.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, particleLoc, Math.min((int) (data.originalDamage / 2), 24));
				}

				// Read once: the smash branch zeroes it, which used to leave Wind Burst (mace-only) seeing 0.
				boolean smashing = p.getFallDistance() >= 1.5;

				// Density enchantment - bonus smash damage on falling hits
				if(weapon.containsEnchantment(Enchantment.DENSITY) && smashing) {
					int densityLevel = weapon.getEnchantmentLevel(Enchantment.DENSITY);
					data.originalDamage += densityLevel * 0.5 * p.getFallDistance();
				}

				// Reset fall distance on Mace smash attack and spawn smash particles
				if(weapon.getType() == Material.MACE && smashing) {
					Location smashLoc = damagee.getLocation();
					damagee.getWorld().spawnParticle(Particle.EXPLOSION, smashLoc, 1);
					damagee.getWorld().spawnParticle(Particle.DUST_PLUME, smashLoc, 20, 0.5, 0.2, 0.5, 0.1);
					p.setFallDistance(0);
				}

				// Wind Burst mechanics
				if(weapon.containsEnchantment(Enchantment.WIND_BURST) && smashing) {
					int level = weapon.getEnchantmentLevel(Enchantment.WIND_BURST);

					// Launch player upward (scales with level and fall distance)
					double upwardVelocity = Math.min(0.5 + level * 0.5, 3.0);
					ServerPlayer serverPlayer = ((CraftPlayer) p).getHandle();
					serverPlayer.setOnGround(false);
					Vector current = currentVelocity(p);
					p.setVelocity(new Vector(current.getX(), upwardVelocity, current.getZ()));

					// Knockback nearby entities (radial burst)
					double radius = 3.0 + level;
					for(Entity nearby : damagee.getNearbyEntities(radius, radius, radius)) {
						if(nearby instanceof LivingEntity && nearby != p) {
							Vector knockback = nearby.getLocation().toVector().subtract(p.getLocation().toVector());
							knockback.setY(0);
							double dist = knockback.length();
							if(dist > 0) {
								knockback.normalize().multiply(1.0 + level * 0.5);
								knockback.setY(0.4);
								nearby.setVelocity(knockback);
							}
						}
					}
					// Also knockback the hit target
					Vector targetKB = damagee.getLocation().toVector().subtract(p.getLocation().toVector());
					targetKB.setY(0);
					if(targetKB.length() > 0) {
						targetKB.normalize().multiply(1.0 + level * 0.5);
						targetKB.setY(0.4);
						damagee.setVelocity(targetKB);
					}

					// Effects
					p.getWorld().spawnParticle(Particle.GUST_EMITTER_LARGE, p.getLocation(), 1);
					p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1.0F, 1.0F);
					p.setFallDistance(0);
				}

				// damage weapon if direct melee attack
				if(type == DamageType.MELEE) {
					Utils.damageItem(p, weapon, 1);
				}
			}

			// handle thorns
			if(damager instanceof LivingEntity && (type == DamageType.MELEE || type == DamageType.MELEE_SWEEP)) {
				EntityEquipment eq = damagee.getEquipment();
				if(eq != null) {
					Random random = Random.of(damagee.getWorld());
					int totalThornsLevel = 0;
					List<ItemStack> thornsArmor = new ArrayList<>();

					// Check all armor pieces for thorns
					ItemStack[] armorPieces = {eq.getHelmet(), eq.getChestplate(), eq.getLeggings(), eq.getBoots()};

					for(ItemStack armor : armorPieces) {
						if(armor == null || armor.getType() == Material.AIR) continue;

						int thornsLevel = armor.getEnchantmentLevel(Enchantment.THORNS);
						if(thornsLevel > 0) {
							totalThornsLevel += thornsLevel;
							thornsArmor.add(armor);
						}
					}

					if(totalThornsLevel > 0) {
						double activationChance = Math.min(totalThornsLevel * 0.15, 1.0);

						if(random.nextDouble() < activationChance) {
							// Calculate thorns damage (1-4 damage, higher levels increase max)
							int thornsDamage = random.nextInt(4) + 1;

							// Higher thorns levels can do more damage
							if(totalThornsLevel > 10) {
								thornsDamage += 2;
							} else if(totalThornsLevel > 5) {
								thornsDamage += 1;
							}

							customMobs((LivingEntity) damager, damagee, thornsDamage, DamageType.PLAYER_MAGIC);

							if(!thornsArmor.isEmpty()) {
								ItemStack armorToDamage = thornsArmor.get(random.nextInt(thornsArmor.size()));
								Utils.damageItem(damagee, armorToDamage, 1);
							}
						}
					}
				}
			}

			if(data.feedbackOnly) return;

			// armor stand override
			if(damagee instanceof ArmorStand) {
				if(type == DamageType.MELEE || type == DamageType.MELEE_SWEEP || type == DamageType.RANGED) {
					if(type != DamageType.MELEE_SWEEP) finalDamage = 11;
					type = DamageType.LETHAL_ABSOLUTE;
				} else {
					return;
				}
			}

			// fire aspect - should always apply if not blocking
			if(!data.isBlocking) {
				if(type == DamageType.MELEE && damager instanceof LivingEntity temp && temp.getEquipment().getItemInMainHand().containsEnchantment(Enchantment.FIRE_ASPECT)) {
					int level = temp.getEquipment().getItemInMainHand().getEnchantmentLevel(Enchantment.FIRE_ASPECT);
					damagee.setFireTicks(level * 80);
				} else if(data.flamingArrow) {
					damagee.setFireTicks(100);
				}
			}

			// handle raid mechanics
			if(damagee instanceof Raider raider) {
				net.minecraft.world.entity.raid.Raider nmsRaider = ((CraftRaider) raider).getHandle();
				net.minecraft.world.entity.raid.Raid nmsRaid = nmsRaider.getCurrentRaid();

				if(nmsRaid != null) {
					if(damager instanceof Player player) {
						ServerPlayer nmsPlayer = ((CraftPlayer) player).getHandle();
						nmsRaid.addHeroOfTheVillage(nmsPlayer);
					}
				} else {
					ServerLevel world = ((CraftWorld) raider.getWorld()).getHandle();
					Raids raids = world.getRaids();

					BlockPos pos = new BlockPos(raider.getLocation().getBlockX(), raider.getLocation().getBlockY(), raider.getLocation().getBlockZ());
					net.minecraft.world.entity.raid.Raid raidAtPos = raids.getNearbyRaid(pos, 128);

					if(raidAtPos != null) {
						if(damager instanceof Player player) {
							ServerPlayer nmsPlayer = ((CraftPlayer) player).getHandle();
							raidAtPos.addHeroOfTheVillage(nmsPlayer);
						}
					}
				}
			}
			if(finalDamage >= oldHealth + absorption) {
				// PvP layer: totems are kept, not consumed, in the FFA arena, where the kill is scored and the victim
				// respawns anyway. Always false off pvp / outside the arena.
				if(type != DamageType.LETHAL_ABSOLUTE && !pvp.PvpHooks.ignoresTotem(damagee) && (damagee.getEquipment().getItemInMainHand().getType().equals(Material.TOTEM_OF_UNDYING) || damagee.getEquipment().getItemInOffHand().getType().equals(Material.TOTEM_OF_UNDYING))) {
					if(damagee.getEquipment().getItemInMainHand().getType().equals(Material.TOTEM_OF_UNDYING)) {
						damagee.getEquipment().setItemInMainHand(new ItemStack(Material.AIR));
					} else if(damagee.getEquipment().getItemInOffHand().getType().equals(Material.TOTEM_OF_UNDYING)) {
						damagee.getEquipment().setItemInOffHand(new ItemStack(Material.AIR));
					}

					if(damagee instanceof Player p) {
						ServerPlayer serverPlayer = ((CraftPlayer) p).getHandle();
						serverPlayer.level().broadcastEntityEvent(serverPlayer, (byte) 35);

						ItemStack totemStack = new ItemStack(Material.TOTEM_OF_UNDYING);
						net.minecraft.world.item.ItemStack nmsTotem = CraftItemStack.asNMSCopy(totemStack);
						CriteriaTriggers.USED_TOTEM.trigger(serverPlayer, nmsTotem);
						serverPlayer.awardStat(Stats.ITEM_USED.get(nmsTotem.getItem()));
					}

					damagee.setHealth(1.0);
					// Totem sound to the player and nearby; entity event 35 doesn't reliably carry it here.
					Location totemLoc = damagee.getLocation();
					damagee.getWorld().playSound(totemLoc, Sound.ITEM_TOTEM_USE, 1.0F, 1.0F);
					if(damagee instanceof Player totemUser) {
						totemUser.playSound(totemLoc, Sound.ITEM_TOTEM_USE, 1.0F, 1.0F);
					}
					damagee.getActivePotionEffects().forEach(effect -> damagee.removePotionEffect(effect.getType()));
					damagee.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 900, 1));
					damagee.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 800, 0));
					damagee.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 100, 1));
					triggerAllRelevantAdvancements(damagee, damager, type, data.originalDamage, finalDamage, data.isBlocking, false, data);
				} else {
					// PvP layer (config-gated, inert off pvp): with no totem, a lethal blow ends the duel / scores the FFA
					// kill and revives the player. After the totem branch so arena kills don't bypass totems.
					// LETHAL_ABSOLUTE (/kill, void) is a draw in 1v1 and no death in FFA.
					if(pvp.PvpHooks.handleLethal(damagee, damager, type == DamageType.LETHAL_ABSOLUTE)) {
						return;
					}
					if(damagee instanceof EnderDragon dragon && data.e != null && data.e.getCause() == DamageCause.BLOCK_EXPLOSION) {
						if(damager == null) {
							damager = Utils.getNearestPlayer(dragon, 16);
						}
					}
					triggerAllRelevantAdvancements(damagee, damager, type, data.originalDamage, finalDamage, data.isBlocking, true, data);
					if(damagee instanceof Villager villager && damager instanceof Zombie) {
						villager.zombify();
						Utils.changeName(villager);
					} else {
						CustomDrops.loot(damagee, damager);

						// handle ender dragons specially
						if(damagee instanceof EnderDragon dragon) {
							if(!(dragon instanceof CraftEnderDragon)) return;
							dragon.addScoreboardTag(DYING_DRAGON_TAG); // a corpse from here on, see isDyingDragon
							dragon.getWorld().getEntitiesByClass(org.bukkit.entity.DragonFireball.class).forEach(Entity::remove);
							net.minecraft.world.entity.boss.enderdragon.EnderDragon nmsDragon = ((CraftEnderDragon) dragon).getHandle();
							nmsDragon.getPhaseManager().setPhase(EnderDragonPhase.DYING);
							DragonPhaseInstance phase = nmsDragon.getPhaseManager().getCurrentPhase();

							// force dragon's target location to its location
							if(phase instanceof DragonDeathPhase deathPhase) {
								try {
									Field targetField = DragonDeathPhase.class.getDeclaredField("targetLocation");
									targetField.setAccessible(true);
									Location l = dragon.getLocation();
									targetField.set(deathPhase, new Vec3(l.getX(), l.getY(), l.getZ()));

								} catch(Exception e) {
									e.printStackTrace();
								}
							}

							nmsDragon.setDeltaMovement(Vec3.ZERO);
							nmsDragon.setHealth(1.0F);

							// Set death time to 1 to start animation immediately
							try {
								Field deathTimeField = nmsDragon.getClass().getDeclaredField("dragonDeathTime");
								deathTimeField.setAccessible(true);
								deathTimeField.setInt(nmsDragon, 1);
							} catch(Exception e) {
								// Fallback
								Bukkit.getLogger().warning("Failed to force Dragon death animation.");
							}
							Utils.playGlobalSound(Sound.ENTITY_ENDER_DRAGON_DEATH);
							dragon.setSilent(true);
							Utils.scheduleTask(() -> spawnDragonXP(dragon.getLocation(), dragon.getScoreboardTags().contains("HardMode") ? 640000 : 64000), 190);

							// Pin the dragon at its kill spot for the animation: DYING otherwise paths it to the exit portal
							// first, so it flies off before the beams play. Cancel horizontal movement each tick, keep the rise.
							final double dragonPinX = dragon.getLocation().getX();
							final double dragonPinZ = dragon.getLocation().getZ();
							final int[] dragonPinTicks = {0};
							Bukkit.getScheduler().runTaskTimer(Plugin.getInstance(), task -> {
								if(nmsDragon.isRemoved() || ++dragonPinTicks[0] > 220) {
									task.cancel();
									return;
								}
								Vec3 m = nmsDragon.getDeltaMovement();
								nmsDragon.setDeltaMovement(0.0, Math.max(0.0, m.y), 0.0);
								nmsDragon.setPos(dragonPinX, nmsDragon.getY(), dragonPinZ);
							}, 1L, 1L);
						} else {
							// build death message before setHealth(0) so the PlayerDeathEvent handler can use it
							if(damagee instanceof Player p) {
								if(data.e != null) {
									DamageSource damageSource = convertBukkitDamageSource(data.e.getDamageSource(), p);
									ServerPlayer nmsPlayer = ((CraftPlayer) p).getHandle();
									Component message = damageSource.getLocalizedDeathMessage(nmsPlayer);
									nextDeathMessage = io.papermc.paper.adventure.PaperAdventure.asAdventure(message);
								} else {
									// Team display names, like vanilla's: a boss keeps its colours/shimmer, a player their rank prefix + colour.
									net.kyori.adventure.text.Component killer = damager != null ? damager.teamDisplayName() : net.kyori.adventure.text.Component.text("absolutely no one");
									net.kyori.adventure.text.Component who = p.teamDisplayName();
									nextDeathMessage = switch(type) {
										case MELEE, MELEE_SWEEP -> who.append(net.kyori.adventure.text.Component.text(" was slain by ")).append(killer);
										case RANGED -> who.append(net.kyori.adventure.text.Component.text(" was shot by ")).append(killer);
										case RANGED_SPECIAL -> who.append(net.kyori.adventure.text.Component.text(" was killed by ")).append(killer).append(net.kyori.adventure.text.Component.text("'s lasers"));
										case MAGIC, PLAYER_MAGIC -> who.append(net.kyori.adventure.text.Component.text(" was killed by ")).append(killer).append(net.kyori.adventure.text.Component.text("'s magic"));
										case ENVIRONMENTAL, IFRAME_ENVIRONMENTAL -> who.append(net.kyori.adventure.text.Component.text(" was killed by the world"));
										case FALL -> who.append(net.kyori.adventure.text.Component.text(" fell to their death"));
										case ABSOLUTE, LETHAL_ABSOLUTE -> who.append(net.kyori.adventure.text.Component.text(" fell out of the world"));
									};
								}
							} else {
								recordKillingBlow(damagee, damager, data, finalDamage);
							}
							replayHurtEffects(damagee, data, finalDamage);
							net.minecraft.world.entity.LivingEntity nmsDamagee = ((CraftLivingEntity) damagee).getHandle();
							nmsDamagee.silentDeath = false;
							damagee.setHealth(0.0);
							nmsDamagee.silentDeath = true;
						}
					}
				}
			} else {
				// absorption
				if(finalDamage > absorption) {
					damagee.setAbsorptionAmount(0.0);
					finalDamage -= absorption;
				} else {
					damagee.setAbsorptionAmount(absorption - finalDamage);
					finalDamage = 0.0;
				}

				// damage
				damagee.setHealth(oldHealth - finalDamage);
				replayHurtEffects(damagee, data, finalDamage);
				armadilloReaction(damagee, damager, data);
				if(!upgrade && !data.bonus && startsIFrames(type)) {
					setIFrames(damagee, damager);
					if(damagee instanceof Player) lastHurt.put(damagee, hitDamage);
				}
				// What vanilla counts toward a perch: player damage (any route here) and explosions.
				if(damagee instanceof EnderDragon dragon && (numberFor != null && dotColour == null
						|| data.e != null && (data.e.getCause() == DamageCause.BLOCK_EXPLOSION || data.e.getCause() == DamageCause.ENTITY_EXPLOSION))) {
					notePerchDamage(dragon, finalDamage);
				}

				if(damagee instanceof Mob && damager instanceof LivingEntity) {
					// Endermen shouldn't swarm the dragon over its breath/fireball AoE at the fountain; only a direct
					// MELEE hit pulls their aggro.
					boolean dragonAoeOnEnderman = damagee instanceof Enderman && damager instanceof EnderDragon && type != DamageType.MELEE;
					if(!(damagee instanceof Wolf wolf && damager instanceof Player player && wolf.getOwner() != null && wolf.getOwner().getUniqueId().equals(player.getUniqueId())) && !dragonAoeOnEnderman) {
						((Mob) damagee).setTarget((LivingEntity) damager);
					}
				}

				if(damagee instanceof Shulker shulker && damager instanceof Shulker) {
					handleShulkerDuplication(shulker);
				}

				if(damagee instanceof ArmorStand armorStand) {
					armorStand.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, -1, 255, true, false));
				}

				if(damagee instanceof EnderDragon dragon && data.e != null && data.e.getCause() == DamageCause.BLOCK_EXPLOSION) {
					damager = Utils.getNearestPlayer(dragon, 16);
				} else if(isPhysicalHit && damager != null && !upgrade && !data.bonus) {
					// apply knockback
					double antiKB = 1 - Objects.requireNonNull(damagee.getAttribute(Attribute.KNOCKBACK_RESISTANCE)).getValue();
					// Fully knockback-resistant (antiKB <= 0): motion untouched, as vanilla, and no sqrt of a non-positive.
					if(antiKB > 0) {
						int knockbackLevel = 0, punchLevel = 0;
						if(damager instanceof LivingEntity livingEntity) {
							knockbackLevel = livingEntity.getEquipment().getItemInMainHand().getEnchantmentLevel(Enchantment.KNOCKBACK);
							punchLevel = data.punchArrow;
						}
						// The crit the DAMAGE was priced with, not a fresh getFallDistance() test: that is looser than canCrit
						// (cooldown, ladder, water, crits enabled), so a half-charged falling swing got crit knockback on a
						// normal hit, and a falling MOB got the bonus.
						double modifiers = knockbackModifiers(type, knockbackLevel, punchLevel, data.isCrit,
								damager instanceof Player p && p.isSprinting(), data.isTermArrow, data.isBlocking);
						Knockback kb = knockback(antiKB, modifiers);
						double vertical = kb.vertical();
						double horizontal = kb.horizontal();

						// Calculate knockback direction from damager to damagee
						Vector knockbackDir = damagee.getLocation().toVector().subtract(damager.getLocation().toVector());

						// Normalize horizontal direction only (preserve Y=0 for horizontal KB)
						double horizontalDist = Math.sqrt(knockbackDir.getX() * knockbackDir.getX() + knockbackDir.getZ() * knockbackDir.getZ());
						if(horizontalDist > 0) {
							knockbackDir.setX(knockbackDir.getX() / horizontalDist);
							knockbackDir.setZ(knockbackDir.getZ() / horizontalDist);
						}

						// Apply knockback
						boolean termStack = data.isTermArrow && Integer.valueOf(MinecraftServer.currentTick).equals(lastTermKnockbackTick.get(damagee));
						Vector oldVelocity = termStack ? damagee.getVelocity() : currentVelocity(damagee);
						Vector newVelocity = knockbackVelocity(oldVelocity, knockbackDir, horizontal, vertical, damagee.isOnGround(), termStack);

						damagee.setVelocity(newVelocity);

						if(data.isTermArrow) {
							lastTermKnockbackTick.put(damagee, MinecraftServer.currentTick);
						}
					}
				}

				// change nametag health
				Utils.changeName(damagee);
				triggerAllRelevantAdvancements(damagee, damager, type, data.originalDamage, finalDamage, data.isBlocking, false, data);
			}
		}
	}

	public static void spawnDragonXP(Location deathLocation, int totalXP) {
		ServerLevel level = ((CraftWorld) deathLocation.getWorld()).getHandle();
		Vec3 pos = new Vec3(deathLocation.getX(), deathLocation.getY(), deathLocation.getZ());

		// 10 waves of 8%, every 5 ticks starting at tick 0
		for(int wave = 0; wave < 10; wave++) {
			int delay = wave * 5;
			Utils.scheduleTask(() -> awardUnmerged(level, pos, (int) Math.floor((float) totalXP * 0.08F)), delay);
		}

		// Final wave of 20% at tick 50
		Utils.scheduleTask(() -> awardUnmerged(level, pos, (int) Math.floor((float) totalXP * 0.2F)), 50);
	}

	private static final String UNMERGED_ORB = "UnmergedXP";

	// ExperienceOrb.award without its tryMergeToExisting, which bumps an existing orb's count and fires no event.
	private static void awardUnmerged(ServerLevel level, Vec3 pos, int amount) {
		while(amount > 0) {
			int value = net.minecraft.world.entity.ExperienceOrb.getExperienceValue(amount);
			amount -= value;
			net.minecraft.world.entity.ExperienceOrb orb = new net.minecraft.world.entity.ExperienceOrb(level, pos, Vec3.ZERO, value,
					org.bukkit.entity.ExperienceOrb.SpawnReason.CUSTOM, null, null);
			orb.addTag(UNMERGED_ORB);
			level.addFreshEntity(orb);
		}
	}

	// Spigot's merge-radius.exp (on add) and vanilla's scanForMerges (every 20 ticks) both go through this event.
	@EventHandler
	public void onOrbMerge(com.destroystokyo.paper.event.entity.ExperienceOrbMergeEvent e) {
		if(e.getMergeTarget().getScoreboardTags().contains(UNMERGED_ORB)
				|| e.getMergeSource().getScoreboardTags().contains(UNMERGED_ORB)) {
			e.setCancelled(true);
		}
	}

	private static void triggerAllRelevantAdvancements(LivingEntity victim, Entity attacker, DamageType type,
	                                                   double originalDamage, double finalDamage, boolean wasBlocked, boolean wasKilled, DamageData data) {
		DamageSource nmsSource;
		Entity causingEntity;
		if(data.e != null) {
			causingEntity = data.e.getDamageSource().getCausingEntity();
			nmsSource = convertBukkitDamageSource(data.e.getDamageSource(), victim);
		} else {
			org.bukkit.damage.DamageType bukkitType = switch(type) {
				case MELEE -> org.bukkit.damage.DamageType.MOB_ATTACK;
				case MELEE_SWEEP -> org.bukkit.damage.DamageType.PLAYER_ATTACK;
				case RANGED -> org.bukkit.damage.DamageType.ARROW;
				case RANGED_SPECIAL -> org.bukkit.damage.DamageType.SONIC_BOOM;
				case MAGIC, PLAYER_MAGIC -> org.bukkit.damage.DamageType.MAGIC;
				case ENVIRONMENTAL -> org.bukkit.damage.DamageType.FALLING_BLOCK;
				case IFRAME_ENVIRONMENTAL -> org.bukkit.damage.DamageType.ON_FIRE;
				case FALL -> org.bukkit.damage.DamageType.FALL;
				case ABSOLUTE -> org.bukkit.damage.DamageType.GENERIC;
				case LETHAL_ABSOLUTE -> org.bukkit.damage.DamageType.GENERIC_KILL;
			};
			causingEntity = attacker;
			nmsSource = convertBukkitDamageSource(org.bukkit.damage.DamageSource.builder(bukkitType).build(), victim);
		}

		if(attacker instanceof Player || causingEntity instanceof Player) {
			ServerPlayer serverPlayer;
			if(causingEntity instanceof Player p) {
				serverPlayer = ((CraftPlayer) p).getHandle();
			} else {
				serverPlayer = ((CraftPlayer) attacker).getHandle();
			}
			net.minecraft.world.entity.LivingEntity nmsVictim = ((CraftLivingEntity) victim).getHandle();


			if(wasKilled) {
				// 2. PLAYER_KILLED_ENTITY - Main kill advancement
				CriteriaTriggers.PLAYER_KILLED_ENTITY.trigger(serverPlayer, nmsVictim, nmsSource);

				// 5 & 6. Sculk catalyst triggers - only if sculk catalyst is nearby
				if(isSculkCatalystNearby(victim.getLocation())) {
					triggerVanillaSculkSpread(victim);
					CriteriaTriggers.KILL_MOB_NEAR_SCULK_CATALYST.trigger(serverPlayer, nmsVictim, nmsSource);
					CriteriaTriggers.KILL_MOB_NEAR_SCULK_CATALYST.trigger(serverPlayer, nmsVictim, nmsSource);
				}

				// 11. LIGHTNING_STRIKE - Improved lightning handling
				if(data.lightningInvolved && data.lightningBolt != null) {
					List<net.minecraft.world.entity.Entity> victims = List.of(nmsVictim);
					CriteriaTriggers.LIGHTNING_STRIKE.trigger(serverPlayer, data.lightningBolt, victims);
				}

			}
			// 1. PLAYER_HURT_ENTITY - Non-lethal damage
			CriteriaTriggers.PLAYER_HURT_ENTITY.trigger(serverPlayer, nmsVictim, nmsSource, (float) originalDamage, (float) finalDamage, wasBlocked);

			// 12. CHANNELED_LIGHTNING - Trident channeling
			if(data.isTridentAttack && data.tridentChanneling && data.lightningInvolved) {
				List<net.minecraft.world.entity.LivingEntity> victims = List.of(nmsVictim);
				CriteriaTriggers.CHANNELED_LIGHTNING.trigger(serverPlayer, victims);
			}
		}

		if(victim instanceof Player player) {
			ServerPlayer serverPlayer = ((CraftPlayer) player).getHandle();
			net.minecraft.world.entity.Entity nmsKiller = attacker != null ? ((CraftEntity) attacker).getHandle() : serverPlayer.getKillCredit();

			if(wasKilled) {
				// 4. ENTITY_KILLED_PLAYER - Player death
				if(nmsKiller != null) CriteriaTriggers.ENTITY_KILLED_PLAYER.trigger(serverPlayer, nmsKiller, nmsSource);

				// 7. USED_TOTEM - Already handled in your existing totem logic
				// (Keep your existing totem advancement trigger)

			} else {
				// 3. ENTITY_HURT_PLAYER - Player taking damage
				CriteriaTriggers.ENTITY_HURT_PLAYER.trigger(serverPlayer, nmsSource, (float) originalDamage, (float) finalDamage, wasBlocked);
			}
		}
		updatePlayerStatistics(victim, attacker, causingEntity, type, finalDamage, wasKilled);
	}

	private static void updatePlayerStatistics(LivingEntity victim, Entity attacker, Entity
			causingEntity, DamageType type, double finalDamage, boolean wasKilled) {
		// Player as attacker statistics
		Player attackingPlayer = null;
		if(causingEntity instanceof Player) {
			attackingPlayer = (Player) causingEntity;
		} else if(attacker instanceof Player) {
			attackingPlayer = (Player) attacker;
		}

		if(attackingPlayer != null) {
			ServerPlayer serverPlayer = ((CraftPlayer) attackingPlayer).getHandle();

			// Damage dealt
			serverPlayer.awardStat(Stats.DAMAGE_DEALT, Math.round((float) finalDamage * 10));

			if(wasKilled && !(victim instanceof Player)) {
				serverPlayer.awardStat(Stats.MOB_KILLS);
				serverPlayer.awardStat(Stats.ENTITY_KILLED.get(((CraftEntity) victim).getHandle().getType()));
			}

			// Weapon-specific statistics
			updateWeaponStatistics(serverPlayer, attacker, type);
		}

		// Player as victim statistics
		if(victim instanceof Player player) {
			ServerPlayer serverPlayer = ((CraftPlayer) player).getHandle();

			// Damage taken
			serverPlayer.awardStat(Stats.DAMAGE_TAKEN, Math.round((float) finalDamage * 10));
		}
	}

	private static void updateWeaponStatistics(ServerPlayer player, Entity attacker, DamageType type) {
		net.minecraft.world.item.ItemStack weapon = player.getMainHandItem();

		switch(type) {
			case RANGED -> {
				if(attacker instanceof Arrow) {
					// Bow/Crossbow usage
					if(weapon.getItem() == Items.BOW) {
						player.awardStat(Stats.ITEM_USED.get(Items.BOW));
					} else if(weapon.getItem() == Items.CROSSBOW) {
						player.awardStat(Stats.ITEM_USED.get(Items.CROSSBOW));
					}
				} else if(attacker instanceof Trident) {
					player.awardStat(Stats.ITEM_USED.get(Items.TRIDENT));
				}
			}

			case MELEE, MELEE_SWEEP -> {
				// Melee weapon usage
				if(!weapon.isEmpty()) {
					player.awardStat(Stats.ITEM_USED.get(weapon.getItem()));
				}
			}
		}
	}

	private static boolean isSculkCatalystNearby(Location location) {
		World world = location.getWorld();
		if(world == null) return false;

		// Check for sculk catalyst within 8 blocks (vanilla range)
		for(int x = -8; x <= 8; x++) {
			for(int y = -8; y <= 8; y++) {
				for(int z = -8; z <= 8; z++) {
					Location checkLoc = location.clone().add(x, y, z);
					if(checkLoc.getBlock().getType() == Material.SCULK_CATALYST) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static void triggerVanillaSculkSpread(LivingEntity victim) {
		Location deathLoc = victim.getLocation();
		ServerLevel level = ((CraftWorld) deathLoc.getWorld()).getHandle();
		BlockPos deathPos = new BlockPos(deathLoc.getBlockX(), deathLoc.getBlockY(), deathLoc.getBlockZ());

		Logger logger = Bukkit.getLogger();
		Filter originalFilter = logger.getFilter();

		logger.setFilter(record -> {
			if(record.getMessage().contains("PostProcessing")) {
				return false;
			}
			return originalFilter == null || originalFilter.isLoggable(record);
		});

		try {
			// Create a sculk spreader instance
			SculkSpreader spreader = SculkSpreader.createWorldGenSpreader();

			// Add charge at death location
			int experience = ((CraftLivingEntity) victim).getHandle().getExperienceReward(level, ((CraftLivingEntity) victim).getHandle());
			spreader.addCursors(deathPos, experience);

			// Update the spreader (this triggers the actual spreading)
			spreader.updateCursors(level, deathPos, level.getRandom(), true);
		} finally {
			logger.setFilter(originalFilter);
		}
	}

	private static void handleShulkerDuplication(Shulker victim) {
		// Check if health is below 50% threshold (vanilla requirement)
		if(victim.getHealth() > victim.getAttribute(Attribute.MAX_HEALTH).getValue() * 0.5) return;

		// Use NMS to trigger vanilla duplication logic
		net.minecraft.world.entity.monster.Shulker nmsShulker = ((CraftShulker) victim).getHandle();

		// This method handles all the vanilla logic:
		// - Finding valid teleport location
		// - Spawning new shulker with correct color
		// - Teleport attempts
		try {
			Method hitByShulkerBulletMethod = net.minecraft.world.entity.monster.Shulker.class.getDeclaredMethod("hitByShulkerBullet");
			hitByShulkerBulletMethod.setAccessible(true);
			hitByShulkerBulletMethod.invoke(nmsShulker);
		} catch(Exception exception) {
			// nothing here
		}
	}

	private static DamageSource convertBukkitDamageSource(org.bukkit.damage.DamageSource bukkitSource, LivingEntity
			victim) {
		DamageSources sources = ((CraftLivingEntity) victim).getHandle().damageSources();

		org.bukkit.damage.DamageType damageType = bukkitSource.getDamageType();
		Entity directEntity = bukkitSource.getDirectEntity();
		Entity causingEntity = bukkitSource.getCausingEntity();

		net.minecraft.world.entity.Entity nmsDirectEntity = directEntity != null ? ((CraftEntity) directEntity).getHandle() : null;
		net.minecraft.world.entity.Entity nmsCausingEntity = causingEntity != null ? ((CraftEntity) causingEntity).getHandle() : null;

		// Handle entity-based damage types first with proper fallbacks
		if(damageType == org.bukkit.damage.DamageType.PLAYER_ATTACK) {
			if(nmsCausingEntity instanceof ServerPlayer player) {
				return sources.playerAttack(player);
			}
			// Fallback if causing entity isn't a ServerPlayer
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.MOB_ATTACK) {
			if(nmsCausingEntity instanceof net.minecraft.world.entity.LivingEntity living) {
				return sources.mobAttack(living);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.ARROW) {
			if(nmsDirectEntity instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow) {
				return sources.arrow(arrow, nmsCausingEntity);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.FIREBALL) {
			if(nmsDirectEntity instanceof Fireball fireball) {
				return sources.fireball(fireball, nmsCausingEntity);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.UNATTRIBUTED_FIREBALL) {
			if(nmsDirectEntity instanceof Fireball fireball) {
				return sources.fireball(fireball, nmsCausingEntity);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.TRIDENT) {
			return sources.trident(nmsDirectEntity, nmsCausingEntity);

		} else if(damageType == org.bukkit.damage.DamageType.THORNS) {
			if(nmsCausingEntity != null) {
				return sources.thorns(nmsCausingEntity);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.EXPLOSION) {
			return sources.explosion(null, nmsCausingEntity);

		} else if(damageType == org.bukkit.damage.DamageType.PLAYER_EXPLOSION) {
			return sources.explosion(nmsCausingEntity, nmsCausingEntity);

		} else if(damageType == org.bukkit.damage.DamageType.MOB_PROJECTILE) {
			if(nmsCausingEntity instanceof net.minecraft.world.entity.LivingEntity living) {
				return sources.mobProjectile(nmsDirectEntity, living);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.FIREWORKS) {
			if(nmsDirectEntity instanceof FireworkRocketEntity firework) {
				return sources.fireworks(firework, nmsCausingEntity);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.WITHER_SKULL) {
			if(nmsDirectEntity instanceof WitherSkull witherSkull) {
				return sources.witherSkull(witherSkull, nmsCausingEntity);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.THROWN) {
			return sources.thrown(nmsDirectEntity, nmsCausingEntity);

		} else if(damageType == org.bukkit.damage.DamageType.INDIRECT_MAGIC) {
			return sources.indirectMagic(nmsDirectEntity, nmsCausingEntity);

		} else if(damageType == org.bukkit.damage.DamageType.FALLING_BLOCK) {
			if(nmsDirectEntity != null) {
				return sources.fallingBlock(nmsDirectEntity);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.FALLING_ANVIL) {
			if(nmsDirectEntity != null) {
				return sources.anvil(nmsDirectEntity);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.FALLING_STALACTITE) {
			if(nmsDirectEntity != null) {
				return sources.fallingStalactite(nmsDirectEntity);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.STING) {
			if(nmsCausingEntity instanceof net.minecraft.world.entity.LivingEntity living) {
				return sources.sting(living);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.MOB_ATTACK_NO_AGGRO) {
			if(nmsCausingEntity instanceof net.minecraft.world.entity.LivingEntity living) {
				return sources.noAggroMobAttack(living);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.SONIC_BOOM) {
			if(nmsCausingEntity != null) {
				return sources.sonicBoom(nmsCausingEntity);
			}
			return sources.generic();

		} else if(damageType == org.bukkit.damage.DamageType.WIND_CHARGE) {
			if(nmsDirectEntity instanceof AbstractWindCharge windCharge) {
				if(nmsCausingEntity instanceof net.minecraft.world.entity.LivingEntity living) {
					return sources.windCharge(windCharge, living);
				}
				return sources.windCharge(windCharge, null);
			}
			return sources.generic();
		} else if(damageType == org.bukkit.damage.DamageType.MACE_SMASH) {
			if(nmsCausingEntity != null) {
				return sources.mace(nmsCausingEntity);
			}
			return sources.generic();
		}

		// Simple damage types (no entity requirements)
		else if(damageType == org.bukkit.damage.DamageType.BAD_RESPAWN_POINT) {
			return sources.badRespawnPointExplosion(new Vec3(0, 0, 0));
		} else if(damageType == org.bukkit.damage.DamageType.IN_FIRE) {
			return sources.inFire();
		} else if(damageType == org.bukkit.damage.DamageType.LIGHTNING_BOLT) {
			return sources.lightningBolt();
		} else if(damageType == org.bukkit.damage.DamageType.ON_FIRE) {
			return sources.onFire();
		} else if(damageType == org.bukkit.damage.DamageType.LAVA) {
			return sources.lava();
		} else if(damageType == org.bukkit.damage.DamageType.HOT_FLOOR) {
			return sources.hotFloor();
		} else if(damageType == org.bukkit.damage.DamageType.CAMPFIRE) {
			return sources.campfire();
		} else if(damageType == org.bukkit.damage.DamageType.IN_WALL) {
			return sources.inWall();
		} else if(damageType == org.bukkit.damage.DamageType.CRAMMING) {
			return sources.cramming();
		} else if(damageType == org.bukkit.damage.DamageType.DROWN) {
			return sources.drown();
		} else if(damageType == org.bukkit.damage.DamageType.STARVE) {
			return sources.starve();
		} else if(damageType == org.bukkit.damage.DamageType.CACTUS) {
			return sources.cactus();
		} else if(damageType == org.bukkit.damage.DamageType.FALL) {
			return sources.fall();
		} else if(damageType == org.bukkit.damage.DamageType.FLY_INTO_WALL) {
			return sources.flyIntoWall();
		} else if(damageType == org.bukkit.damage.DamageType.OUT_OF_WORLD) {
			return sources.fellOutOfWorld();
		} else if(damageType == org.bukkit.damage.DamageType.GENERIC) {
			return sources.generic();
		} else if(damageType == org.bukkit.damage.DamageType.MAGIC) {
			return sources.magic();
		} else if(damageType == org.bukkit.damage.DamageType.WITHER) {
			return sources.wither();
		} else if(damageType == org.bukkit.damage.DamageType.DRAGON_BREATH) {
			return sources.dragonBreath();
		} else if(damageType == org.bukkit.damage.DamageType.DRY_OUT) {
			return sources.dryOut();
		} else if(damageType == org.bukkit.damage.DamageType.SWEET_BERRY_BUSH) {
			return sources.sweetBerryBush();
		} else if(damageType == org.bukkit.damage.DamageType.FREEZE) {
			return sources.freeze();
		} else if(damageType == org.bukkit.damage.DamageType.STALAGMITE) {
			return sources.stalagmite();
		} else if(damageType == org.bukkit.damage.DamageType.OUTSIDE_BORDER) {
			return sources.outOfBorder();
		} else if(damageType == org.bukkit.damage.DamageType.GENERIC_KILL) {
			return sources.genericKill();
		} else if(damageType == org.bukkit.damage.DamageType.ENDER_PEARL) {
			return sources.enderPearl();
		} else if(damageType == org.bukkit.damage.DamageType.SPIT) {
			if(nmsDirectEntity instanceof net.minecraft.world.entity.projectile.LlamaSpit spit
					&& nmsCausingEntity instanceof net.minecraft.world.entity.LivingEntity living) {
				return sources.spit(spit, living);
			}
			return sources.generic();
		} else if(damageType == org.bukkit.damage.DamageType.SPEAR) {
			try {
				java.lang.reflect.Method sourceMethod = DamageSources.class.getDeclaredMethod("source",
						net.minecraft.resources.ResourceKey.class,
						net.minecraft.world.entity.Entity.class,
						net.minecraft.world.entity.Entity.class);
				sourceMethod.setAccessible(true);
				return (DamageSource) sourceMethod.invoke(sources,
						net.minecraft.world.damagesource.DamageTypes.SPEAR, nmsDirectEntity, nmsCausingEntity);
			} catch(Exception ex) {
				ex.printStackTrace();
				return sources.generic();
			}
		}
		// Fallback for any unmapped damage types
		else {
			System.err.println("Unmapped damage type: " + damageType);
			System.err.println("Causing entity: " + (causingEntity != null ? causingEntity.getType() : "null"));
			System.err.println("Direct entity: " + (directEntity != null ? directEntity.getType() : "null"));
			return sources.generic();
		}
	}

	@EventHandler
	public void onEntityDamageByEntity(EntityDamageByEntityEvent e) {
		if(e.getEntity() instanceof EnderCrystal crystal && crystal.getScoreboardTags().contains("SkyblockBoss")) {
			e.setCancelled(true);
			if(e.getDamager() instanceof Player p) {
				crystal.remove();
				p.addScoreboardTag("HasCrystal");
				p.sendMessage(Utils.msg("<yellow>You have picked up an Energy Crystal!"));
			}

		} else if(e.getEntity() instanceof LivingEntity entity) {
			e.setCancelled(true);
			// Cancelling a wither skull's damage event makes vanilla DEFLECT it (visible bounce). Remove it on any
			// entity hit so it disappears like a normal impact; the custom damage below still lands.
			if(e.getDamager() instanceof org.bukkit.entity.WitherSkull skull) {
				skull.remove();
			}
			if(!entity.isDead()) {
				// Prevent boss-on-boss friendly fire (e.g. Sadan golems vs terracottas, giants vs giants)
				if(e.getDamager() instanceof Mob damagerMob && entity instanceof Mob entityMob
						&& damagerMob.getScoreboardTags().contains("SkyblockBoss")
						&& entityMob.getScoreboardTags().contains("SkyblockBoss")) {
					damagerMob.setTarget(Utils.getNearestPlayer(damagerMob));
					entityMob.setTarget(Utils.getNearestPlayer(entityMob));
					return;
				}
				DamageType type;
				switch(e.getCause()) {
					case ENTITY_ATTACK, ENTITY_EXPLOSION, THORNS -> type = DamageType.MELEE;
					case PROJECTILE -> type = DamageType.RANGED;
					case DRAGON_BREATH, MAGIC, SONIC_BOOM -> type = DamageType.MAGIC;
					case FALLING_BLOCK -> type = DamageType.ENVIRONMENTAL;
					case LIGHTNING -> type = DamageType.IFRAME_ENVIRONMENTAL;
					default -> {
						return;
					}
				}

				// A bonus bolt strikes on several ticks: only its first hit on each target counts.
				boolean bonusBolt = CustomMobs.isBonusBolt(e.getDamager());
				if(bonusBolt && !CustomMobs.firstBonusHit(e.getDamager(), entity)) return;

				// A player's i-frames are settled in dealDamage, which needs the blow priced first.
				if(!inIFrames(entity, e.getDamager()) || e.getDamager() instanceof AbstractArrow || entity instanceof Player || bonusBolt) {
					Entity damager = e.getDamager();
					uncurl(entity, e);

					// Normalize custom boss damage to remove vanilla difficulty scaling
					// Easy = 0.5x, Normal = 1x, Hard = 1.5x
					if(damager instanceof Mob && damager.getScoreboardTags().contains("SkyblockBoss") && (type == DamageType.MELEE || type == DamageType.RANGED)) {
						Difficulty difficulty = damager.getWorld().getDifficulty();
						double difficultyMultiplier = switch(difficulty) {
							case EASY -> 0.5;
							case HARD -> 1.5;
							default -> 1.0;
						};
						if(difficultyMultiplier != 1.0) {
							e.setDamage(e.getDamage() / difficultyMultiplier);
						}
					}

					// Melee is recomputed, not taken as vanilla left it; see rebuildMelee. ENTITY_ATTACK, not
					// DamageType.MELEE, which also covers thorns and explosions: this is about a swing.
					boolean crit = false;
					if(e.getCause() == DamageCause.ENTITY_ATTACK && damager instanceof LivingEntity attacker) {
						crit = damager instanceof Player p && canCrit(p, entity);
						e.setDamage(rebuildMelee(attacker, entity, e.getDamage(), crit, e.isCritical()));
					}

					// Crit rides on DamageData, not a second getFallDistance() test: it's already priced in above, and
					// particles, sound and PvP stats must all name the same blow.
					double boltDamage = CustomMobs.boltDamage(damager);
					if(boltDamage > 0) e.setDamage(boltDamage);

					DamageData data = new DamageData(e);
					data.isCrit = crit;
					data.bonus = bonusBolt;
					customMobs(entity, damager, e.getDamage(), type, data);
				}
			}
		}
	}

	// Vanilla's sprint/enchant push (Player.causeExtraKnockback) lifts boats and minecarts by 0.1.
	@EventHandler(ignoreCancelled = true)
	public void onVehiclePushed(io.papermc.paper.event.entity.EntityPushedByEntityAttackEvent e) {
		if(!(e.getEntity() instanceof Vehicle) || e.getEntity() instanceof LivingEntity) return;
		e.setKnockback(e.getKnockback().setY(0));
	}

	private final Map<LivingEntity, Long> noDamageTimes = new WeakHashMap<>();

	@EventHandler
	public void onEntityDamage(EntityDamageEvent e) {
		if(e.getEntity() instanceof LivingEntity entity) {
			e.setCancelled(true);
			// Enderman bosses are immune to water: skip drown damage. Teleport side is in StopBossesTeleporting.
			if(entity instanceof Enderman && entity.getScoreboardTags().contains("SkyblockBoss") && e.getCause() == DamageCause.DROWNING) {
				return;
			}
			DamageType type;
			switch(e.getCause()) {
				case BLOCK_EXPLOSION -> type = DamageType.MELEE;
				case POISON, WITHER -> type = DamageType.MAGIC;
				case CAMPFIRE, CONTACT, CRAMMING, DROWNING, DRYOUT, FIRE, FIRE_TICK, FREEZE, HOT_FLOOR, LAVA,
				     MELTING, STARVATION, SUFFOCATION -> type = DamageType.ENVIRONMENTAL;
				case CUSTOM -> type = DamageType.IFRAME_ENVIRONMENTAL;
				case FALL, FLY_INTO_WALL -> type = DamageType.FALL;
				case KILL, SUICIDE, VOID, WORLD_BORDER -> type = DamageType.LETHAL_ABSOLUTE;
				default -> {
					return;
				}
			}

			uncurl(entity, e);
			double damage = e.getDamage();
			if(e instanceof EntityDamageByBlockEvent byBlock) {
				damage = manhunt.Manhunt.bedDamage(byBlock, damage);
			}
			if(type == DamageType.FALL) {
				damage -= FALL_FLAT_REDUCTION;
			}

			long currentTime = System.currentTimeMillis();
			if(!noDamageTimes.containsKey(entity)) {
				noDamageTimes.put(entity, 0L);
			}
			long lastDamageTime = noDamageTimes.get(entity);

			if(currentTime - lastDamageTime > 490 || e.getCause().equals(DamageCause.KILL)) {
				customMobs(entity, null, damage, type, new DamageData(e));
				noDamageTimes.put(entity, currentTime);
			}

			if(entity.isDead() && !(entity instanceof Player)) {
				try {
					// KILLED, not Bukkit's remove() (DISCARDED): Oozing, Weaving and Wind Charged only fire on a kill.
					((CraftLivingEntity) entity).getHandle().remove(net.minecraft.world.entity.Entity.RemovalReason.KILLED,
							org.bukkit.event.entity.EntityRemoveEvent.Cause.DEATH);
				} catch(Exception exception) {
					// nothing
				}
			}
		}
	}

	@EventHandler
	public void onEntityDeath(EntityDeathEvent e) {
		noDamageTimes.remove(e.getEntity());
	}

	private static final Set<UUID> awaitingRespawn = new HashSet<>();

	@EventHandler(priority = EventPriority.LOWEST)
	public void onRepeatDeath(PlayerDeathEvent e) {
		if(awaitingRespawn.contains(e.getPlayer().getUniqueId())) {
			e.setReviveHealth(Double.MIN_VALUE);
			e.setCancelled(true);
		}
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onDeathDone(PlayerDeathEvent e) {
		awaitingRespawn.add(e.getPlayer().getUniqueId());
	}

	@EventHandler
	public void onRespawn(org.bukkit.event.player.PlayerRespawnEvent e) {
		awaitingRespawn.remove(e.getPlayer().getUniqueId());
	}

	@EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
	public void onPlayerDeath(PlayerDeathEvent e) {
		if(nextDeathMessage != null) {
			e.deathMessage(nextDeathMessage);
			nextDeathMessage = null;
		} else {
			e.deathMessage(null);
		}
	}
}