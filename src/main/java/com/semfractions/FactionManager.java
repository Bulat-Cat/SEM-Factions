package com.semfractions;

import com.semfractions.network.FactionNetwork;
import com.semfractions.network.OpenFactionScreenPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Server-side API for reading and changing a player's faction. */
public final class FactionManager {

    @Nullable
    public static Faction get(@Nullable MinecraftServer server, UUID player) {
        return server == null ? null : FactionData.get(server).get(player);
    }

    /** Faction of a player entity (server side only, returns null on the client). */
    @Nullable
    public static Faction get(Entity player) {
        return get(player.getServer(), player.getUUID());
    }

    public static void set(ServerPlayer player, Faction faction, boolean announce) {
        FactionData.get(player.server).set(player.getUUID(), faction);
        // NEW: Russia / USA automatically create + lock the Combined Arms PMC faction (name, voice, name pool)
        FactionIdentityEnforcer.apply(player, faction);
        if (announce) {
            player.sendSystemMessage(Component.translatable("message." + SemFractions.MODID + ".joined",
                    Component.translatable(faction.nameKey()).withStyle(ChatFormatting.BOLD)));
            playJoinSound(player, faction);
        }
    }

    public static void reset(ServerPlayer player) {
        FactionData.get(player.server).remove(player.getUUID());
    }

    public static boolean canChoose(ServerPlayer player) {
        return get(player) == null || FractionsConfig.ALLOW_CHANGE.get() || player.hasPermissions(2);
    }

    /** Called when the client clicked a card. */
    public static void trySelect(ServerPlayer player, Faction faction) {
        if (!canChoose(player)) {
            player.sendSystemMessage(Component.translatable("message." + SemFractions.MODID + ".denied")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        set(player, faction, true);
    }

    public static void openMenu(ServerPlayer player, boolean forced) {
        Faction current = get(player);
        FactionNetwork.sendToPlayer(player, new OpenFactionScreenPacket(current == null ? -1 : current.ordinal(), forced));
    }

    private static void playJoinSound(ServerPlayer player, Faction faction) {
        if (!FractionsConfig.PLAY_SOUNDS.get()) return;
        ResourceLocation id = ResourceLocation.tryParse(FractionsConfig.soundFor(faction));
        if (id == null) return;
        // Variable range event: works for vanilla ids and for ids from any resource pack.
        player.playNotifySound(SoundEvent.createVariableRangeEvent(id), SoundSource.MASTER, 0.8F, 1.0F);
    }

    private FactionManager() {}
}
