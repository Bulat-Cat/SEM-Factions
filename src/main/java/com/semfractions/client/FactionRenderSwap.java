package com.semfractions.client;

import com.semfractions.AddonConfig;
import com.semfractions.FactionUnitConverter;
import com.semfractions.SemFractions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.Team;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Replaces the rendering of converted PMC units with the RU / US model.
 *
 * How: a converted PMC stands in the scoreboard team semfr_ru / semfr_us (synced to every client by vanilla).
 * For such a PMC we keep a client-only "puppet" ruunit / usunit (never added to the world), copy the pose,
 * rotations, walk / attack animation, equipment and SEM's synced data and let SEM's own RU / US renderer draw it.
 *
 * Known limits: the puppet is a plain RU / US entity, so a Combined Arms PMC Commander is NOT swapped
 * (its own skin is its uniform), and gun layers that read data not stored in the synced data / equipment slots
 * may show the gun in a default pose.
 *
 * PERFORMANCE: RenderLivingEvent.Pre is fired for EVERY living entity every frame, so the first check is
 * a plain reference comparison of the entity type (no registry / ResourceLocation work). Variant reflection
 * is resolved once per class, synced data is copied every 2nd tick, puppets of far-away units are dropped.
 */
@Mod.EventBusSubscriber(modid = SemFractions.MODID, value = Dist.CLIENT)
public final class FactionRenderSwap {

    private static final ResourceLocation PMC_ID = new ResourceLocation("simpleenemymod", "pmcunit");
    private static final ResourceLocation RU_ID = new ResourceLocation("simpleenemymod", "ruunit");
    private static final ResourceLocation US_ID = new ResourceLocation("simpleenemymod", "usunit");
    private static final double DROP_DISTANCE_SQ = 160.0D * 160.0D;

    private static final Map<Integer, Puppet> CACHE = new HashMap<>();
    private static final Map<Class<?>, Variant> VARIANTS = new HashMap<>();
    private static final Variant NO_VARIANT = new Variant(null, 1);

    private static EntityType<?> pmcType, ruType, usType;

    private static final class Puppet {
        final LivingEntity entity;
        final boolean ru;
        Puppet(LivingEntity entity, boolean ru) { this.entity = entity; this.ru = ru; }
    }

    private static final class Variant {
        final Method setter;
        final int count;
        Variant(Method setter, int count) { this.setter = setter; this.count = count; }
    }

    private static EntityType<?> pmcType() {
        if (pmcType == null) pmcType = BuiltInRegistries.ENTITY_TYPE.getOptional(PMC_ID).orElse(null);
        return pmcType;
    }

    private static EntityType<?> puppetType(boolean ru) {
        if (ru) {
            if (ruType == null) ruType = BuiltInRegistries.ENTITY_TYPE.getOptional(RU_ID).orElse(null);
            return ruType;
        }
        if (usType == null) usType = BuiltInRegistries.ENTITY_TYPE.getOptional(US_ID).orElse(null);
        return usType;
    }

    private static int factionOf(LivingEntity e) {
        Team team = e.getTeam();
        if (team == null) return 0;
        String n = team.getName();
        if (FactionUnitConverter.TEAM_RU.equals(n)) return 1;
        if (FactionUnitConverter.TEAM_US.equals(n)) return 2;
        return 0;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @SubscribeEvent
    public static void onPre(RenderLivingEvent.Pre event) {
        LivingEntity src = event.getEntity();
        EntityType<?> pmc = pmcType();
        if (pmc == null || src.getType() != pmc) return;      // cheapest possible rejection
        if (!AddonConfig.swapRender()) return;
        int f = factionOf(src);
        if (f == 0) return;

        Puppet p = CACHE.get(src.getId());
        if (p == null || p.ru != (f == 1)) {
            p = create(src, f == 1);
            if (p == null) return;
            CACHE.put(src.getId(), p);
            syncTick(src, p, true);
        }
        float pt = event.getPartialTick();
        syncFrame(src, p.entity, pt);

        try {
            var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer((Entity) p.entity);
            float yaw = Mth.lerp(pt, src.yRotO, src.getYRot());
            renderer.render(p.entity, yaw, pt, event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
            event.setCanceled(true);
        } catch (RuntimeException ex) {
            // never break the frame: fall back to the original PMC render
            CACHE.remove(src.getId());
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            CACHE.clear();
            return;
        }
        if (CACHE.isEmpty()) return;

        Player me = mc.player;
        Iterator<Map.Entry<Integer, Puppet>> it = CACHE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Puppet> en = it.next();
            Entity src = level.getEntity(en.getKey());
            if (!(src instanceof LivingEntity ls) || src.isRemoved()) {
                it.remove();
                continue;
            }
            if (me != null && ls.distanceToSqr(me) > DROP_DISTANCE_SQ) {
                it.remove(); // it will be rebuilt when the unit is rendered again
                continue;
            }
            try {
                syncTick(ls, en.getValue(), false);
            } catch (RuntimeException ex) {
                it.remove();
            }
        }
    }

    private static Puppet create(LivingEntity src, boolean ru) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return null;
        EntityType<?> type = puppetType(ru);
        if (type == null) return null;
        Entity e = type.create(level);
        if (!(e instanceof LivingEntity le)) return null;
        le.setSilent(true);
        return new Puppet(le, ru);
    }

    /** Once per client tick: things that must accumulate (walk animation); synced data every 2nd tick. */
    private static void syncTick(LivingEntity src, Puppet p, boolean force) {
        LivingEntity d = p.entity;
        d.setPos(src.getX(), src.getY(), src.getZ());
        d.tickCount = src.tickCount;

        // same formula as LivingEntity#calculateEntityAnimation
        float dx = (float) (src.getX() - src.xo);
        float dz = (float) (src.getZ() - src.zo);
        float speed = Math.min(Mth.sqrt(dx * dx + dz * dz) * 4.0F, 1.0F);
        d.walkAnimation.update(speed, 0.4F);

        if (!force && (src.tickCount & 1) != 0) return;

        // SEM's synced flags (aiming, role, ...). Each value on its own: ids owned by PMC-only fields have another type.
        List<SynchedEntityData.DataValue<?>> values = src.getEntityData().getNonDefaultValues();
        if (values != null) {
            for (SynchedEntityData.DataValue<?> v : values) {
                try {
                    d.getEntityData().assignValues(Collections.singletonList(v));
                } catch (RuntimeException ignored) {
                    // type mismatch - skip
                }
            }
        }
        fixVariant(src, p);
    }

    /** Every frame: interpolated state. */
    private static void syncFrame(LivingEntity src, LivingEntity d, float pt) {
        d.yBodyRot = src.yBodyRot;
        d.yBodyRotO = src.yBodyRotO;
        d.yHeadRot = src.yHeadRot;
        d.yHeadRotO = src.yHeadRotO;
        d.setYRot(src.getYRot());
        d.yRotO = src.yRotO;
        d.setXRot(src.getXRot());
        d.xRotO = src.xRotO;
        d.setPose(src.getPose());
        d.setShiftKeyDown(src.isShiftKeyDown());
        d.attackAnim = src.attackAnim;
        d.oAttackAnim = src.oAttackAnim;
        d.swinging = src.swinging;
        d.swingTime = src.swingTime;
        d.swingingArm = src.swingingArm;
        d.hurtTime = src.hurtTime;
        d.hurtDuration = src.hurtDuration;
        d.deathTime = src.deathTime;
        d.setHealth(Math.max(src.getHealth(), 0.0F));
        d.setCustomName(src.getCustomName());
        d.setCustomNameVisible(src.isCustomNameVisible());
        d.setInvisible(src.isInvisible());
        d.setGlowingTag(src.hasGlowingTag());
        if (d instanceof Mob dm && src instanceof Mob sm) dm.setAggressive(sm.isAggressive());
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            d.setItemSlot(slot, src.getItemBySlot(slot));
        }
    }

    /** setVariant / VARIANT_COUNT are looked up by reflection ONCE per puppet class. */
    private static Variant variantOf(Class<?> c) {
        return VARIANTS.computeIfAbsent(c, k -> {
            try {
                Method m = k.getMethod("setVariant", int.class);
                int count = 5;
                try {
                    Field f = k.getDeclaredField("VARIANT_COUNT");
                    f.setAccessible(true);
                    count = Math.max(1, f.getInt(null));
                } catch (ReflectiveOperationException ignored) {
                    // keep default
                }
                return new Variant(m, count);
            } catch (ReflectiveOperationException | RuntimeException e) {
                return NO_VARIANT;
            }
        });
    }

    /** The PMC and the RU / US entity use the same synced variant id but a different number of skins. */
    private static void fixVariant(LivingEntity src, Puppet p) {
        Variant v = variantOf(p.entity.getClass());
        if (v.setter == null) return;
        try {
            v.setter.invoke(p.entity, Math.floorMod(src.getUUID().hashCode(), v.count));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // no variants - fine
        }
    }

    private FactionRenderSwap() {}
}
