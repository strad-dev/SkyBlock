package items;

import misc.Utils;
import org.bukkit.inventory.ItemStack;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Fragged {
	private Fragged() {}

	public static final String PREFIX = "fragged_";
	public static final String SYMBOL = "⚚ ";
	private static final Pattern LEADING_TAGS = Pattern.compile("^((?:<[^>]+>)*)(.*)$", Pattern.DOTALL);

	public static final Set<String> FRAGGABLE = Set.of("skyblock/combat/scylla", "skyblock/combat/dark_claymore",
			"skyblock/combat/terminator", "skyblock/combat/warden_helmet", "skyblock/combat/wither_king_crown",
			"skyblock/combat/necron_elytra", "skyblock/combat/primal_chestplate", "skyblock/combat/goldor_pants",
			"skyblock/combat/necromancer_pants", "skyblock/combat/maxor_boots", "skyblock/combat/aspect_of_the_void",
			"skyblock/combat/ice_spray_wand", "skyblock/combat/divan_pickaxe", "skyblock/combat/wand_of_atonement",
			"skyblock/combat/holy_ice", "skyblock/combat/gyro", "skyblock/combat/bonzo_staff",
			"skyblock/combat/tactical_insertion", "skyblock/combat/sword_of_bad_health", "skyblock/combat/ragnarock_axe");

	public static boolean fraggable(String id) {
		return FRAGGABLE.contains(base(id));
	}

	public static String id(String base, boolean fragged) {
		if(!fragged || is(base)) return base;
		int slash = base.lastIndexOf('/');
		return base.substring(0, slash + 1) + PREFIX + base.substring(slash + 1);
	}

	public static boolean is(String id) {
		return id != null && id.substring(id.lastIndexOf('/') + 1).startsWith(PREFIX);
	}

	public static boolean is(ItemStack item) {
		return is(Utils.firstLorePlain(item));
	}

	public static String base(String id) {
		if(!is(id)) return id;
		int slash = id.lastIndexOf('/');
		return id.substring(0, slash + 1) + id.substring(slash + 1 + PREFIX.length());
	}

	public static boolean matches(ItemStack item, String baseId) {
		return baseId.equals(base(Utils.firstLorePlain(item)));
	}

	public static String name(String miniMessage, boolean fragged) {
		if(!fragged) return miniMessage;
		Matcher m = LEADING_TAGS.matcher(miniMessage);
		return m.matches() ? m.group(1) + SYMBOL + m.group(2) : SYMBOL + miniMessage;
	}
}
