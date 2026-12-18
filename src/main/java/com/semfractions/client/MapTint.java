package com.semfractions.client;

import com.semfractions.AddonConfig;
import com.semfractions.CombinedArms;
import com.semfractions.Faction;
import com.semfractions.FactionClientState;
import com.semfractions.SemFractions;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Combined Arms map colours in GLOBAL mode.
 *
 * Combined Arms colours a map symbol by marker.faction() (RU red / US blue / PMC green) unless the marker carries
 * a non-zero {@code tintRgb} (that field exists for OpenPAC party colours: "else 0xRRGGBB, 0 = client config
 * colour"). A player's converted units are PMC units, so they would be green.
 *
 * Every frame (render tick, before any map screen draws) we look at CA's client marker store
 * ({@code client.MapMarkers}). When the list was replaced by a new server packet we rebuild it once: every OWN marker
 * of faction PMC gets {@code tintRgb} = the CA config colour of the player's faction (RU red / US blue).
 * The by-vehicle / by-driver lookup maps of the store are refilled with the same new marker objects, so
 * selection, drag orders and hover keep working. Server logic and CA files are not touched.
 *
 * The local faction comes from network.FactionSync.
 */
@Mod.EventBusSubscriber(modid = SemFractions.MODID, value = Dist.CLIENT)
public final class MapTint {

    private static final String CA_PKG = "com.neoalive.tacz_sewv.";

    private static boolean failed, inited;
    private static Field fMarkers, fByVehicle, fByDriver;
    private static Constructor<?> ctor;
    private static RecordComponent[] comps;
    private static int iTint = -1, iFaction = -1, iAlleg = -1, iDriver = -1, iVehicle = -1;
    private static Method configArgb;
    private static Class<?> factionCls;

    private static Object lastOutput;
    private static int lastColor;

    @SubscribeEvent
    public static void onRender(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || failed) return;
        if (!AddonConfig.tintMap() || !CombinedArms.loaded()) return;
        Faction f = FactionClientState.faction();
        if (f != Faction.RUSSIA && f != Faction.USA) return;
        try {
            process(f);
        } catch (Throwable t) {
            failed = true;
            SemFractions.LOGGER_WARN("Map tint disabled (Combined Arms map API changed?): " + t);
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        FactionClientState.clear();
        lastOutput = null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void process(Faction f) throws Exception {
        init();
        int color = colorOf(f);
        List<Object> cur = (List<Object>) fMarkers.get(null);
        if (cur == null || (cur == lastOutput && color == lastColor)) return;

        List<Object> out = new ArrayList<>(cur.size());
        for (Object m : cur) out.add(retint(m, color));
        List<Object> done = List.copyOf(out);
        fMarkers.set(null, done);

        Map<Integer, Object> byVehicle = (Map<Integer, Object>) fByVehicle.get(null);
        Map<Integer, Object> byDriver = (Map<Integer, Object>) fByDriver.get(null);
        byVehicle.clear();
        byDriver.clear();
        for (Object m : done) {
            byVehicle.put(((Number) comps[iVehicle].getAccessor().invoke(m)).intValue(), m);
            int driver = ((Number) comps[iDriver].getAccessor().invoke(m)).intValue();
            if (driver != 0) byDriver.put(driver, m);
        }
        lastOutput = done;
        lastColor = color;
    }

    private static Object retint(Object m, int color) throws Exception {
        String faction = String.valueOf(comps[iFaction].getAccessor().invoke(m));
        String alleg = String.valueOf(comps[iAlleg].getAccessor().invoke(m));
        if (!"PMC".equals(faction) || !"OWN".equals(alleg)) return m;
        if (((Number) comps[iTint].getAccessor().invoke(m)).intValue() == color) return m;
        Object[] args = new Object[comps.length];
        for (int i = 0; i < comps.length; i++) {
            args[i] = i == iTint ? (Object) color : comps[i].getAccessor().invoke(m);
        }
        return ctor.newInstance(args);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int colorOf(Faction f) {
        boolean ru = f == Faction.RUSSIA;
        int fallback = ru ? 0xFF5555 : 0x5555FF;
        try {
            Object key = Enum.valueOf((Class) factionCls, ru ? "RU" : "US");
            int argb = (Integer) configArgb.invoke(null, key);
            int rgb = argb & 0xFFFFFF;
            return rgb == 0 ? fallback : rgb; // 0 would mean "no tint" on the wire
        } catch (ReflectiveOperationException | RuntimeException e) {
            return fallback;
        }
    }

    private static void init() throws Exception {
        if (inited) return;
        Class<?> store = Class.forName(CA_PKG + "client.MapMarkers");
        Class<?> marker = Class.forName(CA_PKG + "map.VehicleMarker");
        factionCls = Class.forName(CA_PKG + "crew.CrewFacts$Faction");
        configArgb = Class.forName(CA_PKG + "map.FactionColors").getMethod("configArgb", factionCls);

        fMarkers = store.getDeclaredField("markers");
        fByVehicle = store.getDeclaredField("BY_VEHICLE_ID");
        fByDriver = store.getDeclaredField("BY_DRIVER_ID");
        fMarkers.setAccessible(true);
        fByVehicle.setAccessible(true);
        fByDriver.setAccessible(true);

        comps = marker.getRecordComponents();
        Class<?>[] types = new Class<?>[comps.length];
        for (int i = 0; i < comps.length; i++) {
            types[i] = comps[i].getType();
            switch (comps[i].getName()) {
                case "tintRgb" -> iTint = i;
                case "faction" -> iFaction = i;
                case "allegiance" -> iAlleg = i;
                case "driverId" -> iDriver = i;
                case "vehicleId" -> iVehicle = i;
                default -> { }
            }
        }
        if (iTint < 0 || iFaction < 0 || iAlleg < 0 || iDriver < 0 || iVehicle < 0) {
            throw new IllegalStateException("unexpected VehicleMarker layout");
        }
        ctor = marker.getDeclaredConstructor(types);
        ctor.setAccessible(true);
        inited = true;
    }

    private MapTint() {}
}
