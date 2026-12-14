package com.semfractions;

import net.minecraftforge.common.ForgeConfigSpec;

/** config/sem_fractions-common.toml */
public final class FractionsConfig {

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue FORCE_CHOICE;
    public static final ForgeConfigSpec.BooleanValue ALLOW_CHANGE;
    public static final ForgeConfigSpec.BooleanValue FRIENDLY_UNITS;
    public static final ForgeConfigSpec.BooleanValue PROTECT_SAME_FACTION;
    public static final ForgeConfigSpec.BooleanValue PLAY_SOUNDS;
    public static final ForgeConfigSpec.ConfigValue<String> SOUND_RUSSIA;
    public static final ForgeConfigSpec.ConfigValue<String> SOUND_PMC;
    public static final ForgeConfigSpec.ConfigValue<String> SOUND_USA;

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
