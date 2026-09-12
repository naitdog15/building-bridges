package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityGiantSquid;
import com.temog.notminelegacy.buildingbridges.compat.MixedBlessingsEffectBridge;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Two grafts onto AM Giant Squid's own native grab, both added per explicit user request. Unlike
 * Alligator/Crocodile's grip — a real vanilla passenger relationship, positioned each tick via
 * {@code positionRider} — the squid's grab never uses riding at all: every tick it computes a
 * "hold point" a few blocks in front of itself and calls {@code victim.setDeltaMovement(...)} with
 * the FULL raw displacement from the victim's current position to that point (see
 * {@code EntityGiantSquid.tick()}'s {@code isGrabbing()} branch).
 *
 * <ul>
 *   <li><b>Smooths the pull.</b> Setting velocity to the entire remaining gap every tick is a
 *       critically-undamped spring — it demands the victim close 100% of the distance in one tick,
 *       which fights every other force still acting on them that same tick (gravity, water drag,
 *       player movement input) and reads as jitter/rubber-banding rather than a clean pull.
 *       {@link #bb$smoothGrabPull} redirects that single {@code setDeltaMovement} call to close
 *       only a fraction of the gap per tick instead (an exponential approach that converges without
 *       ever overshooting), clamped to a max per-tick pull so the instant a fresh grab lands isn't
 *       a violent yank either.</li>
 *   <li><b>MixedBlessings "immobilized" top-up.</b> Mirrors the crocodilian grip's identical
 *       top-up ({@code AMCrocodileGripStateMixin} / {@code NaturalistAlligatorCombatMixin}
 *       call the same helper): re-applies a fresh, capped-duration instance only once the current
 *       one has decayed to that ceiling — never stacking — for as long as {@code isGrabbing()}
 *       holds. Stops calling the moment the grab ends; the effect just counts down on its own from
 *       there. See {@link MixedBlessingsEffectBridge} for the exact semantics; a no-op if
 *       MixedBlessings isn't installed.</li>
 * </ul>
 *
 * <p>Applied only when both Alex's Mobs AND MixedBlessings are loaded (see
 * {@code BuildingBridgesMixinPlugin}) — with MixedBlessings absent there is no "immobilized"
 * effect to top up, so this mixin has nothing left to contribute beyond the pull-smoothing, which
 * isn't worth keeping half its purpose active for.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityGiantSquid")
public abstract class AMGiantSquidGripMixin extends WaterAnimal {

    // Fraction of the remaining gap to the hold point closed per tick. Native code effectively
    // used 1.0 (the whole gap, every tick); anything strictly less than 1 converges smoothly
    // without overshoot. 0.35 comfortably outpaces the hold point's own drift (native tick()'s
    // grabProgress ramps over 20 ticks, shifting the hold point at most ~0.35 blocks/tick as it
    // reels the victim in) so tracking never visibly lags, while still spreading the correction
    // over several ticks instead of snapping it in one.
    @Unique private static final double GRAB_PULL_FRACTION = 0.35D;

    // Caps the first tick(s) of a fresh grab, where the victim can still be several blocks from
    // the hold point (the grab only requires distance < 7 beforehand, and the hold point itself
    // sits up to ~9 blocks in front of the squid at grabProgress 0) — without this, even 35% of
    // that full gap is still a hard, screen-shaking yank the instant the grab lands.
    @Unique private static final double GRAB_MAX_PULL_PER_TICK = 1.5D;

    protected AMGiantSquidGripMixin(EntityType<? extends WaterAnimal> entityType, Level level) {
        super(entityType, level);
    }

    // method = "m_8119_" (tick's real SRG name): EntityGiantSquid's own compiled tick() override
    // ships under this SRG name even in the "deobfuscated" dev jar — the literal name "tick"
    // simply does not exist in the compiled class, so Mixin's target-method search (which needs
    // an exact bytecode match, remap=false or not) fails silently/fatally against it. Confirmed
    // via javap against run/mods_raw/alexsmobs-*.jar. Kept string-targeted at EntityGiantSquid
    // itself (not redirected to a shared vanilla ancestor like Mob.class) because the @Redirect
    // below must land inside THIS class's own tick() body — the setDeltaMovement call it targets
    // is part of AM's own grab logic, not anything Mob.tick() contains, so redirecting onto Mob
    // would simply never find a matching call site.
    // The INVOKE target below also needs its real SRG name (m_20256_, not setDeltaMovement) —
    // EntityGiantSquid's own compiled tick() body calls setDeltaMovement via that SRG-named
    // method reference too (confirmed via javap -c against run/mods_raw/alexsmobs-*.jar: the
    // call site itself is "invokevirtual ... Entity.m_20256_"), since the whole class was
    // compiled against SRG-named vanilla APIs, not just its own overridden methods.
    @Redirect(
        method = "m_8119_",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;m_20256_(Lnet/minecraft/world/phys/Vec3;)V"),
        remap = false
    )
    private void bb$smoothGrabPull(Entity victim, Vec3 rawPull) {
        Vec3 eased = rawPull.scale(GRAB_PULL_FRACTION);
        if (eased.lengthSqr() > GRAB_MAX_PULL_PER_TICK * GRAB_MAX_PULL_PER_TICK) {
            eased = eased.normalize().scale(GRAB_MAX_PULL_PER_TICK);
        }
        victim.setDeltaMovement(eased);
    }

    @Inject(method = "m_8119_", at = @At("TAIL"), remap = false)
    private void bb$gripImmobilizeTopUp(CallbackInfo ci) {
        EntityGiantSquid self = (EntityGiantSquid) (Object) this;
        if (self.level().isClientSide() || !self.isGrabbing()) return;

        Entity grabbed = self.getGrabbedEntity();
        if (grabbed instanceof LivingEntity victim && victim.isAlive()) {
            MixedBlessingsEffectBridge.topUpGripImmobilize(victim);
        }
    }
}
