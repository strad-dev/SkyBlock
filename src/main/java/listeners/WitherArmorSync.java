package listeners;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import misc.Plugin;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wither;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// The client draws wither armor at its own max health / 2, and clamps max health at 1024: scale what it's sent.
public class WitherArmorSync implements Listener {
	private static final String HANDLER = "skyblock_wither_armor";
	private static final double CLIENT_MAX_HEALTH = 1024;
	// entity id -> real max health, withers above the client's cap; rebuilt every tick on the main thread
	private static final Map<Integer, Double> OVER_CAP = new ConcurrentHashMap<>();
	private static int healthDataId = -1;

	public static void start() {
		try {
			var field = net.minecraft.world.entity.LivingEntity.class.getDeclaredField("DATA_HEALTH_ID");
			field.setAccessible(true);
			healthDataId = ((EntityDataAccessor<?>) field.get(null)).id();
		} catch(ReflectiveOperationException e) {
			Plugin.getInstance().getLogger().warning("Wither armor sync off: no LivingEntity.DATA_HEALTH_ID (" + e + ")");
			return;
		}
		Bukkit.getScheduler().runTaskTimer(Plugin.getInstance(), WitherArmorSync::refresh, 1L, 1L);
		for(Player p : Bukkit.getOnlinePlayers()) install(p);
	}

	public static void stop() {
		for(Player p : Bukkit.getOnlinePlayers()) uninstall(p);
		OVER_CAP.clear();
	}

	private static void refresh() {
		Map<Integer, Double> now = new java.util.HashMap<>();
		for(World w : Bukkit.getWorlds()) {
			for(Wither wither : w.getEntitiesByClass(Wither.class)) {
				var max = wither.getAttribute(Attribute.MAX_HEALTH);
				if(max != null && max.getValue() > CLIENT_MAX_HEALTH) now.put(wither.getEntityId(), max.getValue());
			}
		}
		OVER_CAP.keySet().retainAll(now.keySet());
		OVER_CAP.putAll(now);
	}

	@EventHandler
	public void onJoin(PlayerJoinEvent e) {
		if(healthDataId >= 0) install(e.getPlayer());
	}

	@EventHandler
	public void onQuit(PlayerQuitEvent e) {
		uninstall(e.getPlayer());
	}

	private static void install(Player p) {
		Channel ch = ((CraftPlayer) p).getHandle().connection.connection.channel;
		if(ch == null || ch.pipeline().get(HANDLER) != null) return;
		try {
			ch.pipeline().addBefore("packet_handler", HANDLER, new Handler());
		} catch(Exception ex) {
			Plugin.getInstance().getLogger().warning("Could not install wither armor sync for " + p.getName() + ": " + ex.getMessage());
		}
	}

	private static void uninstall(Player p) {
		Channel ch = ((CraftPlayer) p).getHandle().connection.connection.channel;
		if(ch == null) return;
		try {
			if(ch.pipeline().get(HANDLER) != null) ch.pipeline().remove(HANDLER);
		} catch(Exception ignored) {
		}
	}

	private static final class Handler extends ChannelDuplexHandler {
		@Override
		public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
			super.write(ctx, remap(msg), promise);
		}

		@SuppressWarnings("unchecked")
		private static Object remap(Object msg) {
			if(msg instanceof ClientboundSetEntityDataPacket pkt) {
				Double max = OVER_CAP.get(pkt.id());
				return max == null ? pkt : scaled(pkt, max);
			}
			if(msg instanceof ClientboundBundlePacket bundle) {
				List<Packet<? super ClientGamePacketListener>> out = new ArrayList<>();
				boolean changed = false;
				for(Packet<? super ClientGamePacketListener> sub : bundle.subPackets()) {
					Object mapped = remap(sub);
					changed |= mapped != sub;
					out.add((Packet<? super ClientGamePacketListener>) mapped);
				}
				return changed ? new ClientboundBundlePacket(out) : bundle;
			}
			return msg;
		}

		@SuppressWarnings("unchecked")
		private static ClientboundSetEntityDataPacket scaled(ClientboundSetEntityDataPacket pkt, double max) {
			List<SynchedEntityData.DataValue<?>> out = new ArrayList<>(pkt.packedItems().size());
			boolean changed = false;
			for(SynchedEntityData.DataValue<?> item : pkt.packedItems()) {
				if(item.id() == healthDataId && item.value() instanceof Float health) {
					float shown = (float) (health * CLIENT_MAX_HEALTH / max);
					out.add(new SynchedEntityData.DataValue<>(item.id(),
							(net.minecraft.network.syncher.EntityDataSerializer<Float>) item.serializer(), shown));
					changed = true;
				} else {
					out.add(item);
				}
			}
			return changed ? new ClientboundSetEntityDataPacket(pkt.id(), out) : pkt;
		}
	}
}
