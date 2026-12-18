package com.semfractions;

/**
 * Faction of the LOCAL player as last told by the server (see network.FactionSync).
 * Plain static holder without any client-only imports, so the packet handler can touch it on both sides.
 * -1 = unknown / no faction.
 */
public final class FactionClientState {

    private static volatile int ordinal = -1;

    public static void set(int value) { ordinal = value; }

    public static void clear() { ordinal = -1; }

    public static int ordinal() { return ordinal; }

    /** Local faction or null. */
    public static Faction faction() {
        int o = ordinal;
        Faction[] all = Faction.values();
        return o >= 0 && o < all.length ? all[o] : null;
    }

    private FactionClientState() {}
}
