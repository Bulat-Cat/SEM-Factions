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
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Turns every ruunit / usunit near a player of that faction into a PMC unit owned by that player.
 *
 *   ruunit / usunit / combat engineer -> simpleenemymod:pmcunit
 *   medic                             -> simpleenemymod:pmcunit   (medics are not implemented yet)
 *   engineer                          -> tacz_sewv:pmc_commander  (commander unit of Combined Arms)
 *
 * The PMC gets the RU / US weapon pool (SEM RuWeaponEquipper / UsWeaponEquipper) and the RU / US armour pool
 * (Combined Arms config / WorldVehicleClasses). Because it is a real PmcUnitEntity the SEM Commander panel,
 * Combined Arms map, radio and quick wheel work with it.
 *
 * The unit is put into a scoreboard team (semfr_ru / semfr_us). That one object gives us, for free,
 *   - the client the information "this PMC is Russian / American" (render swap),
 *   - a red / blue coloured name with prefix ([RU] / [US]) in every chat message, incl. death messages.
 *
 * PERFORMANCE (compared to the previous version)
 *   - the periodic scan no longer walks level.getAllEntities(): it only looks at an AABB of
 *     AddonConfig.scanRadius() blocks (default 256) around each player of the Russia / USA faction;
 *   - at most AddonConfig.maxConversionsPerScan() units are converted per scan;
 *   - units loaded from disk are left to the scan (no burst of conversions at chunk load);
 *   - entity types, the engineer check, setOwner reflection and the armour pool are cached;
 *   - the scoreboard team is only touched when it really changes (every touch is a packet to all players).
 */
@Mod.EventBusSubscriber(modid = SemFractions.MODID)
public final class FactionUnitConverter {

    /** Internal team ids. Kept from the old version so existing worlds do not get orphan teams. */
    public static final String TEAM_RU = "semfr_ru";
    public static final String TEAM_US = "semfr_us";

    private static final String TAG_ARMOR_ISSUED = "sewv:armor_issued";   // NpcArmor.ISSUED
    private static final String TAG_KEEP = "semfr:keep";                  // set it by command to exclude a unit
    private static final String[] OWNER_SETTERS = {"setOwnerUUID", "setOwner", "setOwnerId"};
    private static final long POOL_TTL_TICKS = 1200L;                     // armour pool is re-read once a minute

    // ------------------------------------------------------------------ caches

    private static EntityType<?> pmcType;
    private static EntityType<?> commanderType;
    private static final Map<EntityType<?>, Boolean> ENGINEER_TYPES = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> OWNER_SETTER_CACHE = new ConcurrentHashMap<>();
    private static final ArmorPool[] POOLS = new ArmorPool[Faction.values().length];

    private static final class ArmorPool {
        final long stamp;
        final Map<EquipmentSlot, List<Item>> bySlot;
        ArmorPool(long stamp, Map<EquipmentSlot, List<Item>> bySlot) { this.stamp = stamp; this.bySlot = bySlot; }
    }

    @Nullable
    private static EntityType<?> pmcType() {
        if (pmcType == null) {
            pmcType = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation("simpleenemymod", "pmcunit")).orElse(null);
        }
        return pmcType;
    }

    @Nullable
    private static EntityType<?> commanderType() {
        if (commanderType == null) {
            commanderType = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation(CombinedArms.MODID, "pmc_commander")).orElse(null);
        }
        return commanderType;
    }

    private static boolean isEngineer(EntityType<?> type) {
        return ENGINEER_TYPES.computeIfAbsent(type, t -> {
            String path = EntityType.getKey(t).getPath();
            return path.contains("engineer") && !path.contains("combat");
        });
    }

    @Nullable
    static Faction unitFaction(Entity e) {
        String path = SemUnits.path(e);
        if ("ruunit".equals(path)) return Faction.RUSSIA;
        if ("usunit".equals(path)) return Faction.USA;
        return null;
    }

    // ------------------------------------------------------------------ triggers

    /** Freshly SPAWNED units are converted at once. Units loaded from disk are picked up by the scan (with a budget). */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk() || !AddonConfig.enabled()) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!(event.getEntity() instanceof Mob mob) || unitFaction(mob) == null) return;
        schedule(level, mob);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side.isClient()) return;
        if (!(event.level instanceof ServerLevel level) || !AddonConfig.enabled()) return;
        if (level.getGameTime() % AddonConfig.scanInterval() != 0) return;

        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) return;

        final double radius = AddonConfig.scanRadius();
        int budget = AddonConfig.maxConversionsPerScan();
        Set<Integer> seen = null;

        for (ServerPlayer player : players) {
            final Faction wanted = FactionManager.get(player);
            if (wanted != Faction.RUSSIA && wanted != Faction.USA) continue;

            // Radius search around the player instead of walking every entity of the world.
            List<Mob> found = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(radius),
                    m -> unitFaction(m) == wanted);
            if (found.isEmpty()) continue;

            if (seen == null) seen = new HashSet<>();
            for (Mob mob : found) {
                if (!seen.add(mob.getId())) continue; // already handled for another player
                if (tryConvert(level, mob) && --budget <= 0) return;
            }
        }
    }

    private static void schedule(ServerLevel level, Mob mob) {
        MinecraftServer server = level.getServer();
        server.tell(new TickTask(server.getTickCount() + 2, () -> tryConvert(level, mob)));
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        for (int i = 0; i < POOLS.length; i++) POOLS[i] = null;
        ENGINEER_TYPES.clear();
        pmcType = null;
        commanderType = null;
    }

    /** Worlds created by the old build still have the team with the Russian prefix - refresh it once. */
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        Scoreboard sb = event.getServer().getScoreboard();
        configureTeam(sb, true, false);
        configureTeam(sb, false, false);
    }

    // ------------------------------------------------------------------ conversion

    /** @return true when the unit was replaced by a PMC. */
    static boolean tryConvert(ServerLevel level, Mob old) {
        if (old.isRemoved() || !old.isAlive() || old.level() != level) return false;
        Faction faction = unitFaction(old);
        if (faction == null) return false;
        if (old.getPersistentData().getBoolean(TAG_KEEP)) return false;
        if (AddonConfig.skipPassengers() && (old.isPassenger() || old.isVehicle())) return false;

        ServerPlayer owner = pickOwner(level, old, faction);
        if (owner == null) return false; // nobody of that faction nearby - try again on the next scan

        EntityType<?> type = null;
        boolean commander = false;
        if (AddonConfig.engineerToCommander() && isEngineer(old.getType())) {
            type = commanderType();
            commander = type != null;
        }
        if (type == null) type = pmcType();
        if (type == null) return false;

        Entity raw = type.create(level);
        if (!(raw instanceof Mob pmc)) return false;

        // make sure the player's PMC "faction" exists BEFORE the unit joins: NpcIdentity reads it on join
        FactionIdentityEnforcer.ensure(owner, faction);

        pmc.moveTo(old.getX(), old.getY(), old.getZ(), old.getYRot(), 0.0F);
        pmc.getPersistentData().putBoolean(TAG_ARMOR_ISSUED, true); // stop CA from issuing the PMC armour pool
        pmc.finalizeSpawn(level, level.getCurrentDifficultyAt(pmc.blockPosition()), MobSpawnType.TRIGGERED, null, null);
        if (!setOwner(pmc, owner.getUUID())) {
            pmc.discard();
            return false;
        }

        if (!commander) {
            clearWeapons(pmc);
            CombinedArms.equipFactionGun(pmc, faction);
            dress(level, pmc, faction);
        }

        old.discard();
        level.addFreshEntity(pmc);
        markTeam(level, pmc, faction);
        CombinedArms.issueName(pmc);
        return true;
    }

    /** Nearest player of that faction within scanRadius blocks (same dimension only). */
    @Nullable
    private static ServerPlayer pickOwner(ServerLevel level, Mob unit, Faction faction) {
        double r = AddonConfig.scanRadius();
        double maxSq = r * r;
        ServerPlayer best = null;
        double bestDist = maxSq;
        for (ServerPlayer p : level.players()) {
            if (FactionManager.get(p) != faction) continue;
            double d = p.distanceToSqr(unit);
            if (d <= bestDist) {
                best = p;
                bestDist = d;
            }
        }
        return best;
    }

    private static boolean setOwner(Mob pmc, UUID owner) {
        Optional<Method> cached = OWNER_SETTER_CACHE.computeIfAbsent(pmc.getClass(), c -> {
            for (String name : OWNER_SETTERS) {
                try {
                    return Optional.of(c.getMethod(name, UUID.class));
                } catch (ReflectiveOperationException ignored) {
                    // try the next name
                }
            }
            return Optional.empty();
        });
        if (cached.isEmpty()) return false;
        try {
            cached.get().invoke(pmc, owner);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ gear

    /** The PMC spawns with its own gun; remove it so the RU / US pool is the only source. */
    private static void clearWeapons(Mob pmc) {
        pmc.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        pmc.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        IItemHandler inv = pmc.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null);
        if (inv != null) {
            for (int i = 0; i < Math.min(2, inv.getSlots()); i++) inv.extractItem(i, 64, false);
        }
    }

    /** Armour pool of a faction, resolved to Items once a minute (reflection + registry parsing are not free). */
    private static Map<EquipmentSlot, List<Item>> armorPool(ServerLevel level, Faction faction) {
        long now = level.getGameTime();
        ArmorPool pool = POOLS[faction.ordinal()];
        if (pool == null || now < pool.stamp || now - pool.stamp > POOL_TTL_TICKS) {
            Map<EquipmentSlot, List<Item>> bySlot = new EnumMap<>(EquipmentSlot.class);
            for (String id : CombinedArms.armorList(level, faction)) {
                ResourceLocation key = ResourceLocation.tryParse(id);
                if (key == null) continue;
                Item item = ForgeRegistries.ITEMS.getValue(key);
                if (item instanceof ArmorItem armor) {
                    bySlot.computeIfAbsent(armor.getEquipmentSlot(), s -> new ArrayList<>()).add(item);
                }
            }
            pool = new ArmorPool(now, bySlot);
            POOLS[faction.ordinal()] = pool;
        }
        return pool.bySlot;
    }

    /** Same algorithm as CA's NpcArmor.issue: per slot one random piece of the faction list. */
    private static void dress(ServerLevel level, Mob pmc, Faction faction) {
        Map<EquipmentSlot, List<Item>> bySlot = armorPool(level, faction);
        if (bySlot.isEmpty()) return;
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
        PlayerTeam team = configureTeam(level.getScoreboard(), faction == Faction.RUSSIA, true);
        if (team != null) level.getScoreboard().addPlayerToTeam(unit.getStringUUID(), team);
    }

    /**
     * Creates / updates the team. The setters are only called when something changed: every call
     * makes the scoreboard broadcast a packet to all players.
     */
    @Nullable
    private static PlayerTeam configureTeam(Scoreboard sb, boolean ru, boolean create) {
        String name = ru ? TEAM_RU : TEAM_US;
        String display = ru ? "Russia" : "USA";
        String prefix = ru ? "[RU] " : "[US] ";
        ChatFormatting color = ru ? ChatFormatting.RED : ChatFormatting.BLUE;

        PlayerTeam team = sb.getPlayerTeam(name);
        if (team == null) {
            if (!create) return null;
            team = sb.addPlayerTeam(name);
        } else if (display.equals(team.getDisplayName().getString())
                && prefix.equals(team.getPlayerPrefix().getString())
                && team.getColor() == color
                && team.isAllowFriendlyFire()) {
            return team; // already up to date
        }
        team.setColor(color);
        team.setDisplayName(Component.literal(display));
        team.setPlayerPrefix(Component.literal(prefix).withStyle(color));
        team.setAllowFriendlyFire(true);
        return team;
    }

    private FactionUnitConverter() {}
}
