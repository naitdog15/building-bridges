package com.temog.notminelegacy.buildingbridges.compat.meteors;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Size and fall speed of the Sky Stone (AE2) meteor, from ONE join handler that covers every way a claimed
 * meteor can join a level: a fresh natural roll (MeteorsAe2Variant), a rite meteor that was claimed before it
 * was added, and a meteor loaded back from disk.
 *
 * <ul>
 *   <li>Size is scaled once, guarded by a flag in the "buildingbridges" persistent tag, and never on a reload.</li>
 *   <li>Acceleration is assigned on EVERY join, because Oh My Meteors does not save it (a reloaded meteor is back
 *       at 0.1). The value is always base x speed roll x multiplier, so repeated joins never compound.
 *       Base = the value the meteor had the first time we saw it, stored under "ae2BaseAccel" (or the value
 *       Oh No, More Meteors! already stored as "ohnomoremeteors:base_accel", which is the same number).
 *       Speed roll = Oh No, More Meteors!' "ohnomoremeteors:speed_roll" when present, else 1.0.</li>
 * </ul>
 *
 * Runs at LOWEST priority, after the roll (LOW) and after the claim writers. Oh No, More Meteors! skips its own
 * plain-speed fallback for a claim registered as a foreign look, so this handler owns the speed outright.
 * Works with or without Oh No, More Meteors!. Fails open: any problem leaves the meteor as it is.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MeteorsAe2Tuning {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsAe2Tuning.class);

    /** Our own once-only size flag, under the "buildingbridges" sub-compound. */
    public static final String KEY_SIZE_SCALED = "ae2SizeScaled";
    /** The meteor's untuned acceleration, stored the first time we see it. */
    public static final String KEY_BASE_ACCEL = "ae2BaseAccel";

    /** Keys written by Oh No, More Meteors! at the root of the persistent data (literals, never an import). */
    private static final String ONMM_SPEED_ROLL_KEY = "ohnomoremeteors:speed_roll";
    private static final String ONMM_BASE_ACCEL_KEY = "ohnomoremeteors:base_accel";

    /** Oh My Meteors' normal acceleration power. */
    private static final double DEFAULT_ACCEL = 0.1D;

    private static boolean warned;

    private MeteorsAe2Tuning() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onJoin(EntityJoinLevelEvent event) {
        try {
            if (event.getLevel().isClientSide()) {
                return;
            }
            Entity entity = event.getEntity();
            if (!MeteorsAe2Marker.isOmmMeteor(entity) || !MeteorsAe2Marker.isVariant(entity)) {
                return;
            }
            if (!MeteorsAe2Variant.active()) {
                return;
            }
            applySize(entity);
            applySpeed(entity);
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                LOGGER.warn("[BuildingBridges] Sky Stone meteor tuning failed; the meteor keeps its Oh My Meteors size and speed", t);
            }
        }
    }

    /** Scales the size once. The flag is set first so a failing setSize can never be retried into a double scale. */
    private static void applySize(Entity entity) {
        CompoundTag bb = bbTag(entity);
        if (bb.getBoolean(KEY_SIZE_SCALED)) {
            return;
        }
        bb.putBoolean(KEY_SIZE_SCALED, true);
        int size = MeteorsOmmReflection.getSize(entity);
        if (size < 1) {
            return;
        }
        int scaled = Mth.clamp((int) Math.round(size * MeteorsCompatConfig.ae2VariantSizeMult()), 1, 50);
        if (scaled != size) {
            MeteorsOmmReflection.setSize(entity, scaled);
        }
    }

    /** Assigns base x ONMM speed roll x ae2VariantSpeedMult on every join. Clamped 0.01 to 0.5, like Oh No, More Meteors!. */
    private static void applySpeed(Entity entity) {
        CompoundTag root = entity.getPersistentData();
        CompoundTag bb = bbTag(entity);
        double base;
        if (bb.contains(KEY_BASE_ACCEL)) {
            base = bb.getDouble(KEY_BASE_ACCEL);
        } else {
            if (root.contains(ONMM_BASE_ACCEL_KEY)) {
                base = root.getDouble(ONMM_BASE_ACCEL_KEY);
            } else {
                base = MeteorsOmmReflection.getAcceleration(entity);
            }
            if (!(base > 0.0D) || base > 1.0D) {
                base = DEFAULT_ACCEL;
            }
            bb.putDouble(KEY_BASE_ACCEL, base);
        }
        double roll = 1.0D;
        if (root.contains(ONMM_SPEED_ROLL_KEY)) {
            double stored = root.getDouble(ONMM_SPEED_ROLL_KEY);
            if (stored > 0.0D && stored < 10.0D) {
                roll = stored;
            }
        }
        double value = Mth.clamp(base * roll * MeteorsCompatConfig.ae2VariantSpeedMult(), 0.01D, 0.5D);
        MeteorsOmmReflection.setAcceleration(entity, value);
    }

    /** The "buildingbridges" sub-compound, created when missing (a claimed variant always has one, but stay safe). */
    private static CompoundTag bbTag(Entity entity) {
        CompoundTag root = entity.getPersistentData();
        if (root.contains(MeteorsAe2Marker.TAG_ROOT, 10)) {
            return root.getCompound(MeteorsAe2Marker.TAG_ROOT);
        }
        CompoundTag bb = new CompoundTag();
        root.put(MeteorsAe2Marker.TAG_ROOT, bb);
        return bb;
    }
}
