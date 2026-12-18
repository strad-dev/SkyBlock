package manhunt;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import misc.Plugin;
import net.minecraft.network.protocol.game.ClientboundTrackedWaypointPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.waypoints.ServerWaypointManager;
import net.minecraft.world.waypoints.WaypointTransmitter;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ManhuntLocatorBar implements Listener {

	private static final String HANDLER = "skyblock_manhunt_locator";

	private static volatile Set<UUID> runners;

	private static final Map<UUID, ServerPlayer> ONLINE = new ConcurrentHashMap<>();

	@EventHandler
	public void onJoin(PlayerJoinEvent e) {
		ServerPlayer sp = install(e.getPlayer());
		if(runners == null || sp == null) return;
		ServerWaypointManager manager = sp.level().getWaypointManager();
		manager.removePlayer(sp);
		if(sp.isReceivingWaypoints()) manager.addPlayer(sp);
		else if(sp.isTransmittingWaypoint()) manager.trackWaypoint(sp);
	}

	@EventHandler
	public void onQuit(PlayerQuitEvent e) {
		uninstall(e.getPlayer());
	}

	public static void refresh() {
		runners = Manhunt.active() ? Set.copyOf(Manhunt.speedrunners()) : null;
		for(World world : Bukkit.getWorlds()) {
			ServerWaypointManager manager = ((CraftWorld) world).getHandle().getWaypointManager();
			manager.breakAllConnections();
			for(WaypointTransmitter transmitter : List.copyOf(manager.transmitters())) {
				manager.remakeConnections(transmitter);
			}
		}
	}

	static void installAll() {
		for(Player p : Bukkit.getOnlinePlayers()) install(p);
	}

	public static void uninstallAll() {
		for(Player p : Bukkit.getOnlinePlayers()) uninstall(p);
	}

	private static ServerPlayer install(Player p) {
		ServerPlayer sp = ((CraftPlayer) p).getHandle();
		ONLINE.put(p.getUniqueId(), sp);
		Channel ch = sp.connection.connection.channel;
		if(ch == null || ch.pipeline().get(HANDLER) != null) return sp;
		try {
			ch.pipeline().addBefore("packet_handler", HANDLER, new Handler(sp));
		} catch(Exception ex) {
			Plugin.getInstance().getLogger().warning("[Manhunt] could not filter the locator bar for " + p.getName() + ": " + ex.getMessage());
			return null;
		}
		return sp;
	}

	private static void uninstall(Player p) {
		ONLINE.remove(p.getUniqueId());
		Channel ch = ((CraftPlayer) p).getHandle().connection.connection.channel;
		if(ch == null) return;
		try {
			if(ch.pipeline().get(HANDLER) != null) ch.pipeline().remove(HANDLER);
		} catch(Exception ignored) {
		}
	}

	private static boolean hidden(ServerPlayer viewer, ClientboundTrackedWaypointPacket pkt) {
		Set<UUID> team = runners;
		Object operation = pkt.operation();
		if(team == null || operation.toString().equals("UNTRACK")) return false;
		UUID id = pkt.waypoint().id().left().orElse(null);
		if(id == null) return false;
		if(team.contains(id) != team.contains(viewer.getUUID())) return true;
		ServerPlayer source = ONLINE.get(id);
		return source != null && source.level() != viewer.level();
	}

	private static final class Handler extends ChannelDuplexHandler {
		private final ServerPlayer viewer;

		Handler(ServerPlayer viewer) {
			this.viewer = viewer;
		}

		@Override
		public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
			if(msg instanceof ClientboundTrackedWaypointPacket pkt && hidden(viewer, pkt)) {
				promise.setSuccess();
				return;
			}
			super.write(ctx, msg, promise);
		}
	}
}
