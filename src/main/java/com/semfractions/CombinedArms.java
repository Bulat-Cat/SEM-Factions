package com.semfractions;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Reflection bridge to "SBW: Combined Arms" (modid tacz_sewv).
 * Combined Arms is a REQUIRED runtime dependency (mods.toml), but it is not needed to compile this addon.
 * Everything here is written against the class / method names read from the CA sources (main branch).
 */
public final class CombinedArms {

    public static final String MODID = "tacz_sewv";
    private static final String P = "com.neoalive.tacz_sewv.";

    public static boolean loaded() {
        return ModList.get().isLoaded(MODID);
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

    /** crew.PmcIdentityPreference + crew.VoicePreference + crew.NamePreference, the same data the TDT tablet edits. */
    public static void setIdentity(ServerPlayer player, String company, String voice, String namePool) {
        try {
            Class<?> pref = cls("crew.PmcIdentityPreference");
            Class<?> rec = cls("crew.PmcIdentityPreference$PmcIdentity");
            Object cur = pref.getMethod("get", Player.class).invoke(null, player);
            String pool = (String) rec.getMethod("logoPool").invoke(cur);
            String logo = (String) rec.getMethod("logoId").invoke(cur);
            String url = (String) rec.getMethod("logoUrl").invoke(cur);
            Object neu = rec.getConstructor(String.class, String.class, String.class, String.class)
                    .newInstance(company, pool, logo, url);
            pref.getMethod("set", Player.class, rec).invoke(null, player, neu);

            cls("crew.VoicePreference").getMethod("set", Player.class, String.class).invoke(null, player, voice);
            cls("crew.NamePreference").getMethod("set", Player.class, String.class).invoke(null, player, namePool);
        } catch (Throwable t) {
            SemFractions.LOGGER_WARN("Cannot set Combined Arms identity: " + t);
        }
    }

    public static boolean identityMatches(Player player, String company, String voice, String namePool) {
        try {
            Class<?> pref = cls("crew.PmcIdentityPreference");
            Class<?> rec = cls("crew.PmcIdentityPreference$PmcIdentity");
            Object cur = pref.getMethod("get", Player.class).invoke(null, player);
            String c = (String) rec.getMethod("companyName").invoke(cur);
            String v = (String) cls("crew.VoicePreference").getMethod("get", Player.class).invoke(null, player);
            String n = (String) cls("crew.NamePreference").getMethod("get", Player.class, String.class).invoke(null, player, "");
            return company.equals(c) && voice.equals(v) && namePool.equalsIgnoreCase(n);
        } catch (Throwable t) {
            return true; // unknown -> do not spam re-apply
        }
    }

    /** NpcIdentity.refreshCompanyName(ServerPlayer): rewrites nameplates of all owned PMCs. */
    public static void refreshNames(ServerPlayer player) {
        try {
            cls("crew.NpcIdentity").getMethod("refreshCompanyName", ServerPlayer.class).invoke(null, player);
        } catch (Throwable ignored) {
        }
    }

    /** NpcIdentity.issue(PmcUnitEntity): rolls name + surname once (needs owner + preference). */
    public static void issueName(Mob pmc) {
        try {
            Method m = method(cls("crew.NpcIdentity"), "issue", 1);
            if (m != null && m.getParameterTypes()[0].isInstance(pmc)) m.invoke(null, pmc);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ armour pool

    /** Armour ids of the RU / US pool - exactly what Combined Arms gives a ruunit / usunit. */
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

    /** SEM's own RuWeaponEquipper / UsWeaponEquipper.equipRandomGun(unit, random). */
    public static boolean equipFactionGun(Mob unit, Faction faction) {
        String cn = "net.nekoyuni.SimpleEnemyMod.entity.equipment."
                + (faction == Faction.RUSSIA ? "RuWeaponEquipper" : "UsWeaponEquipper");
        try {
            Class<?> c = Class.forName(cn, false, CombinedArms.class.getClassLoader());
            for (Method m : c.getMethods()) {
                if (m.getName().equals("equipRandomGun") && Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 2) {
                    m.invoke(null, unit, unit.getRandom());
                    return true;
                }
            }
        } catch (Throwable t) {
            SemFractions.LOGGER_WARN("Cannot equip " + faction + " gun: " + t);
        }
        return false;
    }

    private CombinedArms() {}
}
