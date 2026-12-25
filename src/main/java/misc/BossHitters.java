package misc;

import mobs.CustomMob;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wither;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class BossHitters {
	private BossHitters() {}

	private static final Set<UUID> WITHER_LORDS = new HashSet<>();

	private static NamespacedKey key() {
		return new NamespacedKey(Plugin.getInstance(), "hitters");
	}

	public static void record(LivingEntity boss, Player player) {
		if(boss instanceof Wither && boss.getScoreboardTags().contains("WitherLord")) {
			WITHER_LORDS.add(player.getUniqueId());
			return;
		}
		if(CustomMob.getMob(boss) == null) return;
		PersistentDataContainer pdc = boss.getPersistentDataContainer();
		List<String> hitters = pdc.getOrDefault(key(), PersistentDataType.LIST.strings(), List.of());
		String id = player.getUniqueId().toString();
		if(hitters.contains(id)) return;
		List<String> updated = new ArrayList<>(hitters);
		updated.add(id);
		pdc.set(key(), PersistentDataType.LIST.strings(), updated);
	}

	public static boolean hit(LivingEntity boss, Player player) {
		return boss.getPersistentDataContainer().getOrDefault(key(), PersistentDataType.LIST.strings(), List.of())
				.contains(player.getUniqueId().toString());
	}

	public static void grant(String advancement, LivingEntity boss, @Nullable Player killer) {
		award(advancement, killer);
		for(String id : boss.getPersistentDataContainer().getOrDefault(key(), PersistentDataType.LIST.strings(), List.of())) {
			award(advancement, Bukkit.getPlayer(UUID.fromString(id)));
		}
	}

	public static void grantWitherLords(String advancement, @Nullable Player killer) {
		award(advancement, killer);
		for(UUID id : WITHER_LORDS) award(advancement, Bukkit.getPlayer(id));
		WITHER_LORDS.clear();
	}

	private static void award(String advancement, @Nullable Player player) {
		NamespacedKey key = NamespacedKey.fromString(advancement);
		Advancement adv = key == null ? null : Bukkit.getAdvancement(key);
		if(adv == null || player == null) return;
		AdvancementProgress progress = player.getAdvancementProgress(adv);
		for(String criterion : progress.getRemainingCriteria()) progress.awardCriteria(criterion);
	}

	public static void clearWitherLords() {
		WITHER_LORDS.clear();
	}
}
