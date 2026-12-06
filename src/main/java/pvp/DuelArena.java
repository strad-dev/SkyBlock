package pvp;

import org.bukkit.Location;

public record DuelArena(String name, Region bounds, Location spawnA, Location spawnB) {
}
