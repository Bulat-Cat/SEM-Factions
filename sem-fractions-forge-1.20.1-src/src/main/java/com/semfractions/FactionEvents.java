package com.semfractions;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = SemFractions.MODID)
public final class FactionEvents {

    /** Show the selection screen to everybody who has no faction yet. */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (FractionsConfig.FORCE_CHOICE.get() && FactionManager.get(player) == null) {
            FactionManager.openMenu(player, true);
        }
    }

    /**
     * The heart of the addon. SEM soldiers pick targets through vanilla target goals which end in Mob#setTarget.
     * If the soldier and the would-be victim fight for the same faction, the target is dropped.
     */
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity mob = event.getEntity();
        LivingEntity target = event.getNewTarget();
        if (target == null || mob.level().isClientSide) return;
        if (!FractionsConfig.FRIENDLY_UNITS.get()) return;
        if (!SemUnits.isSemUnit(mob)) return;

        Faction a = SemUnits.allegiance(mob);
        if (a != null && a == SemUnits.allegiance(target)) {
            event.setNewTarget(null);
        }
    }

    /** Players cannot hurt their own faction's soldiers (e.g. by accident with TaCZ bullets). */
    @SubscribeEvent
    public static void onAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        if (!FractionsConfig.PROTECT_SAME_FACTION.get()) return;
        if (!(event.getSource().getEntity() instanceof Player attacker)) return;
        if (!SemUnits.isSemUnit(victim)) return;

        Faction a = SemUnits.allegiance(attacker);
        if (a != null && a == SemUnits.allegiance(victim)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        FactionCommand.register(event.getDispatcher());
    }

    private FactionEvents() {}
}
