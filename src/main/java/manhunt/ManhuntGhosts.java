package manhunt;

import items.misc.SavingGrace;
import misc.Menus;
import misc.Plugin;
import misc.Utils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;
import java.util.*;

/**
 * Runner deaths: a Speedrunner who dies with a teammate alive becomes a ghost (spectator, blind unless watching a live
 * teammate) instead of seeing the death screen; the last one alive dies normally. With {@code runner-revive} off a
 * ghost stays one until the match ends; on, a teammate's Saving Grace revives them after M7's 5s countdown.
 */
public final class ManhuntGhosts implements Listener {
	private static final int REVIVE_TICKS = 100;
	/** One tick longer than its 20-tick slot so titles don't flicker apart. */
	private static final int TITLE_STAY_TICKS = 21;
	private static final String MENU_TITLE = "Pick a teammate to revive";

	private record Revival(UUID reviver, String reviverName, Location fallback, int startedAt) {}

	/** By ghost. Not persisted: a restart mid-countdown refunds nothing, the ghost stays a ghost. */
	private static final Map<UUID, Revival> REVIVING = new LinkedHashMap<>();

	private static final PotionEffect BLIND = new PotionEffect(PotionEffectType.BLINDNESS, -1, 255, false, false, false);
	/** Resistance V: a revive on a reviver mid-fight would otherwise die again on arrival. */
	private static final PotionEffect REVIVE_PROTECTION = new PotionEffect(PotionEffectType.RESISTANCE, REVIVE_TICKS, 4);

	static void start() {
		Bukkit.getScheduler().runTaskTimer(Plugin.getInstance(), ManhuntGhosts::tick, 1L, 1L);
	}

	// ---- death ----------------------------------------------------------------------------------------

	/**
	 * After every other death handler (CustomDamage sets the message at HIGH, ManhuntListener demotes and tags drops at
	 * NORMAL). Cancelling skips the death screen and vanilla's drops, so drops, XP and inventory are done here.
	 */
	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onDeath(PlayerDeathEvent e) {
		Player p = e.getEntity();
		if(!Manhunt.active() || !Manhunt.isSpeedrunner(p)) return;
		Utils.playGlobalSound(Sound.BLOCK_NOTE_BLOCK_PLING, 2.0f, 0.5f);
		if(!teammateAlive(p)) return;

		e.setCancelled(true);
		AttributeInstance maxHealth = p.getAttribute(Attribute.MAX_HEALTH);
		e.setReviveHealth(maxHealth == null ? 20 : maxHealth.getValue());

		Location at = p.getLocation();
		ItemStack cursor = p.getItemOnCursor();
		p.setItemOnCursor(null);
		p.closeInventory();
		List<ItemStack> drops = new ArrayList<>(e.getDrops());
		if(!cursor.isEmpty()) drops.add(cursor);
		for(ItemStack item : drops) {
			if(item != null && !item.isEmpty()) at.getWorld().dropItemNaturally(at, item);
		}
		if(e.getDroppedExp() > 0) {
			int exp = e.getDroppedExp();
			at.getWorld().spawn(at, ExperienceOrb.class, orb -> orb.setExperience(exp));
		}
		if(!e.getKeepInventory()) {
			p.getInventory().clear();
			for(ItemStack kept : e.getItemsToKeep()) p.getInventory().addItem(kept);
		}
		if(!e.getKeepLevel()) {
			p.setLevel(e.getNewLevel());
			p.setExp(e.getNewExp());
			p.setTotalExperience(e.getNewTotalExp());
		}
		p.clearActivePotionEffects();
		p.setFireTicks(0);
		p.setFreezeTicks(0);
		p.setFallDistance(0);
		p.setArrowsInBody(0);
		p.setAbsorptionAmount(0);
		p.setFoodLevel(20);
		p.setSaturation(5);
		p.setExhaustion(0);

		Manhunt.addGhost(p);
		p.setGameMode(GameMode.SPECTATOR);
		p.addPotionEffect(BLIND);

		Component death = e.deathMessage() != null ? e.deathMessage()
				: p.teamDisplayName().append(Component.text(" died"));
		Bukkit.broadcast(Utils.msg("<red> ☠ ").append(death.colorIfAbsent(NamedTextColor.GRAY))
				.append(Utils.msg("<gray> and became a ghost.")));
	}

	private static boolean teammateAlive(Player p) {
		for(Player other : Manhunt.onlineSpeedrunners()) {
			if(!other.equals(p) && Manhunt.aliveSpeedrunner(other)) return true;
		}
		return false;
	}

	/** Out of ghost state, in place. Revival, start/reset and team changes. */
	static void unghost(Player p) {
		p.setGameMode(GameMode.SURVIVAL);
		p.removePotionEffect(PotionEffectType.BLINDNESS);
		p.clearTitle();
	}

	static void clearStrayBlind(Player p) {
		if(Manhunt.isGhost(p)) return;
		PotionEffect effect = p.getPotionEffect(PotionEffectType.BLINDNESS);
		if(effect != null && effect.isInfinite() && effect.getAmplifier() == BLIND.getAmplifier()) {
			p.removePotionEffect(PotionEffectType.BLINDNESS);
		}
	}

	// ---- ticker ---------------------------------------------------------------------------------------

	private static void tick() {
		for(UUID id : Manhunt.ghosts()) {
			Player p = Bukkit.getPlayer(id);
			if(p == null) continue;
			boolean watching = p.getSpectatorTarget() instanceof Player target && Manhunt.aliveSpeedrunner(target);
			boolean blind = p.hasPotionEffect(PotionEffectType.BLINDNESS);
			if(watching && blind) p.removePotionEffect(PotionEffectType.BLINDNESS);
			else if(!watching && !blind) p.addPotionEffect(BLIND);
		}

		if(REVIVING.isEmpty()) return;
		int now = Bukkit.getCurrentTick();
		for(Map.Entry<UUID, Revival> entry : new ArrayList<>(REVIVING.entrySet())) {
			Revival r = entry.getValue();
			Player ghost = Bukkit.getPlayer(entry.getKey());
			if(ghost == null || !Manhunt.isGhost(ghost)) {
				REVIVING.remove(entry.getKey());
				refund(r);
				continue;
			}
			int elapsed = now - r.startedAt();
			if(elapsed >= REVIVE_TICKS) revive(ghost, r);
			else if(elapsed > 0 && elapsed % 20 == 0) showReviveTitle(ghost, REVIVE_TICKS - elapsed);
		}
	}

	/** No fades: it's a clock and fading makes it look like it drifts. */
	private static void showReviveTitle(Player p, int ticksLeft) {
		p.showTitle(Title.title(
				Utils.msg("<yellow><bold>BEING REVIVED"),
				Utils.msg("<green>You will be revived in " + ticksLeft / 20 + "s."),
				Title.Times.times(Duration.ZERO, Duration.ofMillis(TITLE_STAY_TICKS * 50L), Duration.ZERO)));
	}

	/** On the reviver if they're still up, else where they used the item. Starts over: Stick, no mana, 5s Resistance V. */
	private static void revive(Player p, Revival r) {
		REVIVING.remove(p.getUniqueId());
		Manhunt.removeGhost(p);
		Player reviver = Bukkit.getPlayer(r.reviver());
		Location at = reviver != null && Manhunt.aliveSpeedrunner(reviver) ? reviver.getLocation() : r.fallback();
		unghost(p);
		p.teleport(at, PlayerTeleportEvent.TeleportCause.PLUGIN);
		p.setFallDistance(0);
		p.addPotionEffect(REVIVE_PROTECTION);
		Plugin.zeroIntelligence(p);
		Manhunt.equip(p);
		Manhunt.arrangeKit(p);
		Bukkit.broadcast(Utils.msg("<green> ❣ <gold><who> <green>was revived by <gold><by><green>!",
				Placeholder.unparsed("who", p.getName()), Placeholder.unparsed("by", r.reviverName())));
	}

	/** The ghost left or stopped being one mid-countdown: the Saving Grace goes back. */
	private static void refund(Revival r) {
		Player reviver = Bukkit.getPlayer(r.reviver());
		if(reviver == null) return;
		for(ItemStack over : reviver.getInventory().addItem(SavingGrace.getItem()).values()) {
			reviver.getWorld().dropItemNaturally(reviver.getLocation(), over);
		}
		reviver.sendMessage(Utils.msg("<red>The revive was cancelled; your Saving Grace was returned."));
	}

	// ---- menu -----------------------------------------------------------------------------------------

	private static final class Holder implements InventoryHolder {
		final List<UUID> targets = new ArrayList<>();
		Inventory inventory;

		@Override
		public Inventory getInventory() {
			return inventory;
		}
	}

	/** Online ghosts no one is reviving yet. Only Speedrunners have any: every ghost is one. */
	private static List<Player> revivable(Player p) {
		List<Player> out = new ArrayList<>();
		if(!Manhunt.active() || !Manhunt.isSpeedrunner(p)) return out;
		for(UUID id : Manhunt.ghosts()) {
			Player ghost = Bukkit.getPlayer(id);
			if(ghost != null && !REVIVING.containsKey(id)) out.add(ghost);
		}
		return out;
	}

	/** From the Saving Grace's right click. False (nothing opened) if there's no one to revive. */
	public static boolean openMenu(Player p) {
		List<Player> ghosts = revivable(p);
		if(ghosts.isEmpty()) {
			p.sendMessage(Utils.msg("<red>You have no dead teammates to revive!"));
			p.playSound(p, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0F, 0.50F);
			return false;
		}
		Holder holder = new Holder();
		int rows = Math.min(6, (ghosts.size() + 8) / 9);
		holder.inventory = Bukkit.createInventory(holder, rows * 9, Utils.msg("<dark_gray>" + MENU_TITLE));
		for(Player ghost : ghosts.subList(0, Math.min(ghosts.size(), rows * 9))) {
			ItemStack head = new ItemStack(Material.PLAYER_HEAD);
			SkullMeta meta = (SkullMeta) head.getItemMeta();
			meta.setPlayerProfile(ghost.getPlayerProfile());
			meta.displayName(Utils.mm("<gold>" + ghost.getName()));
			meta.lore(List.of(Utils.mm("<yellow>Click to revive!")));
			head.setItemMeta(meta);
			holder.inventory.setItem(holder.targets.size(), head);
			holder.targets.add(ghost.getUniqueId());
		}
		p.openInventory(holder.inventory);
		return true;
	}

	/** Re-checks everything: the menu may be stale. The item goes on the click, not on open. */
	@EventHandler
	public void onMenuClick(InventoryClickEvent e) {
		if(!(e.getInventory().getHolder() instanceof Holder holder)) return;
		if(Menus.ignoreDoubleClick(e)) return;
		e.setCancelled(true);
		if(!(e.getWhoClicked() instanceof Player p)) return;
		int slot = e.getRawSlot();
		if(slot < 0 || slot >= holder.targets.size()) return;
		p.closeInventory();

		Player ghost = Bukkit.getPlayer(holder.targets.get(slot));
		if(ghost == null || !revivable(p).contains(ghost) || !Manhunt.aliveSpeedrunner(p)) {
			p.sendMessage(Utils.msg("<red>That teammate can't be revived right now!"));
			return;
		}
		if(!takeOne(p)) {
			p.sendMessage(Utils.msg("<red>You need a Saving Grace to revive a teammate!"));
			return;
		}
		REVIVING.put(ghost.getUniqueId(), new Revival(p.getUniqueId(), p.getName(), p.getLocation(), Bukkit.getCurrentTick()));
		showReviveTitle(ghost, REVIVE_TICKS);
		p.sendMessage(Utils.msg("<green>Reviving <name>...", Placeholder.unparsed("name", ghost.getName())));
	}

	@EventHandler
	public void onMenuDrag(InventoryDragEvent e) {
		if(e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
	}

	/** Main hand first, then the rest of the inventory. */
	private static boolean takeOne(Player p) {
		PlayerInventory inventory = p.getInventory();
		int slot = SavingGrace.isSavingGrace(inventory.getItemInMainHand()) ? inventory.getHeldItemSlot() : -1;
		for(int i = 0; slot < 0 && i < inventory.getSize(); i++) {
			if(SavingGrace.isSavingGrace(inventory.getItem(i))) slot = i;
		}
		if(slot < 0) return false;
		ItemStack item = inventory.getItem(slot);
		item.setAmount(item.getAmount() - 1);
		inventory.setItem(slot, item.getAmount() <= 0 ? null : item);
		return true;
	}
}
