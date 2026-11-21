package com.temog.notminelegacy.buildingbridges.compat.meteors.rites;

import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2Marker;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2SitePlacer;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2Variant;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsCompatConfig;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsOmmReflection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Spawns the rite meteor. With Oh No, More Meteors! present the plain and ONMM variant rites go through its public
 * MeteorCommand.spawn (reflection, so BB never compiles against it): plain rites write its plain claim, variant
 * rites force the variant. Without it only the plain rite exists, and BB spawns the Oh My Meteors entity itself
 * and writes its own claim so no later roll converts it. The sky_stone rite (BB's AE2 meteor) is always spawned by
 * BB itself, with or without ONMM: the AE2 claim, roll and seed go in before the entity joins.
 *
 * <p>Every spawned meteor carries the rite provenance (MeteorRiteProvenance). BB-spawned meteors get it before
 * addFreshEntity; ONMM-spawned ones right after ONMM returns the entity. Reflection is lazy and cached; a failure is
 * logged once and reported as not ready (the rite then refuses before taking offerings). Server thread only.
 */
public final class MeteorRiteSpawner {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorRiteSpawner.class);

    /** The BB-owned rite variant: an AE2 sky stone meteor (claim buildingbridges:ae2). */
    public static final String SKY_STONE = "sky_stone";

    private static final ResourceLocation METEOR_TYPE = new ResourceLocation("ohmymeteors", "meteor_projectile");
    private static final String COMMAND_CLASS = "com.temog.notminelegacy.ohnomoremeteors.meteor.MeteorCommand";
    private static final String VARIANT_CLASS = "com.temog.notminelegacy.ohnomoremeteors.meteor.MeteorVariant";
    /** The claim written when Oh No, More Meteors! is absent. Same ForgeData key OMM and the rolls look at. */
    private static final String BB_CLAIM = "buildingbridges:ritual";

    private static boolean resolved;
    private static boolean resolveFailed;
    @Nullable private static Method spawnMethod;
    @Nullable private static Class<? extends Enum> variantClass;
    @Nullable private static Method isEnabledMethod;
    private static final Set<String> WAIT_LOGGED = ConcurrentHashMap.newKeySet();

    private MeteorRiteSpawner() {}

    public static boolean isKnownVariant(String v) {
        return "plain".equals(v) || "cindrite".equals(v) || "rimerite".equals(v) || "veyrite".equals(v)
                || SKY_STONE.equals(v);
    }

    /** True when everything this variant needs is reachable. Never throws. */
    public static boolean ready(String variant) {
        try {
            if (!ForgeRegistries.ENTITY_TYPES.containsKey(METEOR_TYPE)) return false;
            if (!MeteorsOmmReflection.auditSeam().isEmpty()) return false;
            // BB's own variant: the OMM seam above plus the AE2 site blocks, with or without ONMM.
            if (SKY_STONE.equals(variant)) return MeteorsAe2SitePlacer.paidSiteBlocksReady();
            if (!MeteorRitesGate.onmm()) return "plain".equals(variant);
            if (!resolveOnmm()) return false;
            return "plain".equals(variant) || variantConstant(variant) != null;
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] meteor rite readiness check failed", t);
            return false;
        }
    }

    /** True when the variant is switched on: BB's AE2 variant gates for sky_stone, the ONMM config otherwise. */
    public static boolean variantEnabled(String variant) {
        if (SKY_STONE.equals(variant)) return MeteorsAe2Variant.active();
        try {
            if (!resolveOnmm()) return false;
            Enum<?> v = variantConstant(variant);
            if (v == null || isEnabledMethod == null) return false;
            return Boolean.TRUE.equals(isEnabledMethod.invoke(v));
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] could not read the ONMM variant switch for '{}'", variant, t);
            return false;
        }
    }

    /**
     * The sky_stone preflight: null when a paid sky stone meteor can be delivered here, otherwise the lang key
     * suffix (after "buildingbridges.meteor_rites.") of the refusal. Covers everything that would make the impact
     * code fall back to a plain meteor for a natural one: AE2, the bridge and variant switches, the dimension list,
     * the AE2 site blocks and the Oh My Meteors structure settings.
     */
    @Nullable
    public static String skyStoneRefusal(ServerLevel level) {
        if (!ModList.get().isLoaded("ae2")) return "refuse.no_ae2";
        if (!ready(SKY_STONE)) {
            // ready() also fails when the AE2 site blocks are missing; tell those apart for the player.
            return ForgeRegistries.ENTITY_TYPES.containsKey(METEOR_TYPE) && MeteorsOmmReflection.auditSeam().isEmpty()
                    ? "refuse.site_blocks" : "refuse.seam";
        }
        if (!variantEnabled(SKY_STONE)) return "refuse.ae2_disabled";
        if (!MeteorsCompatConfig.ae2VariantAllowedDimensions().contains(level.dimension().location())) return "refuse.dimension";
        if (!MeteorsOmmReflection.ommMeteorStructureEnabled() || MeteorsOmmReflection.ommOnlyReplaceAir()
                || (!MeteorsOmmReflection.ommMeteorGriefing() && MeteorsCompatConfig.ae2VariantRequireMeteorGriefing())) {
            return "refuse.site_config";
        }
        return null;
    }

    /**
     * Spawns the meteor now over the given column top and returns it, or returns null when it cannot spawn right
     * now (the caller keeps the delivery and retries). Never loads a chunk, never throws. The caller has already
     * checked that the column is entity-ticking and allowed.
     */
    @Nullable
    static Entity spawn(ServerLevel level, double x, double y, double z, String variant, MeteorRiteProvenance prov) {
        try {
            int size = MeteorsCompatConfig.meteorRitesSize();
            int height = MeteorsCompatConfig.meteorRitesHeight();
            Entity m;
            if (SKY_STONE.equals(variant)) {
                m = spawnBbOmm(level, x, y, z, size, height, prov, true);
            } else if (MeteorRitesGate.onmm()) {
                m = spawnViaOnmm(level, x, y, z, variant, size, height);
                if (m != null) {
                    // ONMM added it already; the provenance only matters from the impact on.
                    prov.write(m);
                }
            } else if ("plain".equals(variant)) {
                m = spawnBbOmm(level, x, y, z, size, height, prov, false);
            } else {
                waitLog(variant + ":onmm", "variant '" + variant + "' needs Oh No, More Meteors!; the rite stays pending");
                m = null;
            }
            return m;
        } catch (Throwable t) {
            LOGGER.error("[BuildingBridges] meteor rite spawn failed; it stays pending and is retried", t);
            return null;
        }
    }

    @Nullable
    private static Entity spawnViaOnmm(ServerLevel level, double x, double y, double z, String variant,
                                       int size, int height) throws Exception {
        if (!resolveOnmm() || spawnMethod == null) {
            waitLog("onmm", "Oh No, More Meteors! spawn not reachable; rites stay pending");
            return null;
        }
        Vec3 target = new Vec3(x, y, z);
        Object result;
        if ("plain".equals(variant)) {
            // The Integer overload on purpose: the int overload has the same arity.
            result = spawnMethod.invoke(null, level, target, Integer.valueOf(size), height, null, true);
        } else {
            Enum<?> v = variantConstant(variant);
            if (v == null) {
                waitLog(variant + ":unknown", "unknown ONMM variant '" + variant + "'; the rite stays pending");
                return null;
            }
            // The variant may have been switched off while the rite was waiting. A paid rite never turns into a
            // different meteor, so it waits until the variant is back on.
            if (isEnabledMethod != null && !Boolean.TRUE.equals(isEnabledMethod.invoke(v))) {
                waitLog(variant + ":off", "variant '" + variant + "' is switched off in the ONMM config; the rite stays pending");
                return null;
            }
            result = spawnMethod.invoke(null, level, target, Integer.valueOf(size), height, v, false);
        }
        if (!(result instanceof Entity e)) {
            LOGGER.info("[BuildingBridges] meteor rite at {} {} {}: Oh No, More Meteors! returned no meteor; retrying",
                    (int) x, (int) y, (int) z);
            return null;
        }
        return e;
    }

    /**
     * BB spawns the Oh My Meteors entity itself. The claim (and for sky_stone the AE2 roll and seed) and the
     * provenance go in BEFORE the entity joins, so neither the ONMM roll nor the AE2 roll rewrites it. The size is
     * the base rite size; BB's join tuning applies the sky stone size multiplier once.
     */
    @Nullable
    private static Entity spawnBbOmm(ServerLevel level, double x, double y, double z, int size, int height,
                                     MeteorRiteProvenance prov, boolean skyStone) {
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(METEOR_TYPE);
        if (type == null || !ForgeRegistries.ENTITY_TYPES.containsKey(METEOR_TYPE)) {
            waitLog("type", "Oh My Meteors meteor type missing; rites stay pending");
            return null;
        }
        Entity m = type.create(level);
        if (m == null) {
            waitLog("create", "could not create the Oh My Meteors meteor; rites stay pending");
            return null;
        }
        double startY = Math.min(y + height, level.getMaxBuildHeight() - 2);
        m.moveTo(x, startY, z, 0.0F, 90.0F);
        m.setDeltaMovement(0.0, -1.0, 0.0);
        if (!MeteorsOmmReflection.setSize(m, size)) {
            m.discard();
            waitLog("size", "could not set the meteor size; rites stay pending");
            return null;
        }
        if (skyStone) {
            MeteorsAe2Marker.write(m, MeteorsAe2Marker.ROLL_AE2, level.getRandom().nextLong());
        } else {
            m.getPersistentData().putString("omm_variant", BB_CLAIM);
        }
        prov.write(m);
        if (!level.addFreshEntity(m)) {
            waitLog("add", "the level refused the meteor entity; rites stay pending");
            return null;
        }
        return m;
    }

    /** One INFO line per distinct waiting reason, then quiet. */
    private static void waitLog(String key, String text) {
        if (WAIT_LOGGED.add(key)) {
            LOGGER.info("[BuildingBridges] meteor rite: {}", text);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Nullable
    private static Enum<?> variantConstant(String variant) {
        if (variantClass == null || "plain".equals(variant) || SKY_STONE.equals(variant)) return null;
        try {
            return Enum.valueOf((Class) variantClass, variant.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static synchronized boolean resolveOnmm() {
        if (resolved) return true;
        if (resolveFailed) return false;
        try {
            Class<?> cmd = Class.forName(COMMAND_CLASS);
            Class<?> variantCls = Class.forName(VARIANT_CLASS);
            spawnMethod = cmd.getMethod("spawn", ServerLevel.class, Vec3.class, Integer.class, int.class,
                    variantCls, boolean.class);
            isEnabledMethod = variantCls.getMethod("isEnabled");
            variantClass = (Class<? extends Enum>) variantCls;
            resolved = true;
            return true;
        } catch (Throwable t) {
            resolveFailed = true;
            LOGGER.warn("[BuildingBridges] could not reach Oh No, More Meteors! meteor spawn; meteor rites that need it are refused", t);
            return false;
        }
    }
}
