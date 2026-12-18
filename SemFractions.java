package com.semfractions;

import com.mojang.logging.LogUtils;
import com.semfractions.network.FactionNetwork;
import com.semfractions.network.FactionSync;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(SemFractions.MODID)
public class SemFractions {

    /** Internal id. Kept as "sem_fractions" so existing worlds, configs and saved data keep working. */
    public static final String MODID = "sem_fractions";
    /** Public name of the mod. */
    public static final String DISPLAY_NAME = "[SEM] Factions";
    /** Prefix of every chat / action-bar message sent by the addon. */
    public static final String CHAT_PREFIX = "[SEM Factions] ";

    private static final Logger LOGGER = LogUtils.getLogger();

    public SemFractions() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, FractionsConfig.SPEC);
        // Mode (BASE / GLOBAL) lives in the per-world SERVER config
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, FractionsConfig.SERVER_SPEC);
        // GLOBAL panel options (recruit body, voice fix) - second SERVER spec with its own file name
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, GlobalPanelConfig.SPEC, "sem_fractions-global.toml");
        // Combined Arms integration (unit conversion, vehicles, identity lock, render swap, map tint)
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, AddonConfig.SPEC, "sem_fractions-addon.toml");
        FactionNetwork.register();
        // tells each client its own faction (map colours)
        FactionSync.register();
        // FactionEvents / FactionUnitConverter / FactionIdentityEnforcer / FactionRenderSwap / MapTint / FactionSync
        // are registered automatically through @Mod.EventBusSubscriber
    }

    public static void LOGGER_WARN(String message) {
        LOGGER.warn("[SEM Factions] {}", message);
    }
}
