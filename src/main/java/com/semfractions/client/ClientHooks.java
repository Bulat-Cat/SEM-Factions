package com.semfractions.client;

import com.semfractions.Faction;
import net.minecraft.client.Minecraft;

/** Only ever loaded on the physical client. */
public final class ClientHooks {

    public static void openSelectScreen(int current, boolean forced) {
        Minecraft.getInstance().setScreen(new FactionSelectScreen(Faction.fromOrdinal(current), forced));
    }

    private ClientHooks() {}
}
