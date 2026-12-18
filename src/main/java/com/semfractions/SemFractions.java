package com.semfractions;

import com.mojang.logging.LogUtils;
import com.semfractions.network.FactionNetwork;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import org.slf4j.Logger;

/**
 * [SEM] Factions. The class / package names keep the historical "SemFractions" spelling (internal only);
 * everything the player or the loader sees is "sem_factions" / "[SEM] Factions".
 */
@Mod(SemFractions.MODID)
public class SemFractions {

    public static final String MODID = "sem_factions";
    public static final String DISPLAY_NAME = "[SEM] Factions";
    private static final Logger LOGGER = LogUtils.getLogger();

    public SemFractions() {
        // config/sem_factions-common.toml
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, FractionsConfig.SPEC);
        // Mode (BASE / GLOBAL) lives in the per-world SERVER config: serverconfig/sem_factions-server.toml
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, FractionsConfig.SERVER_SPEC);
        // GLOBAL panel options (recruit body, voice fix) - second SERVER spec with its own file name
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, GlobalPanelConfig.SPEC, "sem_factions-global.toml");
        // Combined Arms integration (unit conversion, identity lock, render swap, map tint)
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, AddonConfig.SPEC, "sem_factions-addon.toml");
        FactionNetwork.register();
        // FactionEvents / FactionUnitConverter / FactionIdentityEnforcer / FactionRenderSwap are registered
        // automatically through @Mod.EventBusSubscriber
    }

    public static void LOGGER_WARN(String message) {
        LOGGER.warn("{} {}", DISPLAY_NAME, message);
    }
}
