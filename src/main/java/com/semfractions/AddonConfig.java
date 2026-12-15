package com.semfractions;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * config/sem_fractions-addon.toml (COMMON).
 * Settings of the "faction = PMC branch of Combined Arms" feature set.
 */
public final class AddonConfig {

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.IntValue SCAN_INTERVAL;
    public static final ForgeConfigSpec.BooleanValue SKIP_PASSENGERS;
    public static final ForgeConfigSpec.BooleanValue ENGINEER_TO_COMMANDER;
    public static final ForgeConfigSpec.BooleanValue LOCK_IDENTITY;
    public static final ForgeConfigSpec.BooleanValue SWAP_RENDER;
    public static final ForgeConfigSpec.BooleanValue TINT_MAP;

    public static final ForgeConfigSpec.ConfigValue<String> RU_COMPANY;
    public static final ForgeConfigSpec.ConfigValue<String> US_COMPANY;
    public static final ForgeConfigSpec.ConfigValue<String> RU_VOICE;
    public static final ForgeConfigSpec.ConfigValue<String> US_VOICE;
    public static final ForgeConfigSpec.ConfigValue<String> RU_NAMES;
    public static final ForgeConfigSpec.ConfigValue<String> US_NAMES;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("conversion");
        ENABLED = b.comment("Convert every ruunit / usunit (and CA medics / engineers) into a PMC unit owned by a",
                        "player of the same faction. Needs at least one such player to be online.")
                .define("convertUnits", true);
        SCAN_INTERVAL = b.comment("How often (ticks) loaded units are re-scanned for conversion. New spawns are handled instantly.")
                .defineInRange("scanIntervalTicks", 40, 10, 1200);
        SKIP_PASSENGERS = b.comment("Do not convert units that ride a vehicle or are ridden (Combined Arms tank / heli crews).",
                        "Turning this off converts vehicle crews as well - they will fall out of their AI.")
                .define("skipVehicleCrews", true);
        ENGINEER_TO_COMMANDER = b.comment("ru_engineer / us_engineer -> tacz_sewv:pmc_commander. Medics and combat engineers always become plain PMC units.")
                .define("engineerBecomesCommander", true);
        b.pop();

        b.push("identity");
        LOCK_IDENTITY = b.comment("Re-apply company name / voice / name pool every 2 s so the tablet (TDT) cannot change them.")
                .define("lockIdentity", true);
        RU_COMPANY = b.define("russiaCompanyName", "Россия");
        US_COMPANY = b.define("usaCompanyName", "США");
        RU_VOICE = b.comment("Key from PmcVoices: 'ru' = Russian, 'pmc' = default (English) radio.").define("russiaVoice", "ru");
        US_VOICE = b.define("usaVoice", "pmc");
        RU_NAMES = b.comment("NamePools category (data/tacz_sewv/sewv/names/pools.json).").define("russiaNamePool", "RUSSIAN");
        US_NAMES = b.define("usaNamePool", "ENGLISH");
        b.pop();

        b.push("visual");
        SWAP_RENDER = b.comment("CLIENT: draw converted PMC units with the RU / US model.").define("swapRender", true);
        TINT_MAP = b.comment("Combined Arms map: faction colour (red / blue) instead of PMC green.").define("tintMap", true);
        b.pop();

        SPEC = b.build();
    }

    public static boolean enabled() { return get(ENABLED, true); }
    public static boolean skipPassengers() { return get(SKIP_PASSENGERS, true); }
    public static boolean engineerToCommander() { return get(ENGINEER_TO_COMMANDER, true); }
    public static boolean lockIdentity() { return get(LOCK_IDENTITY, true); }
    public static boolean swapRender() { return get(SWAP_RENDER, true); }
    public static boolean tintMap() { return get(TINT_MAP, true); }

    public static int scanInterval() {
        try { return SCAN_INTERVAL.get(); } catch (RuntimeException e) { return 40; }
    }

    public static String company(Faction f) { return f == Faction.RUSSIA ? str(RU_COMPANY, "Россия") : str(US_COMPANY, "США"); }
    public static String voice(Faction f) { return f == Faction.RUSSIA ? str(RU_VOICE, "ru") : str(US_VOICE, "pmc"); }
    public static String names(Faction f) { return f == Faction.RUSSIA ? str(RU_NAMES, "RUSSIAN") : str(US_NAMES, "ENGLISH"); }

    private static boolean get(ForgeConfigSpec.BooleanValue v, boolean def) {
        try { return v.get(); } catch (RuntimeException e) { return def; }
    }

    private static String str(ForgeConfigSpec.ConfigValue<String> v, String def) {
        try { return v.get(); } catch (RuntimeException e) { return def; }
    }

    private AddonConfig() {}
}
