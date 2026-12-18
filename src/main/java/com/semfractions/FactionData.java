package com.semfractions;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Persistent per-player faction choice (world/data/sem_factions.dat). Keyed by UUID, so it survives death,
 * relogs and restarts.
 *
 * Worlds created with the old "[SEM] Fractions" build have world/data/sem_fractions.dat - it is read once
 * and copied into the new file automatically.
 *
 * FactionManager.get(...) is called many times per second (targeting, hostility, attack events), so the
 * instance is cached per server instead of going through DimensionDataStorage each time.
 */
public class FactionData extends SavedData {

    private static final String NAME = "sem_factions";
    private static final String LEGACY_NAME = "sem_fractions";

    private static MinecraftServer cachedServer;
    private static FactionData cached;

    private final Map<UUID, Faction> factions = new HashMap<>();

    public static FactionData get(MinecraftServer server) {
        if (cached != null && cachedServer == server) return cached;

        DimensionDataStorage storage = server.overworld().getDataStorage();
        FactionData data = storage.get(FactionData::load, NAME);
        if (data == null) {
            data = new FactionData();
            FactionData legacy = storage.get(FactionData::load, LEGACY_NAME);
            if (legacy != null) {
                data.factions.putAll(legacy.factions);
                SemFractions.LOGGER_WARN("Imported " + data.factions.size() + " faction choices from the old sem_fractions.dat");
            }
            data.setDirty();
            storage.set(NAME, data);
        }
        cachedServer = server;
        cached = data;
        return data;
    }

    /** Call when the server stops so a stale instance is never reused by the next world. */
    public static void invalidate() {
        cachedServer = null;
        cached = null;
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
