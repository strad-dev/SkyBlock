package help;

import items.armor.*;
import items.ingredients.mining.*;
import items.ingredients.misc.*;
import items.ingredients.witherLords.*;
import items.misc.*;
import items.summonItems.*;
import items.weapons.*;
import listeners.ItemReloader;
import manhunt.Manhunt;
import manhunt.ManhuntTier;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static help.HelpPage.category;
import static help.HelpPage.leaf;

public final class HelpTree {
	private HelpTree() {}

	public static final HelpPage ROOT = category("SkyBlock Help", Material.WRITABLE_BOOK,
			category("Items", Material.DIAMOND_SWORD,
					category("Armor", Material.DIAMOND_CHESTPLATE,
							item("Warden Helmet", WardenHelmet::getItem),
							item("Crown of the Wither King", WitherKingCrown::getItem),
							item("Necron's Elytra", NecronElytra::getItem),
							item("Primal Dragon Chestplate", PrimalDragonChestplate::getItem),
							item("Goldor's Leggings", GoldorLeggings::getItem),
							item("Necromancer Lord Leggings", NecromancerLordLeggings::getItem),
							item("Maxor's Boots", MaxorBoots::getItem)),
					category("Weapons", Material.IRON_SWORD,
							item("Hyperion", Scylla::getItem),
							item("Dark Claymore", Claymore::getItem),
							item("Terminator", Terminator::getItem),
							item("Sword of Bad Health", SwordOfBadHealth::getItem),
							item("Ragnarock Axe", RagnarockAxe::getItem)),
					category("Tools", Material.DIAMOND_PICKAXE,
							item("Divan's Pickaxe", DivanPickaxe::getItem)),
					category("Utility", Material.BLAZE_ROD,
							item("Aspect of the Void", AOTV::getItem),
							item("Ice Spray Wand", IceSpray::getItem),
							item("Wand of Restoration", WandOfRestoration::getItem),
							item("Wand of Atonement", WandOfAtonement::getItem),
							item("Holy Ice", HolyIce::getItem),
							item("Bonzo's Staff", BonzoStaff::getItem),
							item("Tactical Insertion", TacticalInsertion::getItem),
							item("Gyrokinetic Wand", GyrokineticWand::getItem)),
					category("Materials & Ingredients", Material.BLAZE_POWDER,
							category("Mining", Material.IRON_INGOT,
									item("Refined Iron", RefinedIron::getItem),
									item("Refined Gold", RefinedGold::getItem),
									item("Refined Lapis", RefinedLapis::getItem),
									item("Refined Redstone", RefinedRedstone::getItem),
									item("Refined Diamond", RefinedDiamond::getItem),
									item("Refined Emerald", RefinedEmerald::getItem),
									item("Refined Netherite", RefinedNetherite::getItem),
									item("Concentrated Stone", ConcentratedStone::getItem),
									item("Divan's Alloy", Alloy::getItem)),
							category("Enchanting", Material.ENCHANTING_TABLE, enchanting()),
							category("Combat", Material.BONE,
									category("Withers", Material.WITHER_SKELETON_SKULL,
											item("Necron's Handle", Handle::getItem),
											item("Shadow Warp", ShadowWarp::getItem),
											item("Implosion", Implosion::getItem),
											item("Wither Shield", WitherShield::getItem),
											item("Maxor's Secrets", MaxorSecrets::getItem),
											item("Storm's Secrets", StormSecrets::getItem),
											item("Goldor's Secrets", GoldorSecrets::getItem),
											item("Necron's Secrets", NecronSecrets::getItem)),
									category("Other", Material.ROTTEN_FLESH,
											item("Warden Heart", WardenHeart::getItem),
											item("Ancient Dragon Egg", AncientDragonEgg::getItem),
											item("Judgement Core", Core::getItem),
											item("Tessellated Ender Pearl", TessellatedPearl::getItem),
											item("Null Ovoid", NullOvoid::getItem),
											item("Null Blade", NullBlade::getItem),
											item("Braided Feather", BraidedFeather::getItem),
											item("Tarantula Silk", TarantulaSilk::getItem),
											item("Revenant Viscera", Viscera::getItem),
											item("Remnant of the Giant's Sword", GiantSwordRemnant::getItem),
											item("Necromancer's Brooch", NecromancerBrooch::getItem)),
							category("Fragments", Material.QUARTZ, fragments()))),
					category("Fragged Items", Material.NETHER_STAR, fragged()),
					category("Boss Summoning", Material.ZOMBIE_SPAWN_EGG,
							item("Atoned Flesh", AtonedFlesh::getItem),
							item("Spider Relic", SpiderRelic::getItem),
							item("Omega Egg", OmegaEgg::getItem),
							item("Corrupted Pearl", CorruptPearl::getItem),
							item("Antimatter", Antimatter::getItem),
							item("Giant Zombie Flesh", GiantZombieFlesh::getItem),
							item("Highly Infuriated Wither Skeleton Spawn Egg", HighlyInfuriatedWitherSkeletonSpawnEgg::getItem))),
			category("Mobs", Material.ZOMBIE_HEAD,
					category("Normal Mode", Material.IRON_SWORD,
							category("Ender Dragons", Material.DRAGON_HEAD,
									leaf("Young Dragon", Material.ENDER_DRAGON_SPAWN_EGG).lockedBy("minecraft:end/kill_dragon"),
									leaf("Old Dragon", Material.ENDER_DRAGON_SPAWN_EGG).lockedBy("minecraft:end/kill_dragon"),
									leaf("Wise Dragon", Material.ENDER_DRAGON_SPAWN_EGG).lockedBy("minecraft:end/kill_dragon"),
									leaf("Strong Dragon", Material.ENDER_DRAGON_SPAWN_EGG).lockedBy("minecraft:end/kill_dragon"),
									leaf("Protector Dragon", Material.ENDER_DRAGON_SPAWN_EGG).lockedBy("minecraft:end/kill_dragon"),
									leaf("Unstable Dragon", Material.ENDER_DRAGON_SPAWN_EGG).lockedBy("minecraft:end/kill_dragon"),
									leaf("Holy Dragon", Material.ENDER_DRAGON_SPAWN_EGG).lockedBy("minecraft:end/kill_dragon"),
									leaf("Superior Dragon", Material.ENDER_DRAGON_SPAWN_EGG).lockedBy("minecraft:end/kill_dragon")),
							category("Withers", Material.WITHER_SKELETON_SKULL,
									leaf("Wither Lords", Material.NETHER_STAR).lockedBy("minecraft:nether/summon_wither")),
							category("Other Mobs", Material.ZOMBIE_HEAD,
									leaf("Revenant Horror", Material.ZOMBIE_SPAWN_EGG).lockedBy("skyblock:defeat_revenant_horror"),
									leaf("Tarantula Broodfather", Material.SPIDER_SPAWN_EGG).lockedBy("skyblock:defeat_tarantula_broodfather"),
									leaf("Chickzilla", Material.CHICKEN_SPAWN_EGG).lockedBy("skyblock:defeat_chickzilla"),
									leaf("meloGnorI", Material.IRON_GOLEM_SPAWN_EGG).lockedBy("skyblock:defeat_melog_nori"),
									leaf("Sadan", Material.ZOMBIE_HEAD).lockedBy("skyblock:defeat_sadan"),
									leaf("Voidgloom Seraph", Material.ENDER_EYE).lockedBy("skyblock:defeat_voidgloom_seraph"),
									leaf("Highly Infuriated Wither Skeleton", Material.WITHER_SKELETON_SPAWN_EGG).lockedBy("minecraft:nether/get_wither_skull"))),
					category("Hard Mode", Material.OMINOUS_BOTTLE,
							category("Ender Dragons", Material.DRAGON_HEAD,
									leaf("Primal Dragon", Material.ENDER_DRAGON_SPAWN_EGG).lockedBy("skyblock:defeat_primal_dragon")),
							category("Withers", Material.WITHER_SKELETON_SKULL,
									leaf("Wither Lords (Hard Mode)", Material.NETHER_STAR).lockedBy("skyblock:defeat_wither_lords")),
							category("Other Mobs", Material.ZOMBIE_HEAD,
									leaf("Atoned Horror", Material.ZOMBIE_SPAWN_EGG).lockedBy("skyblock:defeat_atoned_horror"),
									leaf("Primordial Broodfather", Material.SPIDER_SPAWN_EGG).lockedBy("skyblock:defeat_primordial_broodfather"),
									leaf("Enraged Chickzilla", Material.CHICKEN_SPAWN_EGG).lockedBy("skyblock:defeat_hard_chickzilla"),
									leaf("Obfuscated meloGnorI", Material.IRON_GOLEM_SPAWN_EGG).lockedBy("skyblock:defeat_hard_melog_nori"),
									leaf("Sadan (Hard Mode)", Material.ZOMBIE_HEAD).lockedBy("skyblock:defeat_hard_sadan"),
									leaf("Voidcrazed Seraph", Material.ENDER_EYE).lockedBy("skyblock:defeat_voidcrazed_seraph")))),
			category("Mechanics", Material.COMPARATOR,
					leaf("Combat & Damage", Material.GOLDEN_SWORD),
					leaf("Defense & Armor", Material.IRON_CHESTPLATE),
					leaf("Shields", Material.SHIELD),
					leaf("Bows & Arrows", Material.BOW),
					leaf("Mana & Abilities", Material.LAPIS_LAZULI),
					leaf("Enchanting & Anvils", Material.ANVIL),
					leaf("Boss Spawning", Material.WITHER_ROSE),
					leaf("Hard Mode", Material.OMINOUS_BOTTLE),
					leaf("Drops & Loot", Material.CHEST),
					leaf("Mining", Material.GOLDEN_PICKAXE),
					leaf("Crafting & Smelting", Material.CRAFTING_TABLE),
					leaf("Health & Regeneration", Material.GOLDEN_APPLE)),
			category("Manhunt", Material.COMPASS,
					leaf("How to Play", Material.WRITABLE_BOOK),
					category("Manhunt Hyperion", Material.STICK, hyperionRungs()),
					item("Manhunt Compass", ManhuntCompass::getItem),
					leaf("Mana, Death & Rungs", Material.LAPIS_LAZULI),
					leaf("Speedrunner Hints", Material.FILLED_MAP),
					leaf("Rule Changes", Material.BOOK),
					leaf("Nether & Bartering", Material.GOLD_INGOT)).onlyIf(Manhunt::enabled));

	private static HelpPage item(String title, Supplier<ItemStack> item) {
		return leaf(title, p -> fresh(item.get(), p));
	}

	private static ItemStack fresh(ItemStack item, Player viewer) {
		ItemStack rebuilt = ItemReloader.refreshItem(item, viewer);
		return rebuilt == null ? item : rebuilt;
	}

	private static List<HelpPage> fragments() {
		List<HelpPage> out = new ArrayList<>();
		for (items.ingredients.Fragment fragment : items.ingredients.Fragment.values()) {
			out.add(item(fragment.displayName(), fragment::getItem));
		}
		return out;
	}

	private static List<HelpPage> fragged() {
		List<HelpPage> out = new ArrayList<>();
		fragged(out, "Hyperion", Scylla::getItem);
		fragged(out, "Dark Claymore", Claymore::getItem);
		fragged(out, "Terminator", Terminator::getItem);
		fragged(out, "Sword of Bad Health", SwordOfBadHealth::getItem);
		fragged(out, "Ragnarock Axe", RagnarockAxe::getItem);
		fragged(out, "Warden Helmet", WardenHelmet::getItem);
		fragged(out, "Crown of the Wither King", WitherKingCrown::getItem);
		fragged(out, "Necron's Elytra", NecronElytra::getItem);
		fragged(out, "Primal Dragon Chestplate", PrimalDragonChestplate::getItem);
		fragged(out, "Goldor's Leggings", GoldorLeggings::getItem);
		fragged(out, "Necromancer Lord Leggings", NecromancerLordLeggings::getItem);
		fragged(out, "Maxor's Boots", MaxorBoots::getItem);
		fragged(out, "Divan's Pickaxe", DivanPickaxe::getItem);
		fragged(out, "Aspect of the Void", AOTV::getItem);
		fragged(out, "Ice Spray Wand", IceSpray::getItem);
		fragged(out, "Wand of Atonement", WandOfAtonement::getItem);
		fragged(out, "Holy Ice", HolyIce::getItem);
		fragged(out, "Bonzo's Staff", BonzoStaff::getItem);
		fragged(out, "Tactical Insertion", TacticalInsertion::getItem);
		fragged(out, "Gyrokinetic Wand", GyrokineticWand::getItem);
		return out;
	}

	private static void fragged(List<HelpPage> out, String name, Supplier<ItemStack> item) {
		out.add(leaf("Fragged " + name, p -> {
			ItemStack fragged = ItemReloader.toFragged(item.get(), p);
			return fragged == null ? item.get() : fragged;
		}));
	}

	private static List<HelpPage> enchanting() {
		List<HelpPage> out = new ArrayList<>();
		out.add(item("Enchantment Upgrader", EnchantmentUpgrader::getItem));
		books(out, "Sharpness", Enchantment.SHARPNESS, 6, 7);
		books(out, "Smite", Enchantment.SMITE, 6, 7);
		books(out, "Bane of Arthropods", Enchantment.BANE_OF_ARTHROPODS, 6, 7);
		books(out, "Power", Enchantment.POWER, 6, 7);
		books(out, "Looting", Enchantment.LOOTING, 4, 5);
		books(out, "Sweeping Edge", Enchantment.SWEEPING_EDGE, 4, 4);
		books(out, "Efficiency", Enchantment.EFFICIENCY, 6, 6);
		books(out, "Fortune", Enchantment.FORTUNE, 4, 4);
		books(out, "Protection", Enchantment.PROTECTION, 5, 5);
		books(out, "Feather Falling", Enchantment.FEATHER_FALLING, 5, 5);
		return out;
	}

	private static void books(List<HelpPage> out, String name, Enchantment enchantment, int from, int to) {
		for (int level = from; level <= to; level++) {
			int l = level;
			out.add(leaf(name + " " + roman(level), p -> {
				ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
				EnchantmentStorageMeta meta = (EnchantmentStorageMeta) book.getItemMeta();
				meta.addStoredEnchant(enchantment, l, true);
				book.setItemMeta(meta);
				return book;
			}));
		}
	}

	private static String roman(int n) {
		return switch (n) {
			case 4 -> "IV";
			case 5 -> "V";
			case 6 -> "VI";
			case 7 -> "VII";
			default -> String.valueOf(n);
		};
	}

	private static List<HelpPage> hyperionRungs() {
		List<HelpPage> out = new ArrayList<>();
		for (ManhuntTier tier : ManhuntTier.values()) {
			out.add(item(tier.displayName(), () -> ManhuntHyperion.getItem(tier)));
		}
		return out;
	}
}
