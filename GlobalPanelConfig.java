package com.semfractions;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * serverconfig/sem_fractions-global.toml  (per world)
 *
 * Kept in a separate spec so the existing FractionsConfig does not have to change.
 */
public final class GlobalPanelConfig {

    public enum RecruitBody {
        /** Recruit Table keeps spawning SEM's own PmcUnitEntity. SEM Commander panel and Combined Arms map work 1:1. */
        PANEL,
        /** Old behaviour: the PMC is replaced by a ruunit/usunit that only knows FOLLOW/HOLD/FREE (right-click). */
        LEGACY
    }

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.EnumValue<RecruitBody> RECRUIT_BODY;
    public static final ForgeConfigSpec.BooleanValue CONVERT_WILD;
    public static final ForgeConfigSpec.BooleanValue VOICE_FIX;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("global");
        RECRUIT_BODY = b.comment(
                "GLOBAL mode only. What a recruited soldier is.",
                "PANEL  - the soldier stays a SEM PmcUnitEntity owned by you and counts as a soldier of YOUR faction",
                "         (friendly to you, hostile to other factions). Ctrl+<commander key> panel, the Combined Arms",
                "         map and the radio/quick wheel work for it, because all of them are hard-wired to PmcUnitEntity.",
                "LEGACY - old behaviour: a ruunit/usunit that is controlled with empty-hand right-click.")
                .defineEnum("recruitBody", RecruitBody.PANEL);
        CONVERT_WILD = b.comment(
                "GLOBAL mode + PANEL body: right-click (empty hand) an ownerless plain ruunit/usunit of your own faction",
                "to recruit it. It is replaced by a PMC body owned by you, so it appears in the commander panel.",
                "Combined Arms specialists (engineer, medic, combat engineer) are never converted.")
                .define("convertWildUnits", false);
        b.pop();

        b.push("sounds");
        VOICE_FIX = b.comment(
                "Mute the SEM 'enemy spotted' shout when the target was vetoed by the faction system",
                "(a soldier no longer yells at a friendly player).")
                .define("muteAlertForFriendlies", true);
        b.pop();

        SPEC = b.build();
    }

    public static boolean panelMode() {
        try {
            return RECRUIT_BODY.get() == RecruitBody.PANEL;
        } catch (RuntimeException e) {
            return true;
        }
    }

    public static boolean convertWild() {
        try {
            return CONVERT_WILD.get();
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static boolean voiceFix() {
        try {
            return VOICE_FIX.get();
        } catch (RuntimeException e) {
            return true;
        }
    }

    private GlobalPanelConfig() {}
}
