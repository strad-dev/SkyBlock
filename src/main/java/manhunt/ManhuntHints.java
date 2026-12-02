package manhunt;

import manhunt.structures.LiveWorld;
import manhunt.structures.LootRule;
import manhunt.structures.StructureFinder;
import misc.Plugin;
import misc.Utils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** {@code manhunt.runner-hints}: on start, each online Speedrunner is told about the nearest structure of interest. */
public final class ManhuntHints {
	private ManhuntHints() {}

	public enum Level { OFF, DIRECTION, TYPE, COORDS }

	private static Level level = Level.TYPE;

	private static final double TIER_ONE_RANGE = 1024;
	private static final double HIGHLIGHT_RANGE = 32;

	private static final String[] DIRECTIONS = {"North", "North-northeast", "Northeast", "East-northeast", "East",
			"East-southeast", "Southeast", "South-southeast", "South", "South-southwest", "Southwest", "West-southwest",
			"West", "West-northwest", "Northwest", "North-northwest"};

	private record Pick(StructureFinder.Found found, LootRule.Match match) {}

	private static final class Highlight {
		final World world;
		final BlockPos chest;
		final List<BoundingBox> boxes = new ArrayList<>();
		final Set<ChunkPos> chunks = new LinkedHashSet<>();
		boolean multiple;
		BlockDisplay display;

		Highlight(World world, BlockPos chest, StructureStart start) {
			this.world = world;
			this.chest = chest;
			for(StructurePiece piece : start.getPieces()) {
				BoundingBox box = piece.getBoundingBox();
				boxes.add(box);
				for(int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
					for(int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) chunks.add(new ChunkPos(cx, cz));
				}
			}
		}
	}

	private static final List<Highlight> HIGHLIGHTS = new ArrayList<>();
	private static BukkitTask ticker;

	public static void setLevel(String value) {
		level = switch(value.toLowerCase(Locale.ROOT)) {
			case "false", "off", "none" -> Level.OFF;
			case "direction" -> Level.DIRECTION;
			case "coords" -> Level.COORDS;
			default -> Level.TYPE;
		};
	}

	public static void give() {
		clear();
		if(level == Level.OFF) return;
		for(Player p : Manhunt.onlineSpeedrunners()) {
			Location at = p.getLocation();
			LiveWorld world = new LiveWorld(((CraftWorld) at.getWorld()).getHandle());
			search(p, at, world, new StructureFinder(world, at.getX(), at.getZ(), Double.MAX_VALUE), null);
		}
	}

	private static void search(Player p, Location at, LiveWorld live, StructureFinder finder, Pick fallback) {
		if(!p.isOnline()) return;
		StructureFinder.Found found = finder.next();
		boolean inRange = found != null && found.distance() <= TIER_ONE_RANGE;
		if(found == null || !inRange && fallback != null) {
			if(fallback != null) tell(p, at, fallback);
			return;
		}
		LootRule rule = LootRule.of(found);
		if(rule == null || !inRange && rule.tierOne()) {
			if(!inRange) {
				tell(p, at, new Pick(found, null));
			} else {
				search(p, at, live, finder, fallback == null ? new Pick(found, null) : fallback);
			}
			return;
		}
		if(!rule.tierOne() && fallback != null) {
			search(p, at, live, finder, fallback);
			return;
		}
		World world = at.getWorld();
		CompletableFuture<?>[] loads = rule.chunks(found.start()).stream()
				.map(chunk -> world.getChunkAtAsync(chunk.x(), chunk.z()))
				.toArray(CompletableFuture[]::new);
		CompletableFuture.allOf(loads).whenComplete((done, error) -> Bukkit.getScheduler().runTask(Plugin.getInstance(), () -> {
			LootRule.Match match = live.match(rule, found.start());
			int tier = LootRule.tier(found.type(), match);
			if(tier == 1 || tier == 2 && !inRange) {
				tell(p, at, new Pick(found, match));
			} else {
				search(p, at, live, finder, tier == 2 && fallback == null ? new Pick(found, match) : fallback);
			}
		}));
	}

	private static void tell(Player p, Location at, Pick pick) {
		StructureFinder.Found found = pick.found();
		BlockPos pos = found.pos();
		String direction = direction(pos.getX() - at.getX(), pos.getZ() - at.getZ());
		p.sendMessage(Utils.msg(switch(level) {
			case TYPE -> "<gray>" + found.type() + " " + direction;
			case COORDS -> "<gray>" + found.type() + " at " + pos.getX() + ", " + pos.getZ();
			default -> "<gray>" + direction;
		}));
		if(pick.match() != null) highlight(at.getWorld(), pick.match().chest(), found.start());
	}

	private static void highlight(World world, BlockPos chest, StructureStart start) {
		for(Highlight h : HIGHLIGHTS) {
			if(h.world == world && h.chest.equals(chest)) return;
		}
		HIGHLIGHTS.add(new Highlight(world, chest, start));
		if(ticker == null) ticker = Bukkit.getScheduler().runTaskTimer(Plugin.getInstance(), ManhuntHints::tick, 20L, 20L);
	}

	public static void opened(Player p, Inventory inventory) {
		if(HIGHLIGHTS.isEmpty() || !Manhunt.isSpeedrunner(p)) return;
		List<Location> at = new ArrayList<>();
		if(inventory instanceof DoubleChestInventory chest) {
			at.add(chest.getLeftSide().getLocation());
			at.add(chest.getRightSide().getLocation());
		} else {
			at.add(inventory.getLocation());
		}
		HIGHLIGHTS.removeIf(h -> {
			boolean hit = at.stream().anyMatch(l -> l != null && l.getWorld() == h.world && l.getBlockX() == h.chest.getX()
					&& l.getBlockY() == h.chest.getY() && l.getBlockZ() == h.chest.getZ());
			if(hit) hide(h);
			return hit;
		});
		if(HIGHLIGHTS.isEmpty()) clear();
	}

	public static void clear() {
		for(Highlight h : HIGHLIGHTS) hide(h);
		HIGHLIGHTS.clear();
		if(ticker != null) {
			ticker.cancel();
			ticker = null;
		}
	}

	private static void tick() {
		Iterator<Highlight> it = HIGHLIGHTS.iterator();
		while(it.hasNext()) {
			Highlight h = it.next();
			ServerLevel handle = ((CraftWorld) h.world).getHandle();
			LevelChunk chunk = handle.getChunkSource().getChunkNow(h.chest.getX() >> 4, h.chest.getZ() >> 4);
			if(chunk == null) {
				hide(h);
				continue;
			}
			// Broken: done. Opening only ends it for a Speedrunner (opened).
			if(!(chunk.getBlockEntity(h.chest) instanceof RandomizableContainer)) {
				hide(h);
				it.remove();
				continue;
			}
			if(!h.multiple) h.multiple = containers(handle, h) > 1;
			Location center = new Location(h.world, h.chest.getX() + 0.5, h.chest.getY() + 0.5, h.chest.getZ() + 0.5);
			List<Player> near = !h.multiple ? List.of() : h.world.getPlayers().stream()
					.filter(p -> p.getLocation().distanceSquared(center) <= HIGHLIGHT_RANGE * HIGHLIGHT_RANGE).toList();
			if(near.isEmpty()) {
				hide(h);
				continue;
			}
			show(h, near);
		}
		if(HIGHLIGHTS.isEmpty()) clear();
	}

	/** Chests and barrels under any piece, loaded chunks only; a double chest counts once. */
	private static int containers(ServerLevel handle, Highlight h) {
		int count = 0;
		for(ChunkPos pos : h.chunks) {
			LevelChunk chunk = handle.getChunkSource().getChunkNow(pos.x(), pos.z());
			if(chunk == null) continue;
			for(BlockEntity entity : chunk.getBlockEntities().values()) {
				if(!(entity instanceof ChestBlockEntity) && !(entity instanceof BarrelBlockEntity)) continue;
				if(entity instanceof ChestBlockEntity && entity.getBlockState().hasProperty(ChestBlock.TYPE)
						&& entity.getBlockState().getValue(ChestBlock.TYPE) == ChestType.RIGHT) continue;
				if(LootRule.under(h.boxes, entity.getBlockPos()) && ++count > 1) return count;
			}
		}
		return count;
	}

	private static void show(Highlight h, List<Player> near) {
		if(h.display == null || !h.display.isValid()) {
			Location at = new Location(h.world, h.chest.getX(), h.chest.getY(), h.chest.getZ());
			h.display = h.world.spawn(at, BlockDisplay.class, d -> {
				d.setBlock(h.world.getBlockAt(at).getBlockData());
				d.setTransformation(new Transformation(new Vector3f(-0.005F), new AxisAngle4f(), new Vector3f(1.01F), new AxisAngle4f()));
				d.setGlowing(true);
				d.setGlowColorOverride(Color.YELLOW);
				d.setPersistent(false);
				d.setVisibleByDefault(false);
			});
		}
		for(Player p : h.world.getPlayers()) {
			boolean sees = p.canSee(h.display);
			if(near.contains(p)) {
				if(!sees) p.showEntity(Plugin.getInstance(), h.display);
			} else if(sees) {
				p.hideEntity(Plugin.getInstance(), h.display);
			}
		}
	}

	private static void hide(Highlight h) {
		if(h.display != null) h.display.remove();
		h.display = null;
	}

	/** North is -Z. */
	private static String direction(double dx, double dz) {
		double degrees = Math.toDegrees(Math.atan2(dx, -dz));
		return DIRECTIONS[Math.floorMod((int) Math.round(degrees / 22.5), DIRECTIONS.length)];
	}
}
