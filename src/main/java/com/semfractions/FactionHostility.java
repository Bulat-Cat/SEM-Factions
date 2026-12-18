package com.semfractions;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.UUID;

/**
 * BASE (and GLOBAL) behaviour: a PMC soldier belongs to the faction of its owner and
 * attacks players / PMC soldiers that belong to a DIFFERENT faction.
 *
 * Works through Mob#setTarget every 10 ticks, so it does not depend on SEM's internal goal selectors
 * (SEM rebuilds them whenever a role changes or a chunk loads).
 */
public final class FactionHostility {

    public static void tick(Mob mob) {
        if (mob.tickCount % 10 != 3) return;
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
        List<LivingEntity> candidates = mob.level().getEntitiesOfClass(
                LivingEntity.class,
                mob.getBoundingBox().inflate(range),
                e -> isEnemy(mob, mine, e));

        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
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
