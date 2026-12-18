package com.semfractions;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Persistent per-player faction choice (world/data/sem_fractions.dat). Keyed by UUID, so it survives death, relogs and restarts. */
public class FactionData extends SavedData {

    private static final String NAME = "sem_fractions";

    private final Map<UUID, Faction> factions = new HashMap<>();

    public static FactionData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FactionData::load, FactionData::new, NAME);
    }

    @Nullable
    public Faction get(UUID player) {
        return factions.get(player);
    }

    public void set(UUID player, Faction faction) {
        factions.put(player, faction);
        setDirty();
    }

    public void remove(UUID player) {
        if (factions.remove(player) != null) setDirty();
    }

    public static FactionData load(CompoundTag tag) {
        FactionData data = new FactionData();
        ListTag list = tag.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            Faction f = Faction.fromId(entry.getString("faction"));
            if (entry.hasUUID("uuid") && f != null) {
                data.factions.put(entry.getUUID("uuid"), f);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        factions.forEach((uuid, faction) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("uuid", uuid);
            entry.putString("faction", faction.id());
            list.add(entry);
        });
        tag.put("players", list);
        return tag;
    }
}
