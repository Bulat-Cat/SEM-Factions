package com.semfractions;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * GLOBAL mode: player-controlled ruunit / usunit.
 *
 * SEM's own commander system only knows PmcUnitEntity, so this addon keeps its own tiny
 * ownership + order layer in the entity's persistent NBT (survives restarts):
 *   FOLLOW - stays near the owner, teleports if left behind
 *   HOLD   - stands still, still fights what comes close
 *   FREE   - default SEM behaviour, but helps the owner in fights
 * Equipment/inventory of these units is never exposed.
 */
public final class ControlledUnits {

    private static final String OWNER_TAG = "SemFractionsOwner";
    private static final String ORDER_TAG = "SemFractionsOrder";

    public enum Order {
        FOLLOW("Following you"),
        HOLD("Holding position"),
        FREE("Free roaming");

        public final String label;

        Order(String label) { this.label = label; }

        public Order next() {
            Order[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    // ---------------- data ----------------

    @Nullable
    public static UUID getOwner(Entity unit) {
        CompoundTag data = unit.getPersistentData();
        return data.hasUUID(OWNER_TAG) ? data.getUUID(OWNER_TAG) : null;
    }

    public static void setOwner(Entity unit, UUID owner) {
        unit.getPersistentData().putUUID(OWNER_TAG, owner);
    }

    public static Order getOrder(Entity unit) {
        int i = unit.getPersistentData().getInt(ORDER_TAG);
        Order[] all = Order.values();
        return i >= 0 && i < all.length ? all[i] : Order.FOLLOW;
    }

    public static void setOrder(Entity unit, Order order) {
        unit.getPersistentData().putInt(ORDER_TAG, order.ordinal());
    }

    public static boolean isOwnedBy(Entity unit, Entity player) {
        UUID owner = SemUnits.ownerOf(unit);
        return owner != null && owner.equals(player.getUUID());
    }

    // ---------------- behaviour (called every tick, works every 10th) ----------------

    public static void tick(Mob mob) {
        if (mob.tickCount % 10 != 0) return;
        if ("pmcunit".equals(SemUnits.path(mob))) return; // PMC units use SEM's own commander system

        UUID ownerId = getOwner(mob);
        if (ownerId == null) return;

        MinecraftServer server = mob.getServer();
        if (server == null) return;
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
        if (owner == null || !owner.isAlive() || owner.level() != mob.level()) return;

        // 1) help the owner in a fight
        LivingEntity current = mob.getTarget();
        if (current == null || !current.isAlive()) {
            LivingEntity enemy = pickOwnerEnemy(mob, owner);
            if (enemy != null) mob.setTarget(enemy);
        }

        // 2) while fighting, SEM's combat AI is in charge
        LivingEntity target = mob.getTarget();
        if (target != null && target.isAlive()) return;

        // 3) orders
        double dist = mob.distanceTo(owner);
        switch (getOrder(mob)) {
            case FOLLOW -> {
                if (dist > 40.0D) {
                    mob.getNavigation().stop();
                    mob.moveTo(owner.getX(), owner.getY(), owner.getZ(), mob.getYRot(), mob.getXRot());
                } else if (dist > 6.0D) {
                    mob.getNavigation().moveTo(owner, 1.15D);
                } else if (dist < 3.5D && !mob.getNavigation().isDone()) {
                    mob.getNavigation().stop();
                }
            }
            case HOLD -> {
                if (!mob.getNavigation().isDone()) mob.getNavigation().stop();
            }
            case FREE -> { }
        }
    }

    @Nullable
    private static LivingEntity pickOwnerEnemy(Mob mob, Player owner) {
        LivingEntity attacker = owner.getLastHurtByMob();
        if (isValidTarget(mob, owner, attacker) && owner.tickCount - owner.getLastHurtByMobTimestamp() < 200) {
            return attacker;
        }
        LivingEntity victim = owner.getLastHurtMob();
        if (isValidTarget(mob, owner, victim) && owner.tickCount - owner.getLastHurtMobTimestamp() < 200) {
            return victim;
        }
        return null;
    }

    private static boolean isValidTarget(Mob mob, Player owner, @Nullable LivingEntity t) {
        if (t == null || !t.isAlive() || t == mob || t == owner) return false;
        if (mob.distanceToSqr(t) > 60.0D * 60.0D) return false;
        if (t instanceof Player p && (p.isCreative() || p.isSpectator())) return false;

        Faction mine = SemUnits.allegiance(mob);
        Faction theirs = SemUnits.allegiance(t);
        if (mine != null && mine == theirs) return false;

        UUID theirOwner = SemUnits.ownerOf(t);
        return theirOwner == null || !theirOwner.equals(owner.getUUID());
    }

    private ControlledUnits() {}
}
