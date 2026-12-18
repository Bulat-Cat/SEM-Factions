package com.semfractions;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

import java.lang.reflect.Method;
import java.util.List;

/**
 * GLOBAL mode helper for vehicles that carry a converted (faction) crew.
 *
 *  1. PAINT   : Combined Arms VehicleSkinSupport.apply(hull, RU|US) - the same "sticky paint" CA uses for its own
 *               spawns, so the hull gets a skin from the faction's pool (config/tacz_sewv/vehicle_skins).
 *  2. SUPPLY  : fuel (energy) and ammunition are topped up to at least a configurable fraction. Ammo is resolved
 *               by CA's own TankSpawner.resolveEligibleAmmo(hull) (what the hull's guns really consume) and
 *               written through the hull's ITEM_HANDLER - the same path CA's VehicleAmmoStorage uses.
 *               A hull that holds something that is not ammo in a slot (e.g. a creative ammo box) is left alone.
 *
 * Everything is reflection based (SBW + Combined Arms are runtime dependencies only).
 */
public final class VehicleSupport {

    private static final String HULL_CLASS = "com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity";
    private static final String TAG_STAMP = "semfr:supplied_at";

    private static Class<?> hullClass;
    private static boolean hullLooked;

    public static boolean isHull(Entity e) {
        if (!hullLooked) {
            hullLooked = true;
            try {
                hullClass = Class.forName(HULL_CLASS, false, VehicleSupport.class.getClassLoader());
            } catch (Throwable t) {
                hullClass = null;
            }
        }
        return hullClass != null && hullClass.isInstance(e);
    }

    /** Idempotent. Safe to call every scan: paint is a no-op when already painted, supply has a cooldown. */
    public static void prepare(ServerLevel level, Entity hull, Faction faction) {
        if (faction != Faction.RUSSIA && faction != Faction.USA) return;
        if (!AddonConfig.enabled() || !isHull(hull)) return;
        if (AddonConfig.vehicleSkins()) paint(hull, faction);
        if (AddonConfig.vehicleSupply()) supply(level, hull);
    }

    /** After the crew was swapped in place: some hulls switch the engine off when the driver leaves. */
    public static void afterCrewSwap(Entity hull) {
        try {
            Class<?> fcp = CombinedArms.cls("compat.FcpCompat");
            Method m = CombinedArms.method(fcp, "startEngineNow", 1);
            if (m != null && m.getParameterTypes()[0].isInstance(hull)) m.invoke(null, hull);
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ paint

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void paint(Entity hull, Faction faction) {
        try {
            Class<?> support = CombinedArms.cls("skin.VehicleSkinSupport");
            Class<?> fc = CombinedArms.cls("crew.CrewFacts$Faction");
            if (support == null || fc == null) return;
            Object f = Enum.valueOf((Class) fc, faction == Faction.RUSSIA ? "RU" : "US");
            Method apply = CombinedArms.method(support, "apply", 2);
            if (apply != null) apply.invoke(null, hull, f);
        } catch (Throwable t) {
            SemFractions.LOGGER_WARN("Cannot paint vehicle: " + t);
        }
    }

    // ------------------------------------------------------------------ fuel + ammo

    private static void supply(ServerLevel level, Entity hull) {
        long now = level.getGameTime();
        long last = hull.getPersistentData().getLong(TAG_STAMP);
        if (last != 0L && now - last < AddonConfig.supplyCooldown()) return;
        hull.getPersistentData().putLong(TAG_STAMP, now);

        double min = AddonConfig.supplyMin();
        double frac = min + (1.0D - min) * level.getRandom().nextDouble();
        try { fuel(hull, frac); } catch (Throwable t) { SemFractions.LOGGER_WARN("Cannot refuel vehicle: " + t); }
        try { ammo(hull, frac); } catch (Throwable t) { SemFractions.LOGGER_WARN("Cannot rearm vehicle: " + t); }
    }

    private static void fuel(Entity hull, double frac) throws ReflectiveOperationException {
        Class<?> c = hull.getClass();
        Method has = find(c, "hasEnergyStorage", 0);
        if (has == null || !Boolean.TRUE.equals(has.invoke(hull))) return;
        Method getMax = find(c, "getMaxEnergy", 0), getCur = find(c, "getEnergy", 0), set = find(c, "setEnergy", 1);
        if (getMax == null || getCur == null || set == null) return;
        long max = ((Number) getMax.invoke(hull)).longValue();
        long cur = ((Number) getCur.invoke(hull)).longValue();
        long target = (long) (max * frac);
        if (cur >= target) return;
        Class<?> p = set.getParameterTypes()[0];
        Object v = p == long.class ? (Object) target : p == float.class ? (Object) (float) target
                : p == double.class ? (Object) (double) target : (Object) (int) target;
        set.invoke(hull, v);
    }

    private static void ammo(Entity hull, double frac) throws ReflectiveOperationException {
        IItemHandler inv = hull.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null);
        if (inv == null || inv.getSlots() == 0) return;
        Method eligible = CombinedArms.method(CombinedArms.cls("spawn.TankSpawner"), "resolveEligibleAmmo", 1);
        if (eligible == null) return;
        List<?> ammo = (List<?>) eligible.invoke(null, hull);
        if (ammo == null || ammo.isEmpty()) return;

        for (int slot = 0; slot < inv.getSlots(); slot++) {
            ItemStack cur = inv.getStackInSlot(slot);
            if (!cur.isEmpty() && !ammo.contains(cur.getItem())) continue; // creative box etc.
            Item item = cur.isEmpty() ? (Item) ammo.get(slot % ammo.size()) : cur.getItem();
            int want = Math.max(1, (int) (item.getMaxStackSize() * frac));
            int missing = want - cur.getCount();
            if (missing > 0) inv.insertItem(slot, new ItemStack(item, missing), false);
        }
    }

    private static Method find(Class<?> c, String name, int argc) {
        for (Method m : c.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == argc) return m;
        }
        return null;
    }

    private VehicleSupport() {}
}
