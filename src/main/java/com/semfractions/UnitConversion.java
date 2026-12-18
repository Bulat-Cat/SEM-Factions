package com.semfractions;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/**
 * GLOBAL + PANEL: turns a wild ruunit/usunit into a PmcUnitEntity owned by the player.
 *
 * Why: SEM's Commander panel (CommanderMenuScreen) lists entities with
 * level.getEntitiesOfClass(PmcUnitEntity.class, ...) and PacketIssueOrder / Combined Arms'
 * OrderAuth / map orders / FOB / quick wheel all cast to PmcUnitEntity. RUunitEntity and USunitEntity are
 * SIBLINGS of PmcUnitEntity (both extend AbstractUnit), so they can never appear in those UIs.
 * The PMC body is what makes the real panels work. Faction logic (SemUnits#allegiance) treats a PMC as a
 * soldier of its owner's faction.
 */
public final class UnitConversion {

    private static final String[] OWNER_SETTERS = {"setOwnerUUID", "setOwner", "setOwnerId"};

    public static boolean toOwnedPmc(ServerPlayer player, Mob wild) {
        ServerLevel level = player.serverLevel();
        Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation("simpleenemymod", "pmcunit"));
        if (type.isEmpty()) return false;

        Entity raw = type.get().create(level);
        if (!(raw instanceof Mob pmc)) return false;

        pmc.moveTo(wild.getX(), wild.getY(), wild.getZ(), wild.getYRot(), 0.0F);
        pmc.finalizeSpawn(level, level.getCurrentDifficultyAt(pmc.blockPosition()), MobSpawnType.TRIGGERED, null, null);

        if (!setOwner(pmc, player.getUUID())) {
            pmc.discard();
            return false;
        }
        wild.discard();
        level.addFreshEntity(pmc);
        return true;
    }

    private static boolean setOwner(Mob pmc, UUID owner) {
        for (String name : OWNER_SETTERS) {
            try {
                Method m = pmc.getClass().getMethod(name, UUID.class);
                m.invoke(pmc, owner);
                return true;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // try next name
            }
        }
        return false;
    }

    private UnitConversion() {}
}
