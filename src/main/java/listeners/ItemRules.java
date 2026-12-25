package listeners;

import items.AbilityItem;
import items.CustomItem;
import items.Fragged;
import misc.AddRecipes;
import misc.Plugin;
import misc.Utils;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Crafter;
import org.bukkit.entity.GlowItemFrame;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

public class ItemRules implements Listener {
	private static final Set<InventoryType> NO_CUSTOM_ITEMS = EnumSet.of(InventoryType.BREWING, InventoryType.MERCHANT,
			InventoryType.FURNACE, InventoryType.BLAST_FURNACE, InventoryType.SMOKER, InventoryType.BEACON,
			InventoryType.COMPOSTER);
	private static final Set<InventoryType> NO_MATERIALS = EnumSet.of(InventoryType.SMITHING, InventoryType.LOOM,
			InventoryType.CARTOGRAPHY, InventoryType.STONECUTTER, InventoryType.GRINDSTONE);
	private static final Set<Material> NO_CUSTOM_BLOCKS = EnumSet.of(Material.COMPOSTER, Material.FLOWER_POT,
			Material.DECORATED_POT, Material.CAULDRON, Material.WATER_CAULDRON);

	private static String id(@Nullable ItemStack item) {
		return item == null || item.isEmpty() ? "" : Utils.firstLorePlain(item);
	}

	private static boolean custom(@Nullable ItemStack item) {
		return id(item).startsWith("skyblock/");
	}

	private static boolean material(@Nullable ItemStack item) {
		String id = id(item);
		return (id.startsWith("skyblock/ingredient/") || id.startsWith("skyblock/summon/"))
				&& !(CustomItem.getItem(id) instanceof AbilityItem);
	}

	private static boolean blocked(InventoryType type, @Nullable ItemStack item) {
		return NO_CUSTOM_ITEMS.contains(type) && custom(item) || NO_MATERIALS.contains(type) && material(item);
	}

	@EventHandler(priority = EventPriority.NORMAL)
	public void onPrepareCraft(PrepareItemCraftEvent e) {
		ItemStack[] matrix = e.getInventory().getMatrix();
		String centre = AddRecipes.fraggedCentre(e.getRecipe());
		if(centre != null) {
			ItemStack item = matrix.length > 4 ? matrix[4] : null;
			if(item == null || Fragged.is(item) || !Fragged.matches(item, centre)) {
				e.getInventory().setResult(null);
				return;
			}
			e.getInventory().setResult(ItemReloader.toFragged(item, e.getView().getPlayer() instanceof Player p ? p : null));
			return;
		}
		if(vanillaWithCustom(e.getRecipe(), matrix)) e.getInventory().setResult(null);
	}

	@EventHandler(ignoreCancelled = true)
	public void onCrafterCraft(CrafterCraftEvent e) {
		if(e.getBlock().getState(false) instanceof Crafter crafter
				&& (AddRecipes.fraggedCentre(e.getRecipe()) != null || vanillaWithCustom(e.getRecipe(), crafter.getInventory().getContents()))) {
			e.setCancelled(true);
		}
	}

	private static boolean vanillaWithCustom(Recipe recipe, ItemStack[] grid) {
		if(recipe instanceof Keyed keyed && keyed.getKey().getNamespace()
				.equals(Plugin.getInstance().getName().toLowerCase(Locale.ROOT))) return false;
		for(ItemStack item : grid) {
			if(custom(item)) return true;
		}
		return false;
	}

	@EventHandler
	public void onResourcesReloaded(io.papermc.paper.event.server.ServerResourcesReloadedEvent e) {
		AddRecipes.installFraggedMatchers(Plugin.getInstance());
	}

	@EventHandler(ignoreCancelled = true)
	public void onPlace(BlockPlaceEvent e) {
		if(custom(e.getItemInHand())) e.setCancelled(true);
	}

	@EventHandler(ignoreCancelled = true)
	public void onConsume(PlayerItemConsumeEvent e) {
		if(custom(e.getItem())) e.setCancelled(true);
	}

	@EventHandler(priority = EventPriority.LOW)
	public void onInteract(PlayerInteractEvent e) {
		if(e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK || !custom(e.getItem())) return;
		if(material(e.getItem())) e.setUseItemInHand(Event.Result.DENY);
		Block b = e.getClickedBlock();
		if(b != null && (NO_CUSTOM_BLOCKS.contains(b.getType()) || b.getType().name().startsWith("POTTED_"))) {
			e.setUseInteractedBlock(Event.Result.DENY);
		}
	}

	@EventHandler(ignoreCancelled = true)
	public void onInteractEntity(PlayerInteractEntityEvent e) {
		if(e.getRightClicked() instanceof ItemFrame || e.getRightClicked() instanceof GlowItemFrame) return;
		if(material(e.getPlayer().getInventory().getItem(e.getHand()))) e.setCancelled(true);
	}

	@EventHandler(ignoreCancelled = true)
	public void onClick(InventoryClickEvent e) {
		Inventory top = e.getView().getTopInventory();
		InventoryType type = top.getType();
		if(!NO_CUSTOM_ITEMS.contains(type) && !NO_MATERIALS.contains(type)) return;
		boolean inTop = e.getClickedInventory() == top;
		boolean bad = inTop && blocked(type, e.getCursor())
				|| e.isShiftClick() && !inTop && blocked(type, e.getCurrentItem())
				|| inTop && e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0
						&& blocked(type, e.getWhoClicked().getInventory().getItem(e.getHotbarButton()))
				|| inTop && e.getClick() == ClickType.SWAP_OFFHAND && blocked(type, e.getWhoClicked().getInventory().getItemInOffHand());
		if(bad) e.setCancelled(true);
	}

	@EventHandler(ignoreCancelled = true)
	public void onDrag(InventoryDragEvent e) {
		Inventory top = e.getView().getTopInventory();
		if(!blocked(top.getType(), e.getOldCursor())) return;
		for(int slot : e.getRawSlots()) {
			if(slot < top.getSize()) {
				e.setCancelled(true);
				return;
			}
		}
	}

	@EventHandler(ignoreCancelled = true)
	public void onHopper(InventoryMoveItemEvent e) {
		if(blocked(e.getDestination().getType(), e.getItem())) e.setCancelled(true);
	}

	@EventHandler(ignoreCancelled = true)
	public void onDispense(BlockDispenseEvent e) {
		if(custom(e.getItem())) e.setCancelled(true);
	}

	@EventHandler(ignoreCancelled = true)
	public void onItemSpawn(ItemSpawnEvent e) {
		if(!custom(e.getEntity().getItemStack())) return;
		e.getEntity().setInvulnerable(true);
		e.getEntity().setUnlimitedLifetime(true);
	}

	@EventHandler(ignoreCancelled = true)
	public void onDespawn(ItemDespawnEvent e) {
		if(custom(e.getEntity().getItemStack())) e.setCancelled(true);
	}

	@EventHandler(ignoreCancelled = true)
	public void onItemDamage(EntityDamageEvent e) {
		if(e.getEntity() instanceof Item item && e.getCause() != EntityDamageEvent.DamageCause.VOID
				&& custom(item.getItemStack())) {
			e.setCancelled(true);
		}
	}

	@EventHandler(ignoreCancelled = true)
	public void onItemCombust(EntityCombustEvent e) {
		if(e.getEntity() instanceof Item item && custom(item.getItemStack())) e.setCancelled(true);
	}

	@EventHandler(ignoreCancelled = true)
	public void onMobPickup(EntityPickupItemEvent e) {
		if(!(e.getEntity() instanceof Player) && custom(e.getItem().getItemStack())) e.setCancelled(true);
	}
}
