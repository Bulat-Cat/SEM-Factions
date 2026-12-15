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
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Turns EVERY ruunit / usunit (existing and freshly spawned) into a PMC unit owned by a player of that faction.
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
 *   - a red / blue coloured name with prefix in every chat message, incl. death messages.
 */
@Mod.EventBusSubscriber(modid = SemFractions.MODID)
public final class FactionUnitConverter {

    public static final String TEAM_RU = "semfr_ru";
    public static final String TEAM_US = "semfr_us";

    private static final String TAG_ARMOR_ISSUED = "sewv:armor_issued";   // NpcArmor.ISSUED
    private static final String TAG_KEEP = "semfr:keep";                  // set it by command to exclude a unit
    private static final String[] OWNER_SETTERS = {"setOwnerUUID", "setOwner", "setOwnerId"};

    @Nullable
    static Faction unitFaction(Entity e) {
        String path = SemUnits.path(e);
        if ("ruunit".equals(path)) return Faction.RUSSIA;
        if ("usunit".equals(path)) return Faction.USA;
        return null;
    }

    // ------------------------------------------------------------------ triggers

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !AddonConfig.enabled()) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!(event.getEntity() instanceof Mob mob) || unitFaction(mob) == null) return;
        schedule(level, mob);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side.isClient()) return;
        if (!(event.level instanceof ServerLevel level) || !AddonConfig.enabled()) return;
        if (level.getGameTime() % AddonConfig.scanInterval() != 0) return;
        if (level.getServer().getPlayerList().getPlayers().isEmpty()) return;
        List<Mob> found = new ArrayList<>();
        for (Entity e : level.getAllEntities()) {
            if (e instanceof Mob mob && unitFaction(mob) != null) found.add(mob);
        }
        for (Mob mob : found) tryConvert(level, mob);
    }

    private static void schedule(ServerLevel level, Mob mob) {
        MinecraftServer server = level.getServer();
        server.tell(new TickTask(server.getTickCount() + 2, () -> tryConvert(level, mob)));
    }

    // ------------------------------------------------------------------ conversion

    static void tryConvert(ServerLevel level, Mob old) {
        if (old.isRemoved() || !old.isAlive() || old.level() != level) return;
        Faction faction = unitFaction(old);
        if (faction == null) return;
        if (old.getPersistentData().getBoolean(TAG_KEEP)) return;
        if (AddonConfig.skipPassengers() && (old.isPassenger() || old.isVehicle())) return;

        ServerPlayer owner = pickOwner(level, old, faction);
        if (owner == null) return; // nobody of that faction online - try again on the next scan

        String path = EntityType.getKey(old.getType()).getPath();
        boolean engineer = path.contains("engineer") && !path.contains("combat");

        EntityType<?> type = null;
        boolean commander = false;
        if (engineer && AddonConfig.engineerToCommander()) {
            type = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation(CombinedArms.MODID, "pmc_commander")).orElse(null);
            commander = type != null;
        }
        if (type == null) {
            type = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation("simpleenemymod", "pmcunit")).orElse(null);
        }
        if (type == null) return;

        Entity raw = type.create(level);
        if (!(raw instanceof Mob pmc)) return;

        // make sure the player's PMC "faction" exists BEFORE the unit joins: NpcIdentity reads it on join
        FactionIdentityEnforcer.ensure(owner, faction);

        pmc.moveTo(old.getX(), old.getY(), old.getZ(), old.getYRot(), 0.0F);
        pmc.getPersistentData().putBoolean(TAG_ARMOR_ISSUED, true); // stop CA from issuing the PMC armour pool
        pmc.finalizeSpawn(level, level.getCurrentDifficultyAt(pmc.blockPosition()), MobSpawnType.TRIGGERED, null, null);
        if (!setOwner(pmc, owner.getUUID())) {
            pmc.discard();
            return;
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
            try {
                Method m = pmc.getClass().getMethod(name, UUID.class);
                m.invoke(pmc, owner);
                return true;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // try the next name
            }
        }
        return false;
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

    /** Same algorithm as CA's NpcArmor.issue: per slot one random piece of the faction list. */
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
