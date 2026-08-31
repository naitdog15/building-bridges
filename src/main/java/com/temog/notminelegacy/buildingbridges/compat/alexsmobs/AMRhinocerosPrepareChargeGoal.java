package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.EnumSet;

/**
 * Phase 1 of the rhino charge — the wind-up, ported from Naturalist's
 * {@code RhinoPrepareChargeGoal} onto AM's {@link EntityRhinoceros}.
 *
 * <h3>Cooldown-as-windup model</h3>
 * There is no separate prepare counter and no "charge-ready" latch. The single
 * {@code chargeCooldown} timer (see {@link IRhinocerosBridge#WINDUP_TICKS}) IS the
 * wind-up:
 * <ul>
 *   <li>While there is no chargeable target, {@link #canUse()} keeps the timer topped
 *       up to {@code WINDUP_TICKS} so the next target always gets a full tell.</li>
 *   <li>While a valid target is at range, this goal runs and decrements the timer one
 *       tick per tick, facing the target (foot-scrape) but not moving.</li>
 *   <li>When the timer hits 0 this goal stops (via {@link #canContinueToUse()}) and
 *       {@link AMRhinocerosChargeGoal} takes over the same tick.</li>
 * </ul>
 *
 * <h3>Distance gate</h3>
 * The wind-up only <em>starts</em> when the target is beyond {@link IRhinocerosBridge#MELEE_RANGE}
 * (3 blocks). Inside that radius there is no runway for a charge, so this goal stands down and
 * AM's native tick-based slash owns the point-blank window. Unlike before, if the target
 * <em>closes</em> into melee range mid-tell the wind-up is now <em>aborted</em> (see
 * {@link #canContinueToUse()}) — a rhino shouldn't launch a charge at something already on top
 * of it; it just slashes. (An approaching-but-still-distant target does not cancel the tell.)
 *
 * <h3>Priority / flags</h3>
 * Registered at goalSelector priority 2 with MOVE+LOOK — DELIBERATELY BELOW AM's native
 * MeleeAttackGoal (priority 1), so melee owns close-quarters combat and this wind-up only
 * runs when the target is beyond AM's melee reach (where melee is dormant). When a target
 * closes into melee reach mid-tell, AM's melee preempts this goal (1 &lt; 2) and takes over —
 * that preemption is what keeps close-range pathing/attacks working. FloatGoal (priority 0)
 * uses JUMP only → no conflict. See {@code AMRhinocerosBridgeMixin.bb$addChargeGoals}.
 *
 * <h3>Foot-stomp tell</h3>
 * The wind-up reproduces Naturalist's foot-stamp ({@code animation.sf_nba.rhino.foot}): the
 * client-side {@code ModelRhinocerosPrepareChargeMixin} lowers the head and lifts/stamps the
 * front-right leg, and this goal emits the scrape sound + a ground-dust burst on the SAME beat —
 * {@link #playStomp()} fires at phase 0 of every {@link IRhinocerosBridge#PREPARE_STOMP_CYCLE}
 * (age-locked to the entity tick, so sound and stamp coincide). AM's rhino is Citadel-animated
 * with no stamp clip of its own, hence the hand-posed leg instead of a played animation.
 */
public class AMRhinocerosPrepareChargeGoal extends Goal {

    private final EntityRhinoceros rhino;
    private final IRhinocerosBridge bridge;

    public AMRhinocerosPrepareChargeGoal(EntityRhinoceros rhino) {
        this.rhino = rhino;
        this.bridge = (IRhinocerosBridge) rhino;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    // Naturalist's own dedicated foot-scrape/stomp sound (the wind-up tell).
    //
    // ⚠ This MUST be the REGISTRY id, not the sounds.json location. Naturalist registers it as
    // `NaturalistSoundEvents.RHINO_SCRAPE = registerSoundEvent("rhino_scrape", ... location
    // "entity.rhino.scrape")` — i.e. the SoundEvent is registered under `naturalist:rhino_scrape`
    // (the DeferredRegister key), while `entity.rhino.scrape` is only its INTERNAL sounds.json
    // location (used when the sound is actually played). `ForgeRegistries.SOUND_EVENTS.getValue`
    // keys off the registry id, so it must be looked up as `naturalist:rhino_scrape`. The old
    // `naturalist:entity.rhino.scrape` resolved to null → the wind-up was silent (verified against
    // Naturalist's source: core/registry/NaturalistSoundEvents.java + forge platform helper).
    // Falls through silently (no sound) if Naturalist isn't loaded.
    private static final ResourceLocation SCRAPE_SOUND_RL =
        new ResourceLocation("naturalist", "rhino_scrape");


    @Override
    public boolean canUse() {
        // Never wind up mid-charge or while stunned (leave the timer untouched then).
        if (bridge.buildingbridges$isCharging() || bridge.buildingbridges$isStunned()) return false;

        LivingEntity target = rhino.getTarget();
        if (target != null && target.isAlive()
                && !(target instanceof Player p && bridge.buildingbridges$isTrustedPlayer(p))
                && isWithinYRange(target)
                && rhino.distanceTo(target) > IRhinocerosBridge.MELEE_RANGE) {
            // Valid, chargeable target beyond melee range → wind up while the timer still has ticks.
            return bridge.buildingbridges$getChargeCooldown() > 0;
        }

        // No chargeable target (none / trusted / point-blank / out of Y-range): keep the
        // wind-up timer fully charged so the NEXT valid target gets a complete tell.
        bridge.buildingbridges$setChargeCooldown(IRhinocerosBridge.WINDUP_TICKS);
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = rhino.getTarget();
        if (target == null || !target.isAlive()) return false;
        // Abort the wind-up if the target becomes trusted (e.g. a player feeds the rhino mid-tell).
        if (target instanceof Player p && bridge.buildingbridges$isTrustedPlayer(p)) return false;
        // Abort the wind-up if the target has closed into melee range — a point-blank target gets
        // AM's native slash, not a charge. (Intentional change from the old behaviour, which kept
        // winding regardless of distance: rhinos should only charge things that are still at range.)
        if (rhino.distanceTo(target) <= IRhinocerosBridge.MELEE_RANGE) return false;
        return !bridge.buildingbridges$isCharging()
            && !bridge.buildingbridges$isStunned()
            && bridge.buildingbridges$getChargeCooldown() > 0;
    }

    @Override
    public void start() {
        bridge.buildingbridges$setPreparing(true);
        rhino.getNavigation().stop();
        // No stomp forced here — the sound is emitted on the shared stamp beat in tick() so it
        // stays aligned with the client-side foot-stamp pose (ModelRhinocerosPrepareChargeMixin),
        // which is age-locked to the same PREPARE_STOMP_CYCLE.
    }

    @Override
    public void tick() {
        LivingEntity target = rhino.getTarget();
        if (target != null) {
            rhino.getLookControl().setLookAt(target, 30.0F, 30.0F);
        }
        // Emit the scrape + dust exactly when the (client) front foot slams down: phase 0 of the
        // stamp cycle, age-locked to the entity tick so server sound and client pose share a beat.
        // See ModelRhinocerosPrepareChargeMixin, which reads the same cycle from ageInTicks.
        if (rhino.tickCount % IRhinocerosBridge.PREPARE_STOMP_CYCLE == 0) {
            playStomp();
        }
        // Wind the timer down. When it reaches 0, canContinueToUse() releases this goal
        // and AMRhinocerosChargeGoal (which fires at cooldown == 0) takes over.
        bridge.buildingbridges$setChargeCooldown(
            Math.max(0, bridge.buildingbridges$getChargeCooldown() - 1));
    }

    /**
     * One foot-stomp: Naturalist's scrape sound (deep, aggressive) plus a burst of ground dust
     * kicked up from whatever block the rhino stands on. Server-driven; both fall through
     * harmlessly if Naturalist's sound is absent or the rhino is airborne/on liquid.
     */
    private void playStomp() {
        // Scrape/stomp sound. Pitch is randomised slightly per-stomp (0.70–0.85) so repeated
        // stomps don't sound identical.
        //
        // ⚠ Naturalist's own `naturalist:rhino_scrape` is looked up first, but the RUNTIME jar
        // (naturalist-5.0pre5) is a different build from the reference source and may not register
        // that id (it resolved to null in earlier testing → the wind-up was silent). So if the
        // lookup misses — or Naturalist isn't loaded at all — fall back to a guaranteed VANILLA
        // stomp (RAVAGER_STEP: a deep, heavy foot-fall that reads as a big animal digging in),
        // pitched down. The wind-up tell is therefore never silent regardless of Naturalist's build.
        SoundEvent scrapeSound = ForgeRegistries.SOUND_EVENTS.getValue(SCRAPE_SOUND_RL);
        if (scrapeSound == null) {
            scrapeSound = SoundEvents.RAVAGER_STEP;
        }
        float pitch = 0.70F + rhino.getRandom().nextFloat() * 0.15F;
        rhino.playSound(scrapeSound, 1.0F, pitch);

        // Ground-dust burst at the rhino's feet using the actual block it's standing on —
        // dirt particles on grass, stone chips on stone, sand grains on beaches, etc.
        // sendParticles is server → client; the isClientSide guard is mandatory.
        if (!rhino.level().isClientSide() && rhino.level() instanceof ServerLevel serverLevel) {
            BlockPos floorPos = rhino.blockPosition().below();
            BlockState floorState = serverLevel.getBlockState(floorPos);
            // Only show block dust for solid blocks — skip air (floating rhino) and
            // liquids (water/lava produce no dust).
            if (!floorState.isAir() && floorState.getFluidState().isEmpty()) {
                serverLevel.sendParticles(
                    new BlockParticleOption(ParticleTypes.BLOCK, floorState),
                    rhino.getX(), rhino.getY() + 0.1, rhino.getZ(),
                    10,   // count — block particles are small so slightly more than POOF
                    0.4,  // x spread
                    0.05, // y spread — keep flush with the ground
                    0.4,  // z spread
                    0.05  // slight outward drift
                );
            }
        }
    }

    @Override
    public void stop() {
        bridge.buildingbridges$setPreparing(false);
        // No latch, no cooldown reset here: if the timer hit 0 the charge goal runs next;
        // if the target was lost, canUse()'s idle branch re-tops the timer.
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        // Wind the cooldown down every tick so the tell is ~2.5 s (WINDUP_TICKS / 20).
        // Without this a running goal only ticks on even server ticks, doubling the
        // wind-up to ~5 s.
        return true;
    }

    private boolean isWithinYRange(LivingEntity target) {
        return Math.abs(target.getY() - rhino.getY()) < 4.0;
    }
}
