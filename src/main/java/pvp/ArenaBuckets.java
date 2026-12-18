package pvp;

import io.papermc.paper.block.BlockPredicate;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemAdventurePredicate;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.inventory.ItemStack;

public final class ArenaBuckets implements Listener {
	public static ItemStack stamp(ItemStack it) {
		if (it == null || (it.getType() != Material.WATER_BUCKET && it.getType() != Material.BUCKET)) return it;
		it.setData(DataComponentTypes.CAN_PLACE_ON, ItemAdventurePredicate.itemAdventurePredicate()
				.addPredicate(BlockPredicate.predicate().build()).build());
		it.setData(DataComponentTypes.TOOLTIP_DISPLAY, TooltipDisplay.tooltipDisplay()
				.addHiddenComponents(DataComponentTypes.CAN_PLACE_ON).build());
		return it;
	}

	private static boolean stamped(ItemStack it) {
		return it != null && it.hasData(DataComponentTypes.CAN_PLACE_ON);
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onEmpty(PlayerBucketEmptyEvent e) {
		restamp(e);
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onFill(PlayerBucketFillEvent e) {
		restamp(e);
	}

	private static void restamp(PlayerBucketEvent e) {
		if (e.getHand() == null || !stamped(e.getPlayer().getInventory().getItem(e.getHand()))) return;
		ItemStack result = e.getItemStack();
		if (result != null) e.setItemStack(stamp(result.clone()));
	}
}
