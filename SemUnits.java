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
 * Knows which entities belong to [SEM] Simple Enemy Mod (and to addons built on top of it, e.g.
 * "SBW: Combined Arms") and which faction ("allegiance") an entity currently fights for.
 *
 * Units are recognised by their CLASS (RUunitEntity / USunitEntity / PmcUnitEntity and any subclass), not only by
 * the registry id "simpleenemymod:ruunit|usunit|pmcunit". Combined Arms registers its soldiers under its own
 * namespace (tacz_sewv:ru_combat_engineer, ...) but they extend the SEM classes.
 *
 * v3 PERFORMANCE: {@link #path(Entity)} is called for every living entity in the world (tick / target / attack
 * events). The answer only depends on the entity CLASS, so it is computed once per class and then served from a
 * map. No ResourceLocation / registry lookups happen on the hot path any more.
 *
 * SEM is read through reflection on purpose: the addon still compiles without the SEM jar.
 * SEM itself is a REQUIRED runtime dependency (see mods.toml).
 */
public final class SemUnits {

    private static final String SEM_NAMESPACE = "simpleenemymod";
    private static final String UNIT_PACKAGE = "net.nekoyuni.SimpleEnemyMod.entity.unit.";
    private static final String NONE = "";

    private static final Map<Class<?>, Optional<Method>> OWNER_GETTERS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> ORDER_GETTERS = new ConcurrentHashMap<>();
    /** entity class -> "ruunit" | "usunit" | "pmcunit" | "" (not a SEM unit) */
    private static final Map<Class<?>, String> PATH_CACHE = new ConcurrentHashMap<>();

    private static volatile boolean loaded;
    private static Class<?> ruClass, usClass, pmcClass;

    private static void load() {
        if (loaded) return;
        synchronized (SemUnits.class) {
            if (loaded) return;
            ruClass = find("RUunitEntity");
            usClass = find("USunitEntity");
            pmcClass = find("PmcUnitEntity");
            loaded = true;
        }
    }

    @Nullable
    private static Class<?> find(String simpleName) {
        try {
            return Class.forName(UNIT_PACKAGE + simpleName, false, SemUnits.class.getClassLoader());
        } catch (Throwable t) {
            return null;
        }
    }

    /** SEM's PmcUnitEntity class, or null if it could not be found. */
    @Nullable
    public static Class<?> pmcClass() {
        load();
        return pmcClass;
    }

    public static boolean isSemUnit(Entity entity) {
        return path(entity) != null;
    }

    /**
     * "ruunit", "usunit", "pmcunit" or null when the entity is not a SEM soldier.
     * Subclasses (Combined Arms engineers, medics, PMC commander...) map to their SEM parent.
     */
    @Nullable
    public static String path(Entity entity) {
        if (entity instanceof Player) return null;
        Class<?> c = entity.getClass();
        String cached = PATH_CACHE.get(c);
        if (cached == null) {
            cached = resolve(c, entity);
            PATH_CACHE.put(c, cached);
        }
        return cached.isEmpty() ? null : cached;
    }

    private static String resolve(Class<?> c, Entity sample) {
        load();
        if (ruClass != null && ruClass.isAssignableFrom(c)) return "ruunit";
        if (usClass != null && usClass.isAssignableFrom(c)) return "usunit";
        if (pmcClass != null && pmcClass.isAssignableFrom(c)) return "pmcunit";

        // fallback (class lookup failed): registry id of the first entity of this class we see
        ResourceLocation key = EntityType.getKey(sample.getType());
        if (!SEM_NAMESPACE.equals(key.getNamespace())) return NONE;
        String p = key.getPath();
        return p.equals("ruunit") || p.equals("usunit") || p.equals("pmcunit") ? p : NONE;
    }

    /** True only for the plain SEM soldier ("simpleenemymod:*"), false for addon specialists. */
    public static boolean isBaseUnit(Entity entity) {
        return SEM_NAMESPACE.equals(EntityType.getKey(entity.getType()).getNamespace()) && path(entity) != null;
    }

    /**
     * Player -> the faction he picked (null = hasn't picked)
     * ruunit / usunit (+ subclasses) -> RUSSIA / USA
     * pmcunit (+ subclasses) -> faction of its owner, PMC if it has no owner / owner without a faction
     * anything else -> null (not part of the faction system)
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
     * pmcunit -> PmcUnitEntity#getOwnerUUID() (SEM's own data, via reflection)
     * ruunit / usunit -> the owner stored by this addon (legacy GLOBAL control), otherwise null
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
