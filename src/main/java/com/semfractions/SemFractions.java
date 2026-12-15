package com.semfractions;

import com.semfractions.network.FactionNetwork;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

@Mod(SemFractions.MODID)
public class SemFractions {

    public static final String MODID = "sem_fractions";

    public SemFractions() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, FractionsConfig.SPEC);
        // Mode (BASE / GLOBAL) lives in the per-world SERVER config
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, FractionsConfig.SERVER_SPEC);
        FactionNetwork.register();
        // FactionEvents is registered automatically through @Mod.EventBusSubscriber
    }
}
