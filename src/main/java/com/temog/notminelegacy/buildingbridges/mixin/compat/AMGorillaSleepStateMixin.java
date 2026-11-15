package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.citadel.animation.Animation;
import com.github.alexthe666.citadel.animation.IAnimatedEntity;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wave 2 sleep adapter for {@code alexsmobs:gorilla}: implements {@link EcosystemSleepVisual} (a server-side,
 * non-persisted flag, as in B2), so the generic {@code EcosystemSleepGoal} has a pose channel on this mob; the look
 * itself comes from the synced BB asleep state on the client (no new entity data).
 *
 * <p><b>Why the tick hook.</b> AM's {@code tick()} rolls a random sit (1 in 1500) whenever the gorilla is idle, and a
 * silverback rolls the chest-pound animation (1 in 800, only when not sitting and the cooldown is 0), which also sets
 * STANDING. A sleeper is idle, so without this it would sit up or pound its chest mid-nap. While the flag is on, TAIL
 * of {@code tick} clears SITTING and STANDING, keeps {@code poundChestCooldown} above 0 (AM decrements it before
 * TAIL, so the next tick's roll always fails), and drops a chest pound that started this tick. Server only; the
 * client may still roll its own (unsynced) chest pound, which the sleep pose overrides bone by bone at full
 * progress. A tamed gorilla never BB-sleeps, so the owner's sit command ({@code forcedSit}) is never touched.
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} is listed under its readable and SRG names
 * ({@code m_8119_}, javap alexsmobs-1.22.9). Shadowed: AM-own {@code isSitting}, {@code isStanding},
 * {@code setStanding}, {@code getAnimation}, {@code setAnimation}, {@code poundChestCooldown} (all public, readable).
 * {@code setOrderedToSit} is AM's override of the vanilla method ({@code m_21839_}): called through the real
 * superclass, so reobf remaps the call. Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityGorilla", remap = false)
public abstract class AMGorillaSleepStateMixin extends TamableAnimal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMGorillaSleepStateMixin(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    public int poundChestCooldown;

    @Shadow(remap = false)
    public abstract boolean isSitting();

    @Shadow(remap = false)
    public abstract boolean isStanding();

    @Shadow(remap = false)
    public abstract void setStanding(boolean standing);

    @Shadow(remap = false)
    public abstract Animation getAnimation();

    @Shadow(remap = false)
    public abstract void setAnimation(Animation animation);

    @Override
    public void bb$setSleepVisual(boolean on) {
        this.bb$sleepVisual = on;
        if (on) {
            this.bb$keepStill();
        }
    }

    @Override
    public boolean bb$isSleepVisual() {
        return this.bb$sleepVisual;
    }

    @Inject(method = {"tick", "m_8119_"}, at = @At("TAIL"), remap = false, require = 0)
    private void bb$keepAwakePosesOff(CallbackInfo ci) {
        if (this.bb$sleepVisual && !this.level().isClientSide) {
            this.bb$keepStill();
        }
    }

    @Unique
    private void bb$keepStill() {
        if (this.isSitting()) {
            this.setOrderedToSit(false);
        }
        if (this.isStanding()) {
            this.setStanding(false);
        }
        if (this.poundChestCooldown < 20) {
            this.poundChestCooldown = 20;
        }
        if (this.getAnimation() == com.github.alexthe666.alexsmobs.entity.EntityGorilla.ANIMATION_POUNDCHEST) {
            this.setAnimation(IAnimatedEntity.NO_ANIMATION);
        }
    }
}
