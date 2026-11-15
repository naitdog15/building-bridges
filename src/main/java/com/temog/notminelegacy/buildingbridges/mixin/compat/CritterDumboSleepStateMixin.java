package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.lang.reflect.Field;

/**
 * FX-33 sleep adapter for the CAC dumbo octopus (dormant by default: dumbo is in the server config
 * {@code [sleep] disabledMobs}). Drives the native {@code RESTING} flag ({@code dumbo_octopus_idle} and the
 * native seabed sink).
 *
 * <p>The native {@code aiStep} runs after the goal tick: it decrements {@code restTimer} and clears the
 * flag at {@code <= 0}, and clears it outside water (dev tree {@code DumboOctopusEntity.java:150-168}). So a
 * bare {@code setResting(true)} would be overwritten within the same tick. On ON this adapter therefore
 * writes {@code restTimer} to a hold value covering the longest allowed rest (24000 ticks, the
 * {@code max_rest_ticks} clamp) and on OFF writes {@code 0}, so the native logic ends the rest on its next
 * tick. A one-shot hold is used instead of a per-tick top-up so that no vanilla-named {@code aiStep} has to
 * be injected.
 *
 * <p>{@code restTimer} (a {@code public int} in the dev tree, line 58) is reached by reflection and is
 * SOFT-FAIL: if the field is missing in the deployed jar the top-up is skipped with a single WARN and the
 * visual may flicker off after the native timer runs out; nothing crashes. {@code setResting} and
 * {@code isResting} are shadowed (UNVERIFIED against jar 2.7.1; dev tree lines 213 and 217).
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; gated on crittersandcompanions by the
 * {@code Critter*} prefix in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.common.entity.DumboOctopusEntity", remap = false)
public abstract class CritterDumboSleepStateMixin extends WaterAnimal implements EcosystemSleepVisual {

    /** 0 = unresolved, 1 = resolved, 2 = unavailable. No static initialiser (not supported in mixins). */
    @Unique
    private static int bb$timerState;
    @Unique
    private static Field bb$timerField;

    protected CritterDumboSleepStateMixin(EntityType<? extends WaterAnimal> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    public abstract void setResting(boolean resting);

    @Shadow(remap = false)
    public abstract boolean isResting();

    @Override
    public void bb$setSleepVisual(boolean on) {
        this.setResting(on);
        this.bb$writeRestTimer(on ? 24000 : 0);
    }

    @Override
    public boolean bb$isSleepVisual() {
        return this.isResting();
    }

    @Unique
    private void bb$writeRestTimer(int value) {
        if (bb$timerState == 0) {
            try {
                Field f = this.getClass().getField("restTimer");
                if (f.getType() == int.class) {
                    bb$timerField = f;
                    bb$timerState = 1;
                } else {
                    bb$timerState = 2;
                }
            } catch (Throwable t) {
                bb$timerState = 2;
            }
            if (bb$timerState == 2) {
                LogUtils.getLogger().warn("[BuildingBridges] CAC DumboOctopusEntity.restTimer not found; "
                        + "the dumbo sleep visual may flicker (native rest timer cannot be held)");
            }
        }
        Field f = bb$timerField;
        if (bb$timerState != 1 || f == null) {
            return;
        }
        try {
            f.setInt(this, value);
        } catch (Throwable t) {
            bb$timerState = 2;
            LogUtils.getLogger().warn("[BuildingBridges] CAC DumboOctopusEntity.restTimer not writable; "
                    + "skipping the rest-timer hold");
        }
    }
}
