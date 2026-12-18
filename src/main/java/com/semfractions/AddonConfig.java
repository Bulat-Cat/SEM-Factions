package com.semfractions;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * config/sem_fractions-addon.toml (COMMON).
 * Settings of the "faction = PMC branch of Combined Arms" feature set.
 *
 * v2: skipVehicleCrews is replaced by convertVehicleCrews (new key, default true) and the [vehicles] section is new.
 * Old config files keep working - unknown / missing keys are simply written with their defaults.
 */
public final class AddonConfig {

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.IntValue SCAN_INTERVAL;
    public static final ForgeConfigSpec.BooleanValue CONVERT_VEHICLE_CREWS;
    public static final ForgeConfigSpec.BooleanValue ENGINEER_TO_COMMANDER;

    public static final ForgeConfigSpec.BooleanValue LOCK_IDENTITY;
    public static final ForgeConfigSpec.ConfigValue<String> RU_COMPANY;
    public static final ForgeConfigSpec.ConfigValue<String> US_COMPANY;
    public static final ForgeConfigSpec.ConfigValue<String> RU_VOICE;
    public static final ForgeConfigSpec.ConfigValue<String> US_VOICE;
    public static final ForgeConfigSpec.ConfigValue<String> RU_NAMES;
    public static final ForgeConfigSpec.ConfigValue<String> US_NAMES;

    public static final ForgeConfigSpec.BooleanValue SWAP_RENDER;
    public static final ForgeConfigSpec.BooleanValue TINT_MAP;

    public static final ForgeConfigSpec.BooleanValue VEHICLE_SKINS;
    public static final ForgeConfigSpec.BooleanValue VEHICLE_SUPPLY;
    public static final ForgeConfigSpec.DoubleValue SUPPLY_MIN;
    public static final ForgeConfigSpec.IntValue SUPPLY_COOLDOWN;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("conversion");
        ENABLED = b.comment("GLOBAL mode: convert every ruunit / usunit (and CA medics / engineers) into a PMC unit owned by a",
                        "player of the same faction. Needs at least one such player to be online.")
                .define("convertUnits", true);
        SCAN_INTERVAL = b.comment("How often (ticks) loaded units are re-scanned for conversion. New spawns are handled instantly.")
                .defineInRange("scanIntervalTicks", 40, 10, 1200);
        CONVERT_VEHICLE_CREWS = b.comment("Convert the crew of tanks / helicopters / planes IN PLACE: the hull stays, the crew is replaced",
                        "by PMC units of the same faction and boards again in the same seats (driver stays driver).",
                        "Only crews made entirely of ruunit / usunit of ONE faction are touched.")
                .define("convertVehicleCrews", true);
        ENGINEER_TO_COMMANDER = b.comment("ru_engineer / us_engineer (on foot) -> tacz_sewv:pmc_commander. Medics and combat engineers always become plain PMC units.")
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
        SWAP_RENDER = b.comment("CLIENT: draw converted PMC units with the RU / US skin (body + faction armour skins).",
                        "Skin swap only - the PMC model, animations and layers are untouched.")
                .define("swapRender", true);
        TINT_MAP = b.comment("CLIENT: Combined Arms map - your converted units use the colour of your faction (RU red / US blue)",
                        "instead of PMC green. Colours come from Combined Arms' own client config.")
                .define("tintMap", true);
        b.pop();

        b.push("vehicles");
        VEHICLE_SKINS = b.comment("Hulls that carry a faction crew get a skin from the faction pool (config/tacz_sewv/vehicle_skins).")
                .define("factionVehicleSkins", true);
        VEHICLE_SUPPLY = b.comment("Top up fuel (energy) and ammunition of hulls that carry a faction crew.")
                .define("supplyVehicles", true);
        SUPPLY_MIN = b.comment("Fuel / ammo are raised to a random value between this fraction and 100 %. Never lowered.")
                .defineInRange("supplyMinFraction", 0.5D, 0.0D, 1.0D);
        SUPPLY_COOLDOWN = b.comment("Ticks before the same hull may be topped up again (prevents infinite fuel / ammo).")
                .defineInRange("supplyCooldownTicks", 12000, 0, 1_000_000);
        b.pop();

        SPEC = b.build();
    }

    public static boolean enabled() { return get(ENABLED, true); }
    public static boolean convertVehicleCrews() { return get(CONVERT_VEHICLE_CREWS, true); }
    /** kept for older callers */
    public static boolean skipPassengers() { return !convertVehicleCrews(); }
    public static boolean engineerToCommander() { return get(ENGINEER_TO_COMMANDER, true); }
    public static boolean lockIdentity() { return get(LOCK_IDENTITY, true); }
    public static boolean swapRender() { return get(SWAP_RENDER, true); }
    public static boolean tintMap() { return get(TINT_MAP, true); }
    public static boolean vehicleSkins() { return get(VEHICLE_SKINS, true); }
    public static boolean vehicleSupply() { return get(VEHICLE_SUPPLY, true); }

    public static double supplyMin() {
        try { return SUPPLY_MIN.get(); } catch (RuntimeException e) { return 0.5D; }
    }

    public static int supplyCooldown() {
        try { return SUPPLY_COOLDOWN.get(); } catch (RuntimeException e) { return 12000; }
    }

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
