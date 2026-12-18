package com.semfractions.mixin;

import com.semfractions.AddonConfig;
import com.semfractions.Faction;
import com.semfractions.FactionManager;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Combined Arms map: FactionColors.openPacRgb(server, ownerUuid) is the server-side "tint" of a marker.
 * It is asked with the OWNER of a PMC unit, so returning red / blue for owners of the Russia / USA faction
 * recolours all of their units (and vehicles) on the map from PMC green to the faction colour.
 * Target is addressed by string: the addon does not compile against Combined Arms.
 */
@Mixin(targets = "com.neoalive.tacz_sewv.map.FactionColors", remap = false)
public abstract class MixinFactionColors {

    @Inject(method = "openPacRgb", at = @At("HEAD"), cancellable = true, remap = false)
    private static void semfractions$tint(MinecraftServer server, UUID playerId, CallbackInfoReturnable<Integer> cir) {
        if (server == null || playerId == null || !AddonConfig.tintMap()) return;
        Faction f = FactionManager.get(server, playerId);
        if (f == Faction.RUSSIA) cir.setReturnValue(0xFF5555);
        else if (f == Faction.USA) cir.setReturnValue(0x5555FF);
    }
}
