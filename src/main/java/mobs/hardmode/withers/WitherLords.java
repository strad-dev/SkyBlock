package mobs.hardmode.withers;

import items.armor.WitherKingCrown;
import items.ingredients.Fragment;
import items.ingredients.witherLords.*;
import listeners.CustomDrops;
import listeners.CustomMobs;
import misc.BossHitters;
import misc.Random;
import misc.Utils;
import mobs.CustomMob;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.craftbukkit.entity.CraftWither;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Supplier;

import static misc.Utils.sendRareDropMessage;

public final class WitherLords {
	private WitherLords() {}

	public static final String TAG = "WitherLord";
	public static final double GUARD_SPEED = 0.4;
	public static final double INGREDIENT_CHANCE = 0.20;
	public static final double SECRETS_CHANCE = 0.10;
	public static final int HARD_FRAGMENT_MULTIPLIER = 2;
	public static final int LORDS = 4;
	public static final int WITHER_KING_STAR_MULTIPLIER = 2;

	public static boolean hard(Entity lord) {
		return lord.getScoreboardTags().contains("HardMode");
	}

	public static void setup(Wither wither, String key, double health, String name) {
		wither.getAttribute(Attribute.MAX_HEALTH).setBaseValue(health);
		wither.setHealth(health);
		wither.addScoreboardTag(key);
		wither.addScoreboardTag(TAG);
		wither.addScoreboardTag("SkyblockBoss");
		wither.setPersistent(true);
		wither.setPersistenceRequired(true);
		Utils.changeName(wither, name);
	}

	public static void progress(LivingEntity wither) {
		WitherBoss nms = ((CraftWither) wither).getHandle();
		nms.bossEvent.setProgress((float) (wither.getHealth() / wither.getAttribute(Attribute.MAX_HEALTH).getValue()));
	}

	@Nullable
	public static Player killer(LivingEntity lord, Entity damager) {
		return damager instanceof Player p ? p : Utils.getNearestPlayer(lord);
	}

	public static void spawnNext(LivingEntity from, Entity damager, String key, boolean hard) {
		Wither wither = (Wither) from.getWorld().spawnEntity(from.getLocation(), EntityType.WITHER);
		if(hard) wither.addScoreboardTag("HardMode");
		CustomMob.getMob(key).onSpawn(killer(from, damager), wither);
	}

	public static int lootingLevel(@Nullable Player p) {
		return p == null ? 0 : Math.min(5, p.getInventory().getItemInMainHand().getEnchantmentLevel(org.bukkit.enchantments.Enchantment.LOOTING));
	}

	public static int stars(Random random, int lootingLevel, boolean hard) {
		int stars = 0;
		for(int lord = 0; lord < LORDS; lord++) stars += 1 + random.nextInt(lootingLevel + 1);
		if(hard) stars += WITHER_KING_STAR_MULTIPLIER * (1 + random.nextInt(lootingLevel + 1));
		return stars;
	}

	public static void rollDrops(Location l, @Nullable Player p, int lootingLevel, boolean hard) {
		World world = l.getWorld();
		Random random = Random.of(world);
		double bonus = CustomDrops.lootingBonus(lootingLevel);
		int stars = stars(random, lootingLevel, hard);
		while(stars > 0) {
			int stack = Math.min(stars, 64);
			world.dropItemNaturally(l, new ItemStack(Material.NETHER_STAR, stack));
			stars -= stack;
		}
		List<Supplier<ItemStack>> ingredients = List.of(ShadowWarp::getItem, Implosion::getItem, WitherShield::getItem, Handle::getItem);
		List<Supplier<ItemStack>> secrets = List.of(MaxorSecrets::getItem, StormSecrets::getItem, GoldorSecrets::getItem, NecronSecrets::getItem);
		for(Supplier<ItemStack> item : ingredients) roll(world, l, p, random, INGREDIENT_CHANCE * bonus, item);
		for(Supplier<ItemStack> item : secrets) roll(world, l, p, random, SECRETS_CHANCE * bonus, item);
		if(hard) {
			ItemStack crown = WitherKingCrown.getItem();
			world.dropItemNaturally(l, crown);
			sendRareDropMessage(p, crown, "Crown of the Wither King");
			CustomDrops.dropFragments(l, p, Fragment.WITHER, lootingLevel, HARD_FRAGMENT_MULTIPLIER);
		}
		CustomMobs.updateWitherLordFight(false);
		if(p != null) p.sendMessage(Utils.msg("<gold>You have defeated the Wither Lords.  Congratulations!"));
		Utils.playGlobalSound(Sound.UI_TOAST_CHALLENGE_COMPLETE);
		if(hard) {
			BossHitters.grantWitherLords("skyblock:defeat_wither_lords", p);
		} else {
			BossHitters.clearWitherLords();
		}
	}

	private static void roll(World world, Location l, @Nullable Player p, Random random, double chance, Supplier<ItemStack> supplier) {
		if(random.nextDouble() >= chance) return;
		ItemStack item = supplier.get();
		world.dropItemNaturally(l, item);
		sendRareDropMessage(p, item, Utils.plain(item.getItemMeta().displayName()));
	}
}
