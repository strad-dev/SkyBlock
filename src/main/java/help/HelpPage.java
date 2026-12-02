package help;

import misc.Utils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

public record HelpPage(String title, Function<Player, ItemStack> icon, List<HelpPage> children, BooleanSupplier visible,
		@Nullable String advancement) {
	public static HelpPage category(String title, Material icon, HelpPage... children) {
		return new HelpPage(title, p -> named(icon, title), List.of(children), () -> true, null);
	}

	public static HelpPage category(String title, Material icon, List<HelpPage> children) {
		return new HelpPage(title, p -> named(icon, title), List.copyOf(children), () -> true, null);
	}

	public static HelpPage leaf(String title, Material icon) {
		return new HelpPage(title, p -> named(icon, title), List.of(), () -> true, null);
	}

	public static HelpPage leaf(String title, Function<Player, ItemStack> icon) {
		return new HelpPage(title, icon, List.of(), () -> true, null);
	}

	public HelpPage onlyIf(BooleanSupplier condition) {
		return new HelpPage(title, icon, children, condition, advancement);
	}

	public HelpPage lockedBy(String advancement) {
		return new HelpPage(title, icon, children, visible, advancement);
	}

	public boolean unlockedFor(Player player) {
		if (advancement == null) return true;
		NamespacedKey key = NamespacedKey.fromString(advancement);
		Advancement adv = key == null ? null : Bukkit.getAdvancement(key);
		return adv == null || player.getAdvancementProgress(adv).isDone();
	}

	public boolean isLeaf() {
		return children.isEmpty();
	}

	public List<HelpPage> visibleChildren() {
		return children.stream().filter(c -> c.visible.getAsBoolean()).toList();
	}

	static ItemStack named(Material material, String name) {
		ItemStack item = new ItemStack(material);
		ItemMeta meta = item.getItemMeta();
		meta.displayName(Utils.mm("<green>" + name));
		meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
		item.setItemMeta(meta);
		return item;
	}
}
