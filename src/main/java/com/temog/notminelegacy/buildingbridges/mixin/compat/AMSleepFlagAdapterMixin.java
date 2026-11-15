package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/**
 * Wave 2 sleep adapter shared by the AM mobs whose native behaviour needs no clearing while asleep:
 * {@code alexsmobs:sugar_glider}, {@code skunk}, {@code maned_wolf} and {@code warped_toad}. It only gives the generic
 * {@code EcosystemSleepGoal} a pose channel: a server-side, non-persisted flag (a mob saved mid-nap reloads awake). The
 * look comes from the synced BB asleep state on the client ({@code CacSleepClientCache}), so no new entity data.
 *
 * <p>Without it, {@code EcosystemSleepVisualSupport} would set the vanilla {@code setInSittingPose} on the tamable glider
 * and toad, which AM never reads (both keep their own SITTING data). Checked per mob (dev source = javap 1.22.9):
 * <ul>
 *   <li>sugar glider: no random sit; foraging is tamed-only; gliding needs the air (the goal only starts on the
 *       ground).</li>
 *   <li>skunk: spraying is a species-busy condition (attach site), nothing to clear.</li>
 *   <li>maned wolf: dancing and shaking are species-busy; AM's random ear twitch is a client bone value the pose
 *       overrides.</li>
 *   <li>warped toad: no random sit; the tongue attack needs a target (gated while asleep, and a target wakes it).</li>
 * </ul>
 * One flag-only body with several string targets (the code is identical for all four; one explicit constant in the
 * AM-only gate of {@code BuildingBridgesMixinPlugin}). No superclass needed: it touches no inherited member.
 * {@code @Pseudo}, {@code remap = false}. Gated on alexsmobs.
 */
@Pseudo
@Mixin(targets = {
        "com.github.alexthe666.alexsmobs.entity.EntitySugarGlider",
        "com.github.alexthe666.alexsmobs.entity.EntitySkunk",
        "com.github.alexthe666.alexsmobs.entity.EntityManedWolf",
        "com.github.alexthe666.alexsmobs.entity.EntityWarpedToad"
}, remap = false)
public abstract class AMSleepFlagAdapterMixin implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    @Override
    public void bb$setSleepVisual(boolean on) {
        this.bb$sleepVisual = on;
    }

    @Override
    public boolean bb$isSleepVisual() {
        return this.bb$sleepVisual;
    }
}
