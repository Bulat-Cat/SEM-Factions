package com.semfractions;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Joining Russia / USA automatically "creates" the player's PMC faction in Combined Arms:
 * company name (Russia / USA), crew voice (RU / ENG) and the name pool (RUSSIAN / ENGLISH).
 * Those values live in the same SavedData the TDT tablet edits, so we write them directly and then
 * re-assert them every 5 seconds - this is the "lock" on further changes (dirty but reliable).
 */
@Mod.EventBusSubscriber(modid = SemFractions.MODID)
public final class FactionIdentityEnforcer {

    /** How often (ticks) the identity of an online player is verified. */
    private static final int CHECK_INTERVAL = 100;

    public static boolean isLockedFaction(Faction f) {
        return f == Faction.RUSSIA || f == Faction.USA;
    }

    /** Write the identity of {@code faction} to the player and refresh the nameplates of his units. */
    public static void apply(ServerPlayer player, Faction faction) {
        if (!CombinedArms.loaded() || !isLockedFaction(faction)) return;
        CombinedArms.setIdentity(player, AddonConfig.company(faction), AddonConfig.voice(faction), AddonConfig.names(faction));
        CombinedArms.refreshNames(player);
    }

    public static void ensure(ServerPlayer player, Faction faction) {
        if (!CombinedArms.loaded() || !isLockedFaction(faction)) return;
        if (!CombinedArms.identityMatches(player, AddonConfig.company(faction), AddonConfig.voice(faction), AddonConfig.names(faction))) {
            apply(player, faction);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        Faction f = FactionManager.get(sp);
        if (f != null) ensure(sp, f);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side.isClient()) return;
        if (event.player.tickCount % CHECK_INTERVAL != 7) return;
        if (!(event.player instanceof ServerPlayer sp)) return;
        if (!AddonConfig.lockIdentity()) return;
        Faction f = FactionManager.get(sp);
        if (f != null) ensure(sp, f);
    }

    private FactionIdentityEnforcer() {}
}
