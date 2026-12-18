package com.semfractions;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.UUID;

/**
 * BASE (and GLOBAL) behaviour: a PMC soldier belongs to the faction of its owner and
 * attacks players / PMC soldiers that belong to a DIFFERENT faction.
 *
 * Works through Mob#setTarget, so it does not depend on SEM's internal goal selectors
 * (SEM rebuilds them whenever a role changes or a chunk loads).
 *
 * v3 PERFORMANCE: called once per second per PMC (the caller gates it). Players are taken from the level's player
 * list (a handful of entries, no spatial query) and other soldiers are queried by the PMC CLASS instead of every
 * LivingEntity (cows, bats, ... are never visited).
 */
public final class FactionHostility {

    public static void tick(Mob mob) {
        if (!FractionsConfig.hostileToOtherFactions()) return;
        if (!"pmcunit".equals(SemUnits.path(mob))) return;

        UUID owner = SemUnits.ownerOf(mob);
        if (owner == null) return; // ownerless PMCs stay neutral, as before

        Faction mine = FactionManager.get(mob.getServer(), owner);
        if (mine == null) return;

        LivingEntity current = mob.getTarget();
        if (current != null && current.isAlive()) return;
        if (SemUnits.isCeaseFire(mob)) return;

        double range = Math.min(mob.getAttributeValue(Attributes.FOLLOW_RANGE), FractionsConfig.hostileRange());
        double rangeSq = range * range;

        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;

        // 1) players
        for (Player p : mob.level().players()) {
            double d = mob.distanceToSqr(p);
            if (d > rangeSq || d >= bestDist) continue;
            if (!isEnemy(mob, mine, p) || !mob.hasLineOfSight(p)) continue;
            best = p;
            bestDist = d;
        }

        // 2) PMC soldiers of other factions
        AABB box = mob.getBoundingBox().inflate(range);
        List<Mob> units = mob.level().getEntitiesOfClass(unitClass(), box, e -> isEnemy(mob, mine, e));
        for (Mob e : units) {
            double d = mob.distanceToSqr(e);
            if (d < bestDist && mob.hasLineOfSight(e)) {
                best = e;
                bestDist = d;
            }
        }

        if (best != null) {
            mob.setTarget(best);
        }
    }

    @SuppressWarnings("unchecked")
    private static Class<Mob> unitClass() {
        Class<?> c = SemUnits.pmcClass();
        return c != null && Mob.class.isAssignableFrom(c) ? (Class<Mob>) c : Mob.class;
    }

    private static boolean isEnemy(Mob self, Faction mine, LivingEntity e) {
        if (e == self || !e.isAlive()) return false;

        if (e instanceof Player p) {
            if (p.isCreative() || p.isSpectator()) return false;
            Faction f = FactionManager.get(p);
            return f != null && f != mine;
        }

        if ("pmcunit".equals(SemUnits.path(e))) {
            UUID o = SemUnits.ownerOf(e);
            if (o == null) return false;
            Faction f = FactionManager.get(e.getServer(), o);
            return f != null && f != mine;
        }
        return false;
    }

    private FactionHostility() {}
}
