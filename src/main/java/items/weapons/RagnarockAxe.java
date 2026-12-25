package items.weapons;

import items.Fragged;
import items.AbilityItem;
import misc.Plugin;
import misc.SkyblockId;
import misc.Utils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.inventory.meta.ItemMeta;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class RagnarockAxe implements AbilityItem {
	private static final int MANA_COST = 30;
	private static final int FRAGGED_MANA_COST = 27;
	private static final String COOLDOWN_TAG = "RagnarockCooldown";
	private static final int COOLDOWN = 400;
	public static final long CHANNEL_TICKS = 60L;
	public static final long FRAGGED_CHANNEL_TICKS = 56L;
	public static final long BUFF_TICKS = 200L;
	public static final long FRAGGED_BUFF_TICKS = 210L;
	public static final double DAMAGE_BONUS = 2;
	public static final double HURT_DAMAGE_BONUS = 1.33;
	private static final double BASE_DAMAGE = 1;

	private static final String ID = "skyblock/combat/ragnarock_axe";

	private static final Map<UUID, Channel> channelling = new HashMap<>();

	private record Channel(int start, boolean fragged) {}

	private static final Map<UUID, Buff> buffs = new HashMap<>();

	private record Buff(double multiplier, int endTick) {}

	public static ItemStack getItem() {
		return getItem(Map.of());
	}

	public static ItemStack getItem(Map<Enchantment, Integer> enchants) {
		return getItem(enchants, false);
	}

	public static ItemStack getItem(Map<Enchantment, Integer> enchants, boolean fragged) {
		long channel = fragged ? FRAGGED_CHANNEL_TICKS : CHANNEL_TICKS;
		long buff = fragged ? FRAGGED_BUFF_TICKS : BUFF_TICKS;
		ItemStack axe = new ItemStack(Material.GOLDEN_AXE);

		ItemMeta data = axe.getItemMeta();
		data.setUnbreakable(true);
		data.displayName(Utils.mm(Fragged.name("<dark_purple>Ragnarock Axe", fragged)));
		AttributeModifier attackSpeed = new AttributeModifier(new NamespacedKey(Plugin.getInstance(), "ragnarockModifier"), 100, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND);
		AttributeModifier attackDamage = new AttributeModifier(new NamespacedKey(Plugin.getInstance(), "ragnarockModifierDmg"), BASE_DAMAGE, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND);
		data.addAttributeModifier(Attribute.ATTACK_DAMAGE, attackDamage);
		data.addAttributeModifier(Attribute.ATTACK_SPEED, attackSpeed);
		data.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);

		List<Component> lore = new ArrayList<>();
		lore.add(Utils.mm(Fragged.id(ID, fragged)));
		lore.add(Utils.mm(""));
		lore.addAll(Utils.statLore(data, enchants));
		lore.addAll(Utils.bonusDamageLore(enchants));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<gold>Ability: Ragnarock <yellow><bold>RIGHT CLICK"));
		lore.add(Utils.mm("<gray>Begin a channel."));
		lore.add(Utils.mm("<gray>After not taking damage for <green>" + Utils.damageNumber(channel / 20.0) + "s<gray>, gain <green>"
				+ Utils.damageNumber(DAMAGE_BONUS) + "x"));
		lore.add(Utils.mm("<red>Damage<gray> for <green>" + Utils.damageNumber(buff / 20.0) + "s<gray>."));
		lore.add(Utils.mm("<gray>If you take damage, you only gain <green>" + Utils.damageNumber(HURT_DAMAGE_BONUS)
				+ "x<gray> damage."));
		lore.add(Utils.mm("<dark_gray>Intelligence Cost: <dark_aqua>" + (fragged ? FRAGGED_MANA_COST : MANA_COST)));
		lore.add(Utils.mm("<dark_gray>Cooldown: <green>" + COOLDOWN / 20 + "s"));
		lore.add(Utils.mm(""));
		lore.add(Utils.mm("<dark_purple><bold><obfuscated>a</obfuscated> EPIC AXE <obfuscated>a</obfuscated>"));

		data.lore(lore);
		axe.setItemMeta(data);
		Utils.setEnchantability(axe, Utils.SKYBLOCK_ENCHANTABILITY);
		axe.addUnsafeEnchantments(enchants);

		return SkyblockId.stamp(axe);
	}

	public static void interrupt(Player p) {
		Channel channel = channelling.remove(p.getUniqueId());
		if(channel == null) return;
		p.showTitle(Title.title(Utils.mm("<red><bold>RAG AXE CANCELLED"), Component.empty(),
				Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofMillis(2000), java.time.Duration.ZERO)));
		p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 1.0F, 1.0F);
		applyBuff(p, HURT_DAMAGE_BONUS, channel.fragged() ? FRAGGED_BUFF_TICKS : BUFF_TICKS);
	}

	private static void applyBuff(Player p, double multiplier, long ticks) {
		if(p.isDead()) return;
		buffs.put(p.getUniqueId(), new Buff(multiplier, Bukkit.getCurrentTick() + (int) ticks));
		p.sendMessage(Utils.msg("Gained <red>" + Utils.damageNumber(multiplier) + "x</red> damage!"));
	}

	public static double damageMultiplier(Entity e) {
		Buff buff = buffs.get(e.getUniqueId());
		if(buff == null) return 1;
		if(Bukkit.getCurrentTick() >= buff.endTick()) {
			buffs.remove(e.getUniqueId());
			return 1;
		}
		return buff.multiplier();
	}

	@Override
	public boolean hasLeftClickAbility() {
		return false;
	}

	@Override
	public boolean onRightClick(Player p) {
		UUID id = p.getUniqueId();
		int start = Bukkit.getCurrentTick();
		boolean fragged = Fragged.is(p.getInventory().getItemInMainHand());
		long channel = fragged ? FRAGGED_CHANNEL_TICKS : CHANNEL_TICKS;
		channelling.put(id, new Channel(start, fragged));
		sound(p, Sound.BLOCK_LEVER_CLICK, 2.0F);
		for(long click = 20; click < channel; click += 20) {
			Utils.scheduleTask(() -> {
				if(live(p, start)) sound(p, Sound.BLOCK_LEVER_CLICK, 2.0F);
			}, click);
		}
		Utils.scheduleTask(() -> {
			if(!live(p, start)) return;
			channelling.remove(id);
			sound(p, Sound.ENTITY_WOLF_WHINE, 1.5F);
			applyBuff(p, DAMAGE_BONUS, fragged ? FRAGGED_BUFF_TICKS : BUFF_TICKS);
		}, channel);
		return true;
	}

	private static boolean live(Player p, int start) {
		Channel c = channelling.get(p.getUniqueId());
		if(c != null && !p.isOnline()) channelling.remove(p.getUniqueId());
		return p.isOnline() && c != null && c.start() == start;
	}

	public static final class SwapOff implements Listener {
		@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
		public void onHeld(PlayerItemHeldEvent e) {
			if(!channelling.containsKey(e.getPlayer().getUniqueId())) return;
			if(!isAxe(e.getPlayer().getInventory().getItem(e.getNewSlot()))) interrupt(e.getPlayer());
		}

		@EventHandler(priority = EventPriority.MONITOR)
		public void onSlot(PlayerInventorySlotChangeEvent e) {
			Player p = e.getPlayer();
			if(!channelling.containsKey(p.getUniqueId()) || e.getSlot() != p.getInventory().getHeldItemSlot()) return;
			if(!isAxe(e.getNewItemStack())) interrupt(p);
		}

		private static boolean isAxe(ItemStack it) {
			return it != null && Fragged.matches(it, ID);
		}
	}

	private static void sound(Player p, Sound sound, float pitch) {
		p.getWorld().playSound(p, sound, SoundCategory.PLAYERS, 1.0F, pitch);
	}

	@Override
	public boolean onLeftClick(Player p) {
		return false;
	}

	public int manaCost() {
		return MANA_COST;
	}

	@Override
	public int manaCost(ItemStack item) {
		return Fragged.is(item) ? FRAGGED_MANA_COST : MANA_COST;
	}

	@Override
	public String cooldownTag() {
		return COOLDOWN_TAG;
	}

	@Override
	public int cooldown() {
		return COOLDOWN;
	}
}
