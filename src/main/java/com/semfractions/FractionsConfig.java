package com.semfractions;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * config/sem_fractions-common.toml           (как раньше)
 * <world>/serverconfig/sem_fractions-server.toml  (новое: режим работы)
 */
public final class FractionsConfig {

    // ---------- COMMON ----------
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue FORCE_CHOICE;
    public static final ForgeConfigSpec.BooleanValue ALLOW_CHANGE;
    public static final ForgeConfigSpec.BooleanValue FRIENDLY_UNITS;
    public static final ForgeConfigSpec.BooleanValue PROTECT_SAME_FACTION;
    public static final ForgeConfigSpec.BooleanValue PLAY_SOUNDS;
    public static final ForgeConfigSpec.ConfigValue<String> SOUND_RUSSIA;
    public static final ForgeConfigSpec.ConfigValue<String> SOUND_PMC;
    public static final ForgeConfigSpec.ConfigValue<String> SOUND_USA;

    // ---------- SERVER ----------
    public static final ForgeConfigSpec SERVER_SPEC;

    public static final ForgeConfigSpec.EnumValue<FactionMode> MODE;
    public static final ForgeConfigSpec.BooleanValue HOSTILE_TO_OTHER_FACTIONS;
    public static final ForgeConfigSpec.IntValue HOSTILE_RANGE;
    public static final ForgeConfigSpec.BooleanValue CLAIM_WILD_UNITS;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("selection");
        FORCE_CHOICE = b.comment("Open the faction selection screen for players that have not chosen a faction yet.")
                .define("forceChoiceOnJoin", true);
        ALLOW_CHANGE = b.comment("Allow players to change their faction later with /faction (operators can always do it).")
                .define("allowChangeFaction", false);
        b.pop();

        b.push("gameplay");
        FRIENDLY_UNITS = b.comment("Soldiers (and PMC units owned by players) of the SAME faction never target that player.",
                        "NOTE: keep ruUnitsFriendly / usUnitsFriendly = false in the Simple Enemy Mod config,",
                        "otherwise those soldiers are already friendly to everybody.")
                .define("sameFactionIsFriendly", true);
        PROTECT_SAME_FACTION = b.comment("Players cannot damage soldiers of their own faction (and their units).")
                .define("protectSameFaction", true);
        b.pop();

        b.push("sounds");
        PLAY_SOUNDS = b.comment("Play a sound when a player joins a faction.")
                .define("playSounds", true);
        SOUND_RUSSIA = b.comment("Any sound id, also from resource packs, e.g. mypack:faction.join.russia")
                .define("russia", "minecraft:event.raid.horn");
        SOUND_PMC = b.define("pmc", "minecraft:item.armor.equip_netherite");
        SOUND_USA = b.define("usa", "minecraft:ui.toast.challenge_complete");
        b.pop();

        SPEC = b.build();

        ForgeConfigSpec.Builder s = new ForgeConfigSpec.Builder();

        s.push("general");
        MODE = s.comment("Addon mode.",
                        "BASE   - players cannot control ruunit/usunit. PMC soldiers belong to the faction of their owner",
                        "         and attack players / PMC soldiers of OTHER factions.",
                        "GLOBAL - like BASE, but recruiting at the Recruit Table spawns a controllable ruunit (Russia)",
                        "         or usunit (USA) instead of a PMC soldier. PMC-faction players still get PMC soldiers.")
                .defineEnum("mode", FactionMode.BASE);
        s.pop();

        s.push("base");
        HOSTILE_TO_OTHER_FACTIONS = s.comment("PMC soldiers attack players and PMC soldiers of other factions on sight.")
                .define("hostileToOtherFactions", true);
        HOSTILE_RANGE = s.comment("Max distance (blocks) at which a PMC soldier looks for enemies of other factions.")
                .defineInRange("hostileRange", 40, 8, 128);
        s.pop();

        s.push("global");
        CLAIM_WILD_UNITS = s.comment("Allow right-clicking (empty hand) an ownerless ruunit/usunit of your own faction to take control of it.")
                .define("claimWildUnits", false);
        s.pop();

        SERVER_SPEC = s.build();
    }

    // ---------- safe getters (server config is not loaded before a world starts) ----------
    public static FactionMode mode() {
        try { return MODE.get(); } catch (RuntimeException e) { return FactionMode.BASE; }
    }

    public static boolean hostileToOtherFactions() {
        try { return HOSTILE_TO_OTHER_FACTIONS.get(); } catch (RuntimeException e) { return true; }
    }

    public static int hostileRange() {
        try { return HOSTILE_RANGE.get(); } catch (RuntimeException e) { return 40; }
    }

    public static boolean claimWildUnits() {
        try { return CLAIM_WILD_UNITS.get(); } catch (RuntimeException e) { return false; }
    }

    public static String soundFor(Faction f) {
        return switch (f) {
            case RUSSIA -> SOUND_RUSSIA.get();
            case PMC -> SOUND_PMC.get();
            case USA -> SOUND_USA.get();
        };
    }

    private FractionsConfig() {}
}
