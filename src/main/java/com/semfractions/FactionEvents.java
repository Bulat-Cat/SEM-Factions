package com.semfractions;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Optional;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = SemFractions.MODID)
public final class FactionEvents {

    /** Chat prefix of every message this mod sends to a player. */
    private static final String TAG = SemFractions.DISPLAY_NAME; // "[SEM] Factions"

    /** Show the selection screen to everybody who has no faction yet. */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (FractionsConfig.FORCE_CHOICE.get() && FactionManager.get(player) == null) {
            FactionManager.openMenu(player, true);
        }
    }

    /** The cached FactionData must never survive into the next world. */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        FactionData.invalidate();
    }

    /**
     * SEM soldiers pick targets through vanilla target goals which end in Mob#setTarget.
     * - a soldier never targets its own owner
     * - if the soldier and the would-be victim fight for the same faction, the target is dropped.
     *
     * VOICE FIX: SEM's AbstractUnit#setTarget is
     *     old = getTarget(); super.setTarget(newTarget);               // <- this event fires in here
     *     if (newTarget != null && !newTarget.equals(old)) playSound(alert)
     * i.e. it compares the REQUESTED target, not the one that survived the event. So a vetoed friendly target
     * still produced the "enemy spotted" shout. The sound is emitted synchronously right after this handler, so
     * we flag the soldier as silent for exactly that call (restored next tick).
     */
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity mob = event.getEntity();
        LivingEntity target = event.getNewTarget();
        if (target == null || mob.level().isClientSide) return;
        if (!SemUnits.isSemUnit(mob)) return;

        UUID owner = SemUnits.ownerOf(mob);
        if (owner != null && owner.equals(target.getUUID())) {
            drop(event, mob);
            return;
        }

        if (!FractionsConfig.FRIENDLY_UNITS.get()) return;

        Faction a = SemUnits.allegiance(mob);
        if (a != null && a == SemUnits.allegiance(target)) {
            drop(event, mob);
        }
    }

    private static void drop(LivingChangeTargetEvent event, LivingEntity mob) {
        event.setNewTarget(null);
        silenceAlert(mob);
    }

    private static void silenceAlert(LivingEntity mob) {
        if (!GlobalPanelConfig.voiceFix() || mob.isSilent()) return;
        MinecraftServer server = mob.getServer();
        if (server == null) return;
        mob.setSilent(true);
        server.tell(new TickTask(server.getTickCount() + 1, () -> mob.setSilent(false)));
    }

    /** Players cannot hurt their own faction's soldiers (e.g. by accident with TaCZ bullets). */
    @SubscribeEvent
    public static void onAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        if (!(event.getSource().getEntity() instanceof Player attacker)) return;
        if (!FractionsConfig.PROTECT_SAME_FACTION.get()) return;
        if (!SemUnits.isSemUnit(victim)) return;

        Faction a = SemUnits.allegiance(attacker);
        if (a != null && a == SemUnits.allegiance(victim)) {
            event.setCanceled(true);
        }
    }

    /**
     * Per-tick logic. This event is fired for EVERY living entity every tick, so everything that is not
     * a SEM unit has to be rejected as early and as cheaply as possible.
     *   phase 3: faction hostility (BASE + GLOBAL)
     *   phase 0: owner orders (GLOBAL, legacy units only)
     */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob)) return;
        int phase = mob.tickCount % 10;
        if (phase != 0 && phase != 3) return;
        if (mob.level().isClientSide) return;
        if (!SemUnits.isSemUnit(mob)) return;

        if (phase == 3) {
            FactionHostility.tick(mob);
        } else if (FractionsConfig.mode() == FactionMode.GLOBAL) {
            ControlledUnits.tick(mob);
        }
    }

    /**
     * GLOBAL + LEGACY body only: the Recruit Table creates a PmcUnitEntity, sets its owner and adds it to the world.
     * We cancel that fresh unit and spawn a ruunit / usunit instead (by the owner's faction).
     *
     * In PANEL body (default) nothing is replaced: the PMC stays a PMC, so SEM's Commander panel and the
     * Combined Arms map can see and command it.
     */
    @SubscribeEvent
    public static void onJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()) return;
        if (FractionsConfig.mode() != FactionMode.GLOBAL) return;
        if (GlobalPanelConfig.panelMode()) return;

        Entity entity = event.getEntity();
        if (!"pmcunit".equals(SemUnits.path(entity))) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;

        UUID ownerId = SemUnits.ownerOf(entity);
        if (ownerId == null) return;
        if (level.getServer().getPlayerList().getPlayer(ownerId) == null) return;

        Faction faction = FactionManager.get(level.getServer(), ownerId);
        String id = faction == Faction.RUSSIA ? "ruunit" : faction == Faction.USA ? "usunit" : null;
        if (id == null) return; // PMC-faction players keep their PMC soldiers

        Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation("simpleenemymod", id));
        if (type.isEmpty()) return;

        event.setCanceled(true);
        final double x = entity.getX(), y = entity.getY(), z = entity.getZ();
        final float yRot = entity.getYRot();
        final EntityType<?> unitType = type.get();
        level.getServer().tell(new TickTask(level.getServer().getTickCount() + 1,
                () -> spawnControlled(level, unitType, ownerId, x, y, z, yRot)));
    }

    private static void spawnControlled(ServerLevel level, EntityType<?> type, UUID ownerId,
                                        double x, double y, double z, float yRot) {
        Entity raw = type.create(level);
        if (!(raw instanceof Mob mob)) return;
        mob.moveTo(x, y, z, yRot, 0.0F);
        // finalizeSpawn makes SEM equip the gun and build the goals
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.TRIGGERED, null, null);
        ControlledUnits.setOwner(mob, ownerId);
        ControlledUnits.setOrder(mob, ControlledUnits.Order.FOLLOW);
        level.addFreshEntity(mob);

        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
        if (owner != null) {
            owner.displayClientMessage(Component.literal(
                    TAG + " Your unit is ready. Right-click it with an empty hand to change its order."), false);
        }
    }

    /**
     * GLOBAL mode, empty hand:
     *  - PANEL body: optionally recruits (converts) a wild plain ruunit/usunit of your faction into your own PMC body.
     *  - LEGACY body / already legacy-owned units: cycles FOLLOW / HOLD / FREE. No inventory is ever opened.
     */
    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide()) return;
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (FractionsConfig.mode() != FactionMode.GLOBAL) return;

        Entity target = event.getTarget();
        String path = SemUnits.path(target);
        if (path == null || path.equals("pmcunit")) return;

        Player player = event.getEntity();
        if (!player.getMainHandItem().isEmpty()) return;

        UUID owner = ControlledUnits.getOwner(target);
        if (owner == null) {
            Faction pf = FactionManager.get(player);
            if (pf == null || pf != SemUnits.allegiance(target)) return;

            if (GlobalPanelConfig.panelMode()) {
                if (!GlobalPanelConfig.convertWild()) return;
                if (!(player instanceof ServerPlayer sp) || !(target instanceof Mob wild)) return;
                if (!SemUnits.isBaseUnit(target)) {
                    sp.displayClientMessage(Component.literal(TAG + " Specialists cannot be recruited this way."), true);
                    return;
                }
                if (UnitConversion.toOwnedPmc(sp, wild)) {
                    sp.displayClientMessage(Component.literal(
                            TAG + " Unit recruited. Open the Commander panel to give orders."), true);
                } else {
                    sp.displayClientMessage(Component.literal(
                            TAG + " Could not recruit this unit (SEM owner API not found)."), true);
                }
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }

            if (!FractionsConfig.claimWildUnits()) return;
            ControlledUnits.setOwner(target, player.getUUID());
            ControlledUnits.setOrder(target, ControlledUnits.Order.FOLLOW);
            player.displayClientMessage(Component.literal(TAG + " Unit under your command."), true);
        } else if (!owner.equals(player.getUUID())) {
            player.displayClientMessage(Component.literal(TAG + " This unit belongs to another player."), true);
        } else {
            ControlledUnits.Order next = ControlledUnits.getOrder(target).next();
            ControlledUnits.setOrder(target, next);
            player.displayClientMessage(Component.literal(TAG + " Order: " + next.label), true);
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        FactionCommand.register(event.getDispatcher());
    }

    private FactionEvents() {}
}
