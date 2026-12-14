package com.semfractions.network;

import com.semfractions.Faction;
import com.semfractions.FactionManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client -> server: "I want to join this faction". The server validates everything. */
public record SelectFactionPacket(int faction) {

    public static void encode(SelectFactionPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.faction);
    }

    public static SelectFactionPacket decode(FriendlyByteBuf buf) {
        return new SelectFactionPacket(buf.readVarInt());
    }

    public static void handle(SelectFactionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayer player = c.getSender();
            Faction faction = Faction.fromOrdinal(msg.faction);
            if (player != null && faction != null) {
                FactionManager.trySelect(player, faction);
            }
        });
        c.setPacketHandled(true);
    }
}
