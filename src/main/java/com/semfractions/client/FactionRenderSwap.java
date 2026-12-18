package com.semfractions.client;

import com.semfractions.AddonConfig;
import com.semfractions.FactionUnitConverter;
import com.semfractions.SemFractions;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.Team;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * SKIN-ONLY render swap (v2).
 *
 * The old version drew an invisible "puppet" ruunit / usunit and copied pose + animation into it, which broke
 * the animations. This version keeps the REAL PMC entity and the REAL PMC renderer (so every animation, gun
 * layer, armour layer and pose stays exactly as SEM / Combined Arms draw it) and only replaces TEXTURES:
 *
 *   1. The PMC is drawn once more by its own renderer, but with a wrapping MultiBufferSource.
 *   2. The wrapper looks at every RenderType the renderer asks for. If that RenderType samples one of the
 *      PMC textures (body skin, a Combined Arms PMC armour skin), it is swapped for the same RenderType
 *      type with the RU / US texture.
 *
 * Textures used (in this order):
 *   body  : Combined Arms CrewSkinRegistry (config/tacz_sewv/unit_skins, camo pools) for RU / US
 *           -> CA "ru_unit"/"us_unit" variant folder -> SEM's own textures/entity/ru_unit | us_unit
 *   armour: Combined Arms CrewSkinRegistry.textureFor(wearer, stack, RU|US) - the unique RU / US armour skin
 *           (only for pieces that actually have one; other pieces keep their normal texture).
 *
 * Only the plain simpleenemymod:pmcunit is swapped. A Combined Arms PMC Commander keeps its own uniform.
 * Everything is reflection based: no compile-time dependency on SEM or Combined Arms.
 */
@Mod.EventBusSubscriber(modid = SemFractions.MODID, value = Dist.CLIENT)
public final class FactionRenderSwap {

    private static final ResourceLocation PMC_ID = new ResourceLocation("simpleenemymod", "pmcunit");
    private static final String CA_PKG = "com.neoalive.tacz_sewv.";

    /** re-entrancy guard: the nested render fires RenderLivingEvent.Pre again. */
    private static boolean busy;

    private static final Map<Integer, Cached> CACHE = new HashMap<>();
    private static final Map<RenderType, String[]> PARSED = new IdentityHashMap<>();

    private record Cached(int stamp, int faction, Map<String, ResourceLocation> remap) {}

    // ------------------------------------------------------------------ event

    @SuppressWarnings({"rawtypes", "unchecked"})
    @SubscribeEvent
    public static void onPre(RenderLivingEvent.Pre event) {
        if (busy || !AddonConfig.swapRender()) return;
        LivingEntity e = event.getEntity();
        if (!PMC_ID.equals(EntityType.getKey(e.getType()))) return;
        int faction = factionOf(e);
        if (faction == 0) return;

        LivingEntityRenderer renderer = event.getRenderer();
        Map<String, ResourceLocation> remap = remapFor(e, renderer, faction);
        if (remap.isEmpty()) return;

        busy = true;
        try {
            float pt = event.getPartialTick();
            float yaw = Mth.lerp(pt, e.yRotO, e.getYRot());
            renderer.render(e, yaw, pt, event.getPoseStack(),
                    new RemapBuffer(event.getMultiBufferSource(), remap), event.getPackedLight());
            event.setCanceled(true); // only after a successful draw, otherwise the stock PMC render stays
        } catch (RuntimeException ex) {
            CACHE.remove(e.getId());
        } finally {
            busy = false;
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CACHE.clear();
        PARSED.clear();
    }

    private static int factionOf(LivingEntity e) {
        Team team = e.getTeam();
        if (team == null) return 0;
        String n = team.getName();
        if (FactionUnitConverter.TEAM_RU.equals(n)) return 1;
        if (FactionUnitConverter.TEAM_US.equals(n)) return 2;
        return 0;
    }

    // ------------------------------------------------------------------ texture table

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Map<String, ResourceLocation> remapFor(LivingEntity e, LivingEntityRenderer renderer, int faction) {
        int stamp = e.tickCount / 10;
        Cached c = CACHE.get(e.getId());
        if (c != null && c.stamp == stamp && c.faction == faction) return c.remap;
        if (CACHE.size() > 512) CACHE.clear();

        boolean ru = faction == 1;
        String target = ru ? "RU" : "US";
        Map<String, ResourceLocation> map = new HashMap<>();

        // ---- body
        ResourceLocation body = bodyTexture(e, target, ru ? "ru_unit" : "us_unit");
        if (body != null) {
            try {
                ResourceLocation current = renderer.getTextureLocation(e);
                if (current != null) map.put(current.toString(), body);
            } catch (RuntimeException ignored) { }
            for (ResourceLocation r : semTextures("pmc_unit")) map.put(r.toString(), body);
            for (ResourceLocation r : Ca.variants("pmc_unit")) map.put(r.toString(), body);
        }

        // ---- armour (only pieces that have a faction-specific skin in Combined Arms)
        if (Ca.ready()) {
            for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                ItemStack stack = e.getItemBySlot(slot);
                if (stack.isEmpty()) continue;
                ResourceLocation from = Ca.armor(e, stack, "PMC");
                ResourceLocation to = Ca.armor(e, stack, target);
                if (from != null && to != null && !from.equals(to)) {
                    map.put(from.toString(), to);
                    ResourceLocation fromRes = Ca.asResource(from), toRes = Ca.asResource(to);
                    if (fromRes != null && toRes != null) map.put(fromRes.toString(), toRes);
                }
            }
        }

        CACHE.put(e.getId(), new Cached(stamp, faction, map));
        return map;
    }

    private static ResourceLocation bodyTexture(LivingEntity e, String target, String folder) {
        int variant = variantOf(e);
        if (Ca.ready()) {
            ResourceLocation t = Ca.body(e, target);
            if (t != null) return t;
            ResourceLocation[] v = Ca.variants(folder);
            if (v.length > 0) return v[Math.floorMod(variant, v.length)];
        }
        ResourceLocation[] sem = semTextures(folder);
        return sem.length == 0 ? null : sem[Math.floorMod(variant, sem.length)];
    }

    private static int variantOf(LivingEntity e) {
        try {
            Object v = e.getClass().getMethod("getVariant").invoke(e);
            return v instanceof Number n ? n.intValue() : 0;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return Math.floorMod(e.getUUID().hashCode(), 5);
        }
    }

    // SEM builds its skin arrays exactly like this (sorted by path), so indexes match.
    private static ResourceManager semManager;
    private static final Map<String, ResourceLocation[]> SEM = new HashMap<>();

    private static ResourceLocation[] semTextures(String folder) {
        ResourceManager rm = Minecraft.getInstance().getResourceManager();
        if (rm != semManager) {
            SEM.clear();
            semManager = rm;
        }
        return SEM.computeIfAbsent(folder, f -> {
            List<ResourceLocation> found = new ArrayList<>(
                    rm.listResources("textures/entity/" + f, p -> p.getPath().endsWith(".png")).keySet());
            found.sort(Comparator.comparing(ResourceLocation::getPath));
            return found.toArray(new ResourceLocation[0]);
        });
    }

    // ------------------------------------------------------------------ buffer wrapper

    private static final class RemapBuffer implements MultiBufferSource {
        private final MultiBufferSource delegate;
        private final Map<String, ResourceLocation> remap;

        RemapBuffer(MultiBufferSource delegate, Map<String, ResourceLocation> remap) {
            this.delegate = delegate;
            this.remap = remap;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return delegate.getBuffer(remapType(type, remap));
        }
    }

    private static RenderType remapType(RenderType type, Map<String, ResourceLocation> remap) {
        String[] p = PARSED.computeIfAbsent(type, t -> {
            String s = t.toString(); // "RenderType[name:CompositeState[...texture...]]"
            int colon = s.indexOf(':');
            String name = s.startsWith("RenderType[") && colon > 11 ? s.substring(11, colon) : "";
            return new String[]{name, s};
        });
        if (p[0].isEmpty()) return type;
        for (Map.Entry<String, ResourceLocation> en : remap.entrySet()) {
            if (p[1].contains(en.getKey())) {
                RenderType n = make(p[0], en.getValue());
                if (n != null) return n;
            }
        }
        return type;
    }

    private static RenderType make(String name, ResourceLocation tex) {
        return switch (name) {
            case "entity_solid" -> RenderType.entitySolid(tex);
            case "entity_cutout" -> RenderType.entityCutout(tex);
            case "entity_cutout_no_cull" -> RenderType.entityCutoutNoCull(tex);
            case "entity_cutout_no_cull_z_offset" -> RenderType.entityCutoutNoCullZOffset(tex);
            case "item_entity_translucent_cull" -> RenderType.itemEntityTranslucentCull(tex);
            case "entity_translucent_cull" -> RenderType.entityTranslucentCull(tex);
            case "entity_translucent" -> RenderType.entityTranslucent(tex);
            case "entity_smooth_cutout" -> RenderType.entitySmoothCutout(tex);
            case "armor_cutout_no_cull" -> RenderType.armorCutoutNoCull(tex);
            case "entity_no_outline" -> RenderType.entityNoOutline(tex);
            case "entity_decal" -> RenderType.entityDecal(tex);
            case "eyes" -> RenderType.eyes(tex);
            case "outline" -> RenderType.outline(tex);
            default -> null;
        };
    }

    // ------------------------------------------------------------------ Combined Arms bridge (client skin registry)

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static final class Ca {
        private static boolean tried, ok;
        private static Class<?> factionCls;
        private static final Map<String, Object> FACTIONS = new HashMap<>();
        private static Method textureFor, get, resolveSetN, snapshot, asResource;

        static boolean ready() {
            if (!tried) {
                tried = true;
                try {
                    Class<?> reg = Class.forName(CA_PKG + "client.skin.CrewSkinRegistry");
                    factionCls = Class.forName(CA_PKG + "crew.CrewFacts$Faction");
                    for (String n : new String[]{"RU", "US", "PMC"}) FACTIONS.put(n, Enum.valueOf((Class) factionCls, n));
                    textureFor = reg.getMethod("textureFor", LivingEntity.class, ItemStack.class, factionCls);
                    get = reg.getMethod("get", String.class, factionCls, int.class, int.class);
                    resolveSetN = reg.getMethod("resolveSetN", LivingEntity.class, factionCls);
                    snapshot = reg.getMethod("variantSkinsSnapshot");
                    try { asResource = reg.getMethod("asResource", ResourceLocation.class); } catch (NoSuchMethodException ignored) { }
                    ok = true;
                } catch (Throwable t) {
                    SemFractions.LOGGER_WARN("Combined Arms skin registry not available, using SEM textures only: " + t);
                }
            }
            return ok;
        }

        static ResourceLocation body(LivingEntity e, String faction) {
            try {
                Object f = FACTIONS.get(faction);
                int camo = (Integer) resolveSetN.invoke(null, e, f);
                return (ResourceLocation) get.invoke(null, "infantry", f, camo, e.getUUID().hashCode());
            } catch (ReflectiveOperationException | RuntimeException ex) {
                return null;
            }
        }

        static ResourceLocation armor(LivingEntity e, ItemStack stack, String faction) {
            try {
                return (ResourceLocation) textureFor.invoke(null, e, stack, FACTIONS.get(faction));
            } catch (ReflectiveOperationException | RuntimeException ex) {
                return null;
            }
        }

        static ResourceLocation asResource(ResourceLocation id) {
            if (asResource == null) return null;
            try {
                return (ResourceLocation) asResource.invoke(null, id);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                return null;
            }
        }

        static ResourceLocation[] variants(String folder) {
            if (!ready()) return new ResourceLocation[0];
            try {
                Map<String, ResourceLocation[]> m = (Map<String, ResourceLocation[]>) snapshot.invoke(null);
                ResourceLocation[] v = m.get(folder);
                return v == null ? new ResourceLocation[0] : v;
            } catch (ReflectiveOperationException | RuntimeException ex) {
                return new ResourceLocation[0];
            }
        }
    }

    private FactionRenderSwap() {}
}
