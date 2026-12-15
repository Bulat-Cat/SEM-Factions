package com.semfractions;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Knows which entities belong to [SEM] Simple Enemy Mod and which faction ("allegiance")
 * an entity currently fights for. No compile-time dependency on SEM is needed.
 */
public final class SemUnits {

    private static final String SEM_NAMESPACE = "simpleenemymod";
    private static final Map<Class<?>, Optional<Method>> OWNER_GETTERS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> ORDER_GETTERS = new ConcurrentHashMap<>();

    public static boolean isSemUnit(Entity entity) {
        return path(entity) != null;
    }

    /** "ruunit", "usunit", "pmcunit" or null when the entity is not a SEM soldier. */
    @Nullable
    public static String path(Entity entity) {
        ResourceLocation key = EntityType.getKey(entity.getType());
        if (!SEM_NAMESPACE.equals(key.getNamespace())) return null;
        String path = key.getPath();
        return path.equals("ruunit") || path.equals("usunit") || path.equals("pmcunit") ? path : null;
    }

    /**
     * Player          -> the faction he picked (null = hasn't picked)
     * ruunit / usunit -> RUSSIA / USA
     * pmcunit         -> faction of its owner (a "sub-unit" of that faction), PMC if it has no owner / owner without a faction
     * anything else   -> null (not part of the faction system)
     */
    @Nullable
    public static Faction allegiance(Entity entity) {
        if (entity instanceof Player) {
            return FactionManager.get(entity);
        }
        String path = path(entity);
        if (path == null) return null;
        return switch (path) {
            case "ruunit" -> Faction.RUSSIA;
            case "usunit" -> Faction.USA;
            default -> {
                UUID owner = ownerOf(entity);
                Faction f = owner == null ? null : FactionManager.get(entity.getServer(), owner);
                yield f != null ? f : Faction.PMC;
            }
        };
    }

    /**
     * Owner of a SEM soldier.
     *  pmcunit         -> PmcUnitEntity#getOwnerUUID() (SEM's own data, via reflection)
     *  ruunit / usunit -> the owner stored by this addon (GLOBAL mode), otherwise null
     */
    @Nullable
    public static UUID ownerOf(Entity entity) {
        String path = path(entity);
        if (path == null) return null;
        if (!path.equals("pmcunit")) {
            return ControlledUnits.getOwner(entity);
        }
        return reflectOwner(entity);
    }

    /** True if a PMC soldier currently has the "cease fire" order. */
    public static boolean isCeaseFire(Entity entity) {
        Optional<Method> getter = ORDER_GETTERS.computeIfAbsent(entity.getClass(), c -> {
            try {
                return Optional.of(c.getMethod("getOrder"));
            } catch (ReflectiveOperationException e) {
                return Optional.empty();
            }
        });
        if (getter.isEmpty()) return false;
        try {
            Object order = getter.get().invoke(entity);
            return order != null && "CEASE_FIRE".equals(String.valueOf(order));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    @Nullable
    private static UUID reflectOwner(Entity entity) {
        Optional<Method> getter = OWNER_GETTERS.computeIfAbsent(entity.getClass(), c -> {
            try {
                return Optional.of(c.getMethod("getOwnerUUID"));
            } catch (ReflectiveOperationException e) {
                return Optional.empty();
            }
        });
        if (getter.isEmpty()) return null;
        try {
            return getter.get().invoke(entity) instanceof UUID uuid ? uuid : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private SemUnits() {}
}
