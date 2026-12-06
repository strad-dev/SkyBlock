package pvp;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public class DuelSpectateEndEvent extends Event {
	private static final HandlerList HANDLERS = new HandlerList();

	private final Player player;
	private final String reason;

	public DuelSpectateEndEvent(@NotNull Player player, @NotNull String reason) {
		this.player = player;
		this.reason = reason;
	}

	public @NotNull Player getPlayer() {
		return player;
	}

	public @NotNull String getReason() {
		return reason;
	}

	@Override
	public @NotNull HandlerList getHandlers() {
		return HANDLERS;
	}

	public static @NotNull HandlerList getHandlerList() {
		return HANDLERS;
	}
}
