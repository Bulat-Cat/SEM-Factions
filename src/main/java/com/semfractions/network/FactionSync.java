package com.semfractions.network;

import com.semfractions.Faction;
import com.semfractions.FactionClientState;
import com.semfractions.FactionManager;
import com.semfractions.SemFractions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Tiny separate channel: tells every client which faction its OWN player belongs to.
 * Used by client/MapTint (map colours). The server re-sends only when the value changes
 * (login, faction chosen / changed by /faction set, ...). Checked once a second per player.
 */
@Mod.EventBusSubscriber(modid = SemFractions.MODID)
public final class FactionSync {

    private static final String VERSION = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(SemFractions.MODID, "faction_sync"), () -> VERSION, VERSION::equals, VERSION::equals);

    private static final Map<UUID, Integer> LAST = new ConcurrentHashMap<>();

    public static void register() {
        CHANNEL.registerMessage(0, Packet.class, Packet::encode, Packet::decode, Packet::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public record Packet(int ordinal) {
        void encode(FriendlyByteBuf buf) { buf.writeVarInt(ordinal + 1); }

        static Packet decode(FriendlyByteBuf buf) { return new Packet(buf.readVarInt() - 1); }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> FactionClientState.set(ordinal));
            ctx.get().setPacketHandled(true);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side.isClient()) return;
        if (!(event.player instanceof ServerPlayer sp) || sp.tickCount % 20 != 7) return;
        Faction f = FactionManager.get(sp);
        int o = f == null ? -1 : f.ordinal();
        Integer last = LAST.get(sp.getUUID());
        if (last == null || last != o) {
            LAST.put(sp.getUUID(), o);
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new Packet(o));
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST.remove(event.getEntity().getUUID());
    }

    private FactionSync() {}
}
