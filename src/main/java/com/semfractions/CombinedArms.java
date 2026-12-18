package com.semfractions;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Reflection bridge to "SBW: Combined Arms" (modid tacz_sewv).
 * Combined Arms is a REQUIRED runtime dependency (mods.toml), but it is not needed to compile this addon.
 * Everything here is written against the class / method names read from the CA sources (main branch).
 *
 * PERFORMANCE: the identity check runs for every player every 2 seconds and for every converted unit,
 * so all Class / Method lookups are done ONCE and cached (the old version called Class.forName +
 * getMethod 4-6 times per check).
 */
public final class CombinedArms {

    public static final String MODID = "tacz_sewv";
    private static final String P = "com.neoalive.tacz_sewv.";

    private static Boolean loadedCache;

    public static boolean loaded() {
        Boolean c = loadedCache;
        if (c == null) {
            c = ModList.get().isLoaded(MODID);
            loadedCache = c;
        }
        return c;
    }

    @Nullable
    static Class<?> cls(String name) {
        try {
            return Class.forName(P + name, false, CombinedArms.class.getClassLoader());
        } catch (Throwable t) {
            return null;
        }
    }

    @Nullable
    static Method method(Class<?> c, String name, int argc) {
        if (c == null) return null;
        for (Method m : c.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == argc) return m;
        }
        return null;
    }

    // ------------------------------------------------------------------ identity (the "PMC faction")

    /** All reflective handles of the identity API, resolved once. */
    private static final class Identity {
        final Method prefGet, prefSet;
        final Method recCompany, recPool, recLogo, recUrl;
        final Constructor<?> recCtor;
        final Method voiceGet, voiceSet;
        final Method nameGet, nameSet;
        @Nullable final Method refresh;

        Identity() throws ReflectiveOperationException {
            Class<?> pref = cls("crew.PmcIdentityPreference");
            Class<?> rec = cls("crew.PmcIdentityPreference$PmcIdentity");
            Class<?> voice = cls("crew.VoicePreference");
            Class<?> names = cls("crew.NamePreference");
            Class<?> npc = cls("crew.NpcIdentity");
            if (pref == null || rec == null || voice == null || names == null) {
                throw new ClassNotFoundException("Combined Arms crew.* identity classes not found");
            }
            prefGet = pref.getMethod("get", Player.class);
            prefSet = pref.getMethod("set", Player.class, rec);
            recCompany = rec.getMethod("companyName");
            recPool = rec.getMethod("logoPool");
            recLogo = rec.getMethod("logoId");
            recUrl = rec.getMethod("logoUrl");
            recCtor = rec.getConstructor(String.class, String.class, String.class, String.class);
            voiceGet = voice.getMethod("get", Player.class);
            voiceSet = voice.getMethod("set", Player.class, String.class);
            nameGet = names.getMethod("get", Player.class, String.class);
            nameSet = names.getMethod("set", Player.class, String.class);
            Method r = null;
            try {
                if (npc != null) r = npc.getMethod("refreshCompanyName", ServerPlayer.class);
            } catch (ReflectiveOperationException ignored) {
                // optional
            }
            refresh = r;
        }
    }

    private static Identity identity;
    private static boolean identityFailed;

    @Nullable
    private static Identity identity() {
        if (identity != null) return identity;
        if (identityFailed) return null;
        try {
            identity = new Identity();
        } catch (Throwable t) {
            identityFailed = true;
            SemFractions.LOGGER_WARN("Cannot bind to the Combined Arms identity API: " + t);
        }
        return identity;
    }

    /** crew.PmcIdentityPreference + crew.VoicePreference + crew.NamePreference, the same data the TDT tablet edits. */
    public static void setIdentity(ServerPlayer player, String company, String voice, String namePool) {
        Identity id = identity();
        if (id == null) return;
        try {
            Object cur = id.prefGet.invoke(null, player);
            Object neu = id.recCtor.newInstance(company,
                    id.recPool.invoke(cur), id.recLogo.invoke(cur), id.recUrl.invoke(cur));
            id.prefSet.invoke(null, player, neu);
            id.voiceSet.invoke(null, player, voice);
            id.nameSet.invoke(null, player, namePool);
        } catch (Throwable t) {
            SemFractions.LOGGER_WARN("Cannot set Combined Arms identity: " + t);
        }
    }

    public static boolean identityMatches(Player player, String company, String voice, String namePool) {
        Identity id = identity();
        if (id == null) return true; // unknown -> do not spam re-apply
        try {
            Object cur = id.prefGet.invoke(null, player);
            String c = (String) id.recCompany.invoke(cur);
            if (!company.equals(c)) return false;
            String v = (String) id.voiceGet.invoke(null, player);
            if (!voice.equals(v)) return false;
            String n = (String) id.nameGet.invoke(null, player, "");
            return namePool.equalsIgnoreCase(n);
        } catch (Throwable t) {
            return true;
        }
    }

    /** NpcIdentity.refreshCompanyName(ServerPlayer): rewrites nameplates of all owned PMCs. */
    public static void refreshNames(ServerPlayer player) {
        Identity id = identity();
        if (id == null || id.refresh == null) return;
        try {
            id.refresh.invoke(null, player);
        } catch (Throwable ignored) {
        }
    }

    private static Method issueMethod;
    private static boolean issueResolved;

    /** NpcIdentity.issue(PmcUnitEntity): rolls name + surname once (needs owner + preference). */
    public static void issueName(Mob pmc) {
        try {
            if (!issueResolved) {
                issueMethod = method(cls("crew.NpcIdentity"), "issue", 1);
                issueResolved = true;
            }
            Method m = issueMethod;
            if (m != null && m.getParameterTypes()[0].isInstance(pmc)) m.invoke(null, pmc);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ armour pool

    /**
     * Armour ids of the RU / US pool - exactly what Combined Arms gives a ruunit / usunit.
     * Reflection-heavy: the caller (FactionUnitConverter) caches the resolved result.
     */
    public static List<String> armorList(ServerLevel level, Faction faction) {
        String name = faction == Faction.RUSSIA ? "RU" : "US";
        List<String> out = new ArrayList<>();
        try {
            Class<?> wvc = cls("util.WorldVehicleClasses");
            Class<?> tf = cls("spawn.TankSpawner$TankFaction");
            Method get = method(wvc, "get", 1);
            Object inst = get.invoke(null, level);
            Method list = method(inst.getClass(), "listArmor", 1);
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object tankFaction = Enum.valueOf((Class) tf, name);
            for (Object o : (List<?>) list.invoke(inst, tankFaction)) out.add(String.valueOf(o));
            return out;
        } catch (Throwable ignored) {
            // fall through to the static config
        }
        try {
            Class<?> sc = cls("config.SewvConfig");
            Object value = sc.getField(faction == Faction.RUSSIA ? "RU_ARMOR" : "US_ARMOR").get(null);
            Object result = value.getClass().getMethod("get").invoke(value);
            for (Object o : (List<?>) result) out.add(String.valueOf(o));
        } catch (Throwable t) {
            SemFractions.LOGGER_WARN("Cannot read Combined Arms armour pool: " + t);
        }
        return out;
    }

    // ------------------------------------------------------------------ weapon pool (SEM)

    private static final Method[] GUN_METHODS = new Method[2];
    private static final boolean[] GUN_RESOLVED = new boolean[2];

    /** SEM's own RuWeaponEquipper / UsWeaponEquipper.equipRandomGun(unit, random). */
    public static boolean equipFactionGun(Mob unit, Faction faction) {
        int idx = faction == Faction.RUSSIA ? 0 : 1;
        try {
            if (!GUN_RESOLVED[idx]) {
                String cn = "net.nekoyuni.SimpleEnemyMod.entity.equipment." + (idx == 0 ? "RuWeaponEquipper" : "UsWeaponEquipper");
                Class<?> c = Class.forName(cn, false, CombinedArms.class.getClassLoader());
                for (Method m : c.getMethods()) {
                    if (m.getName().equals("equipRandomGun") && Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 2) {
                        GUN_METHODS[idx] = m;
                        break;
                    }
                }
                GUN_RESOLVED[idx] = true;
            }
            Method m = GUN_METHODS[idx];
            if (m != null) {
                m.invoke(null, unit, unit.getRandom());
                return true;
            }
        } catch (Throwable t) {
            GUN_RESOLVED[idx] = true; // do not retry (and spam) on every unit
            SemFractions.LOGGER_WARN("Cannot equip " + faction + " gun: " + t);
        }
        return false;
    }

    private CombinedArms() {}
}
