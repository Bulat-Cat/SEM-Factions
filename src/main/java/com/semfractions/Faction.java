package com.semfractions;

import org.jetbrains.annotations.Nullable;

/** The three factions of [SEM] Simple Enemy Mod. Order = order of the cards on screen. */
public enum Faction {
    RUSSIA("russia", 0xFFED1C24, 0xFFF2C230),
    PMC("pmc", 0xFF8A9A5B, 0xFFC4C4C4),
    USA("usa", 0xFF2F5BD0, 0xFFE8E8F0);

    /** Enum#values() clones the array on every call - keep one copy for hot paths. */
    private static final Faction[] VALUES = values();

    private final String id;
    private final int accent;
    private final int emblemColor;

    Faction(String id, int accent, int emblemColor) {
        this.id = id;
        this.accent = accent;
        this.emblemColor = emblemColor;
    }

    public String id() { return id; }
    public int accent() { return accent; }
    public int emblemColor() { return emblemColor; }

    public String nameKey() { return "faction." + SemFractions.MODID + "." + id; }
    public String shortKey() { return nameKey() + ".short"; }
    public String descKey() { return nameKey() + ".desc"; }

    @Nullable
    public static Faction fromOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : null;
    }

    @Nullable
    public static Faction fromId(String id) {
        for (Faction f : VALUES) {
            if (f.id.equalsIgnoreCase(id)) return f;
        }
        return null;
    }
}
