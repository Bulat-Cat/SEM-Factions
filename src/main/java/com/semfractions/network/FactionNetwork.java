package com.semfractions.network;

import com.semfractions.SemFractions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class FactionNetwork {

    private static final String PROTOCOL = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(SemFractions.MODID, "main"),
            () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    public static void register() {
        int id = 0;
        CHANNEL.registerMessage(id++, OpenFactionScreenPacket.class,
                OpenFactionScreenPacket::encode, OpenFactionScreenPacket::decode, OpenFactionScreenPacket::handle);
        CHANNEL.registerMessage(id++, SelectFactionPacket.class,
                SelectFactionPacket::encode, SelectFactionPacket::decode, SelectFactionPacket::handle);
    }

    public static void sendToPlayer(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
    }

    private FactionNetwork() {}
}
