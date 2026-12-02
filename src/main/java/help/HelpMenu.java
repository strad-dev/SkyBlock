package help;

import io.papermc.paper.datacomponent.DataComponentTypes;
import misc.MinecraftFont;
import misc.Menus;
import misc.Utils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

public class HelpMenu implements Listener {
	private static final int SIZE = 54;
	private static final int HEADER = 4;
	private static final int BODY_START = 9;
	private static final int CATEGORY_BODY_SIZE = 36;
	private static final int PREVIOUS_PAGE = 45;
	private static final int BACK = 48;
	private static final int CLOSE = 49;
	private static final int NEXT_PAGE = 53;

	private record Frame(HelpPage page, int pageIndex) {}

	private static final class Holder implements InventoryHolder {
		private final Frame frame;
		private final Deque<Frame> history;
		private Inventory inventory;

		private Holder(Frame frame, Deque<Frame> history) {
			this.frame = frame;
			this.history = history;
		}

		@Override public Inventory getInventory() { return inventory; }
	}

	public static void open(Player player) {
		open(player, new Frame(HelpTree.ROOT, 0), new ArrayDeque<>());
	}

	private static void open(Player player, Frame frame, Deque<Frame> history) {
		HelpPage page = frame.page();
		Holder holder = new Holder(frame, history);
		Inventory gui = Bukkit.createInventory(holder, SIZE, Utils.msg("<dark_gray>" + page.title()));
		holder.inventory = gui;

		ItemStack filler = HelpPage.named(Material.BLACK_STAINED_GLASS_PANE, " ");
		for (int i = 0; i < 9; i++) gui.setItem(i, filler);
		for (int i = 45; i < SIZE; i++) gui.setItem(i, filler);

		gui.setItem(HEADER, brief(page.icon().apply(player).clone()));

		if (page.isLeaf()) {
			boolean unlocked = page.unlockedFor(player);
			for (HelpContent.Entry entry : HelpContent.entries(page, frame.pageIndex())) {
				gui.setItem(entry.slot(), entry(entry, page, unlocked, player));
			}
		} else {
			List<HelpPage> children = page.visibleChildren();
			int start = frame.pageIndex() * CATEGORY_BODY_SIZE;
			for (int i = start; i < Math.min(start + CATEGORY_BODY_SIZE, children.size()); i++) {
				gui.setItem(BODY_START + i - start, brief(children.get(i).icon().apply(player).clone()));
			}
		}

		if (frame.pageIndex() > 0) gui.setItem(PREVIOUS_PAGE, button(Material.ARROW, "<green>Previous Page"));
		if (frame.pageIndex() + 1 < pageCount(page)) gui.setItem(NEXT_PAGE, button(Material.ARROW, "<green>Next Page"));
		if (!history.isEmpty()) gui.setItem(BACK, button(Material.ARROW, "<green>Go Back"));
		gui.setItem(CLOSE, button(Material.BARRIER, "<red>Close"));

		player.openInventory(gui);
	}

	private static int pageCount(HelpPage page) {
		if (page.isLeaf()) return HelpContent.pages(page);
		return Math.max(1, (page.visibleChildren().size() + CATEGORY_BODY_SIZE - 1) / CATEGORY_BODY_SIZE);
	}

	private static ItemStack entry(HelpContent.Entry entry, HelpPage page, boolean unlocked, Player player) {
		ItemStack item = HelpContent.icon(entry, player);
		Component rarity = rarityLine(item);
		List<Component> lore = new ArrayList<>();
		if (HelpContent.link(entry) != null) {
			if (rarity != null) {
				lore.add(rarity);
				lore.add(Component.empty());
			}
			lore.add(Utils.mm("<yellow>Click to view!"));
		} else if (entry.locked() && !unlocked) {
			lore.add(Utils.mm("<red>Kill this boss first!"));
		} else if (entry.text().isEmpty() && !entry.stats()) {
			if (rarity != null) lore.add(rarity);
		} else {
			if (entry.stats()) {
				ItemMeta pageItem = page.icon().apply(player).getItemMeta();
				if (pageItem != null) lore.addAll(Utils.statLore(pageItem));
				if (!entry.text().isEmpty()) lore.add(Component.empty());
			}
			for (String paragraph : entry.text()) {
				if (paragraph.isEmpty()) lore.add(Component.empty());
				else lore.addAll(MinecraftFont.wrapLore("<gray>" + paragraph));
			}
		}
		item.editMeta(meta -> {
			if (!entry.title().isEmpty()) meta.displayName(Utils.mm("<yellow>" + entry.title()));
			else if (!meta.hasDisplayName()) {
				String fallback = HelpContent.fallbackTitle(entry);
				Component name = fallback.isEmpty() ? item.effectiveName() : Component.text(fallback);
				meta.displayName(Utils.msg("<" + Utils.rarityColour(item) + "><name>", Placeholder.component("name", name))
						.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
			}
			meta.lore(lore);
		});
		return hideExtras(item);
	}

	@Nullable
	private static Component rarityLine(ItemStack item) {
		List<Component> own = item.lore();
		return own == null || own.isEmpty() ? null : own.getLast();
	}

	private static ItemStack brief(ItemStack item) {
		Component rarity = rarityLine(item);
		item.editMeta(meta -> meta.lore(rarity == null ? null : List.of(rarity)));
		return hideExtras(item);
	}

	private static ItemStack hideExtras(ItemStack item) {
		Utils.hideInTooltip(item, DataComponentTypes.ATTRIBUTE_MODIFIERS, DataComponentTypes.ENCHANTMENTS, DataComponentTypes.UNBREAKABLE);
		return item;
	}

	private static ItemStack button(Material material, String name) {
		ItemStack item = new ItemStack(material);
		item.editMeta(meta -> meta.displayName(Utils.mm(name)));
		return item;
	}

	private static void go(Player player, Holder holder, HelpPage target) {
		Deque<Frame> history = new ArrayDeque<>(holder.history);
		history.push(holder.frame);
		open(player, new Frame(target, 0), history);
	}

	@EventHandler
	public void onInventoryClick(InventoryClickEvent e) {
		if (!(e.getInventory().getHolder() instanceof Holder holder)) return;
		if (Menus.ignoreDoubleClick(e)) return;
		e.setCancelled(true);
		if (!(e.getWhoClicked() instanceof Player player)) return;

		int slot = e.getRawSlot();
		if (slot < 0 || slot >= SIZE || e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;

		Frame frame = holder.frame;
		HelpPage page = frame.page();
		int start = frame.pageIndex() * CATEGORY_BODY_SIZE;

		if (slot == CLOSE) {
			player.closeInventory();
		} else if (slot == BACK && !holder.history.isEmpty()) {
			Deque<Frame> history = new ArrayDeque<>(holder.history);
			open(player, history.pop(), history);
		} else if (slot == PREVIOUS_PAGE && frame.pageIndex() > 0) {
			open(player, new Frame(page, frame.pageIndex() - 1), holder.history);
		} else if (slot == NEXT_PAGE && frame.pageIndex() + 1 < pageCount(page)) {
			open(player, new Frame(page, frame.pageIndex() + 1), holder.history);
		} else if (page.isLeaf()) {
			for (HelpContent.Entry entry : HelpContent.entries(page, frame.pageIndex())) {
				HelpPage target = entry.slot() == slot ? HelpContent.link(entry) : null;
				if (target != null) go(player, holder, target);
			}
		} else if (slot >= BODY_START && slot < BODY_START + CATEGORY_BODY_SIZE) {
			List<HelpPage> children = page.visibleChildren();
			int index = start + slot - BODY_START;
			if (index < children.size()) go(player, holder, children.get(index));
		}
	}

	@EventHandler
	public void onInventoryDrag(InventoryDragEvent e) {
		if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
	}
}
