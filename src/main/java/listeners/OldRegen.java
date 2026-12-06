package listeners;

/*
 * Code obtained from OldCombatMechanics plugin
 * Github: https://github.com/kernitus/BukkitOldCombatMechanics/tree/master
 */

import misc.Utils;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;

public class OldRegen implements Listener {
	/** Server tick of each player's last natural heal. Ticks, not wall-clock ms: same 4s at 20 TPS, and still one heal
	 *  per 80 ticks under /tick sprint (ms gave ~no regen per tick there) or lag, as 1.8's own food timer did. */
	private final Map<UUID, Integer> healTicks = new WeakHashMap<>();
	private static final int HEAL_INTERVAL_TICKS = 80;

	@EventHandler
	public void onEntityRegainHealth(EntityRegainHealthEvent e) {
		if(e.getEntityType() != EntityType.PLAYER) {
			if(e.getEntity() instanceof LivingEntity entity) {
				if(entity.getScoreboardTags().contains("Invulnerable")) {
					e.setCancelled(true);
					return;
				}
				Utils.scheduleTask(() -> Utils.changeName(entity), 1L);
			}
			return;
		} else if(e.getRegainReason() != EntityRegainHealthEvent.RegainReason.SATIATED) {
			return;
		}

		Player p = (Player) e.getEntity();
		UUID playerId = p.getUniqueId();
		e.setCancelled(true);
		float previousExhaustion = p.getExhaustion();
		int currentTick = org.bukkit.Bukkit.getCurrentTick();
		boolean hasLastHealTime = healTicks.containsKey(playerId);
		int lastHealTick = healTicks.computeIfAbsent(playerId, id -> currentTick);

		if(hasLastHealTime && currentTick - lastHealTick < HEAL_INTERVAL_TICKS) {
			Utils.scheduleTask(() -> p.setExhaustion(previousExhaustion), 1L);
			return;
		}

		final double maxHealth = Objects.requireNonNull(p.getAttribute(Attribute.MAX_HEALTH)).getValue();
		final double playerHealth = p.getHealth();

		if(playerHealth < maxHealth) {
			p.setHealth(clamp(playerHealth + 1, 0.0, maxHealth));
			pvp.PvpHooks.trackHeal(p, 1);
			healTicks.put(playerId, currentTick);
		}

		final float exhaustionToApply = 3;

		Utils.scheduleTask(() -> {
			// We do this in the next tick because bukkit doesn't stop the exhaustion change when cancelling the event
			p.setExhaustion(previousExhaustion + exhaustionToApply);
		}, 1L);
	}

	@EventHandler
	public void onPlayerQuit(PlayerQuitEvent e) {
		healTicks.remove(e.getPlayer().getUniqueId());
	}

	public static double clamp(double value, double min, double max) {
		double realMin = Math.min(min, max);
		double realMax = Math.max(min, max);

		if(value < realMin) value = realMin;

		if(value > realMax) value = realMax;

		return value;
	}
}