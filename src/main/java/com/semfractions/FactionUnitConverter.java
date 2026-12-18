package com.semfractions;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * GLOBAL mode: turns EVERY ruunit / usunit (existing and freshly spawned) into a PMC unit owned by a player
 * of that faction.
 *
 * ruunit / usunit / combat engineer -> simpleenemymod:pmcunit
 * medic                             -> simpleenemymod:pmcunit
 * engineer (on foot)                -> tacz_sewv:pmc_commander
 *
 * v2 CHANGES
 *  - VEHICLE CREWS ARE CONVERTED IN PLACE. When a ruunit / usunit sits in a Superb Warfare hull, the WHOLE crew of
 *    that hull is replaced in one go: PMC units are built first, the old ones leave the seats, the PMCs board
 *    again in the ORIGINAL seat order (seat 0 = driver stays the driver). The hull itself is never replaced, so
 *    tanks / helicopters keep position, speed, damage, loot flags and Combined Arms vehicle data.
 *    A crew is only touched when ALL passengers are convertible units of ONE faction (never players / mixed crews).
 *  - Every hull with a faction crew gets the faction paint and a fuel / ammo top-up (see VehicleSupport).
 *  - New triggers: EntityMountEvent (a unit boards later, e.g. SeekAbandonedVehicle) and the periodic scan also
 *    visits converted PMCs that ride a hull.
 *  - Everything is limited to GLOBAL mode.
 *
 * The unit is put into a scoreboard team (semfr_ru / semfr_us). That one object gives us, for free,
 *  - the client the information "this PMC is Russian / American" (render swap),
 *  - a red / blue coloured name with prefix in every chat message, incl. death messages.
 */
@Mod.EventBusSubscriber(modid = SemFractions.MODID)
public final class FactionUnitConverter {

    public static final String TEAM_RU = "semfr_ru";
    public static final String TEAM_US = "semfr_us";

    private static final String TAG_ARMOR_ISSUED = "sewv:armor_issued"; // NpcArmor.ISSUED
    private static final String TAG_KEEP = "semfr:keep";                // set it by command to exclude a unit

    private static final String[] OWNER_SETTERS = {"setOwnerUUID", "setOwner", "setOwnerId"};

    @Nullable
    static Faction unitFaction(Entity e) {
        String path = SemUnits.path(e);
        if ("ruunit".equals(path)) return Faction.RUSSIA;
        if ("usunit".equals(path)) return Faction.USA;
        return null;
    }

    /** Faction of an already converted PMC (via its scoreboard team), else null. */
    @Nullable
    static Faction convertedFaction(Entity e) {
        Team team = e.getTeam();
        if (team == null) return null;
        if (TEAM_RU.equals(team.getName())) return Faction.RUSSIA;
        if (TEAM_US.equals(team.getName())) return Faction.USA;
        return null;
    }

    private static boolean active() {
        return AddonConfig.enabled() && FractionsConfig.mode() == FactionMode.GLOBAL;
    }

    // ------------------------------------------------------------------ triggers

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !active()) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!(event.getEntity() instanceof Mob mob) || unitFaction(mob) == null) return;
        schedule(level, mob);
    }

    /** A unit (or converted PMC) boards something: re-check its vehicle two ticks later. */
    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (!event.isMounting() || event.getEntityMounting().level().isClientSide()) return;
        if (!(event.getEntityMounting().level() instanceof ServerLevel level) || !active()) return;
        if (!(event.getEntityMounting() instanceof Mob mob)) return;
        if (unitFaction(mob) == null && convertedFaction(mob) == null) return;
        if (!VehicleSupport.isHull(event.getEntityBeingMounted())) return;
        schedule(level, mob);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side.isClient()) return;
        if (!(event.level instanceof ServerLevel level) || !active()) return;
        if (level.getGameTime() % AddonConfig.scanInterval() != 0) return;
        if (level.getServer().getPlayerList().getPlayers().isEmpty()) return;

        List<Mob> found = new ArrayList<>();
        Map<Entity, Faction> hulls = new java.util.IdentityHashMap<>();
        for (Entity e : level.getAllEntities()) {
            if (!(e instanceof Mob mob)) continue;
            if (unitFaction(mob) != null) {
                found.add(mob);
            } else if (mob.isPassenger()) {
                Faction cf = convertedFaction(mob);
                Entity v = mob.getVehicle();
                if (cf != null && v != null) hulls.putIfAbsent(v, cf);
            }
        }
        for (Mob mob : found) tryConvert(level, mob);
        for (Map.Entry<Entity, Faction> en : hulls.entrySet()) {
            if (!en.getKey().isRemoved()) VehicleSupport.prepare(level, en.getKey(), en.getValue());
        }
    }

    private static void schedule(ServerLevel level, Mob mob) {
        MinecraftServer server = level.getServer();
        server.tell(new TickTask(server.getTickCount() + 2, () -> process(level, mob)));
    }

    private static void process(ServerLevel level, Mob mob) {
        if (!active() || mob.isRemoved() || !mob.isAlive() || mob.level() != level) return;
        if (unitFaction(mob) != null) {
            tryConvert(level, mob);
            return;
        }
        Faction cf = convertedFaction(mob);
        Entity vehicle = mob.getVehicle();
        if (cf != null && vehicle != null) VehicleSupport.prepare(level, vehicle, cf);
    }

    // ------------------------------------------------------------------ conversion

    static void tryConvert(ServerLevel level, Mob old) {
        if (old.isRemoved() || !old.isAlive() || old.level() != level) return;
        Faction faction = unitFaction(old);
        if (faction == null) return;
        if (old.getPersistentData().getBoolean(TAG_KEEP)) return;

        Entity vehicle = old.getVehicle();
        if (vehicle != null) {
            handleCrewMember(level, old, faction, vehicle);
            return;
        }
        if (old.isVehicle()) return;

        ServerPlayer owner = pickOwner(level, old, faction);
        if (owner == null) return; // nobody of that faction online - try again on the next scan

        Mob pmc = buildPmc(level, old, faction, owner, true);
        if (pmc == null) return;
        old.discard();
        level.addFreshEntity(pmc);
        markTeam(level, pmc, faction);
        CombinedArms.issueName(pmc);
    }

    /** A faction unit sits in something: paint + supply the hull, then (optionally) swap the whole crew in place. */
    private static void handleCrewMember(ServerLevel level, Mob old, Faction faction, Entity vehicle) {
        if (!VehicleSupport.isHull(vehicle)) return; // horses, boats, minecarts: leave alone
        VehicleSupport.prepare(level, vehicle, faction);
        if (AddonConfig.convertVehicleCrews()) convertCrew(level, old, faction, vehicle);
    }

    private static void convertCrew(ServerLevel level, Mob trigger, Faction faction, Entity hull) {
        List<Entity> passengers = new ArrayList<>(hull.getPassengers()); // seat order
        if (passengers.isEmpty()) return;
        for (Entity p : passengers) {
            if (!(p instanceof Mob m) || !m.isAlive() || m.isVehicle()) return;
            if (unitFaction(m) != faction || m.getPersistentData().getBoolean(TAG_KEEP)) return; // players / mixed crew
        }
        ServerPlayer owner = pickOwner(level, trigger, faction);
        if (owner == null) return;

        // 1) build every replacement first - if one fails nothing has changed yet
        List<Mob> fresh = new ArrayList<>();
        for (Entity p : passengers) {
            Mob pmc = buildPmc(level, (Mob) p, faction, owner, false);
            if (pmc == null) {
                for (Mob m : fresh) m.discard();
                return;
            }
            fresh.add(pmc);
        }
        // 2) old crew out
        for (Entity p : passengers) p.stopRiding();
        for (Entity p : passengers) p.discard();
        // 3) new crew in, in the original seat order (first rider = driver)
        for (Mob pmc : fresh) level.addFreshEntity(pmc);
        for (Mob pmc : fresh) {
            if (!pmc.startRiding(hull, true)) {
                SemFractions.LOGGER_WARN("Crew member could not re-board " + EntityType.getKey(hull.getType()));
            }
            markTeam(level, pmc, faction);
            CombinedArms.issueName(pmc);
        }
        VehicleSupport.afterCrewSwap(hull);
        VehicleSupport.prepare(level, hull, faction);
    }

    /** Creates and equips (but does not add) the PMC replacement of one ruunit / usunit. */
    @Nullable
    private static Mob buildPmc(ServerLevel level, Mob old, Faction faction, ServerPlayer owner, boolean allowCommander) {
        String path = EntityType.getKey(old.getType()).getPath();
        boolean engineer = path.contains("engineer") && !path.contains("combat");

        EntityType<?> type = null;
        boolean commander = false;
        if (allowCommander && engineer && AddonConfig.engineerToCommander()) {
            type = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation(CombinedArms.MODID, "pmc_commander")).orElse(null);
            commander = type != null;
        }
        if (type == null) {
            type = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation("simpleenemymod", "pmcunit")).orElse(null);
        }
        if (type == null) return null;

        Entity raw = type.create(level);
        if (!(raw instanceof Mob pmc)) return null;

        // make sure the player's PMC "faction" exists BEFORE the unit joins: NpcIdentity reads it on join
        FactionIdentityEnforcer.ensure(owner, faction);

        pmc.moveTo(old.getX(), old.getY(), old.getZ(), old.getYRot(), 0.0F);
        pmc.getPersistentData().putBoolean(TAG_ARMOR_ISSUED, true); // stop CA from issuing the PMC armour pool
        pmc.finalizeSpawn(level, level.getCurrentDifficultyAt(pmc.blockPosition()), MobSpawnType.TRIGGERED, null, null);

        if (!setOwner(pmc, owner.getUUID())) {
            pmc.discard();
            return null;
        }
        if (!commander) {
            clearWeapons(pmc);
            CombinedArms.equipFactionGun(pmc, faction);
            dress(level, pmc, faction);
        }
        return pmc;
    }

    @Nullable
    private static ServerPlayer pickOwner(ServerLevel level, Mob unit, Faction faction) {
        ServerPlayer best = null;
        double bestDist = Double.MAX_VALUE;
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            if (FactionManager.get(p) != faction) continue;
            double d = p.level() == level ? p.distanceToSqr(unit) : 1.0E18;
            if (best == null || d < bestDist) {
                best = p;
                bestDist = d;
            }
        }
        return best;
    }

    private static boolean setOwner(Mob pmc, UUID owner) {
        for (String name : OWNER_SETTERS) {
            for (Method m : pmc.getClass().getMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != 1) continue;
                if (!m.getParameterTypes()[0].isAssignableFrom(UUID.class)) continue;
                try {
                    m.invoke(pmc, owner);
                    return true;
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // try the next candidate
                }
            }
        }
        return false;
    }

    /** Removes the PMC's default gun (hands + the two weapon slots of the SEM inventory). */
    private static void clearWeapons(Mob pmc) {
        pmc.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        pmc.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        IItemHandler inv = pmc.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null);
        if (inv == null) return;
        for (int i = 0; i < Math.min(2, inv.getSlots()); i++) {
            ItemStack in = inv.getStackInSlot(i);
            if (!in.isEmpty()) inv.extractItem(i, in.getCount(), false);
        }
    }

    /** Armour of the RU / US pool, exactly what Combined Arms gives a ruunit / usunit. */
    private static void dress(ServerLevel level, Mob pmc, Faction faction) {
        Map<EquipmentSlot, List<Item>> bySlot = new EnumMap<>(EquipmentSlot.class);
        for (String id : CombinedArms.armorList(level, faction)) {
            ResourceLocation key = ResourceLocation.tryParse(id);
            if (key == null) continue;
            Item item = ForgeRegistries.ITEMS.getValue(key);
            if (item instanceof ArmorItem armor) {
                bySlot.computeIfAbsent(armor.getEquipmentSlot(), s -> new ArrayList<>()).add(item);
            }
        }
        IItemHandler inv = pmc.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null);
        for (Map.Entry<EquipmentSlot, List<Item>> e : bySlot.entrySet()) {
            EquipmentSlot slot = e.getKey();
            if (!pmc.getItemBySlot(slot).isEmpty()) continue;
            List<Item> pool = e.getValue();
            ItemStack stack = new ItemStack(pool.get(pmc.getRandom().nextInt(pool.size())));
            int index = 2 + slot.getIndex(); // same layout as NpcArmor.wear
            if (inv != null && index < inv.getSlots()) {
                inv.insertItem(index, stack, false);
            } else {
                pmc.setItemSlot(slot, stack);
            }
        }
    }

    // ------------------------------------------------------------------ team = client marker + coloured name

    public static void markTeam(ServerLevel level, Entity unit, Faction faction) {
        Scoreboard sb = level.getScoreboard();
        boolean ru = faction == Faction.RUSSIA;
        String name = ru ? TEAM_RU : TEAM_US;
        ChatFormatting color = ru ? ChatFormatting.RED : ChatFormatting.BLUE;
        PlayerTeam team = sb.getPlayerTeam(name);
        if (team == null) team = sb.addPlayerTeam(name);
        team.setColor(color);
        team.setDisplayName(Component.literal(ru ? "РФ" : "USA"));
        team.setPlayerPrefix(Component.literal(ru ? "[РФ] " : "[US] ").withStyle(color));
        team.setAllowFriendlyFire(true);
        sb.addPlayerToTeam(unit.getStringUUID(), team);
    }

    private FactionUnitConverter() {}
}
