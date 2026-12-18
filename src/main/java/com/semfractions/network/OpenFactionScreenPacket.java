package com.semfractions.network;

import com.semfractions.client.ClientHooks;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server -> client: open the faction selection screen. */
public record OpenFactionScreenPacket(int current, boolean forced) {

    public static void encode(OpenFactionScreenPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.current + 1); // -1 (none) is stored as 0
        buf.writeBoolean(msg.forced);
    }

    public static OpenFactionScreenPacket decode(FriendlyByteBuf buf) {
        return new OpenFactionScreenPacket(buf.readVarInt() - 1, buf.readBoolean());
    }

    public static void handle(OpenFactionScreenPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHooks.openSelectScreen(msg.current, msg.forced)));
        ctx.get().setPacketHandled(true);
    }
}
