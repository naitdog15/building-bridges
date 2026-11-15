package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.citadel.animation.Animation;
import com.github.alexthe666.citadel.animation.IAnimatedEntity;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import net.minecraft.world.entity.Entity;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Wave 2 sleep adapter for {@code alexsmobs:kangaroo}: {@link EcosystemSleepVisual} flag (server-side, non-persisted;
 * the look comes from the synced BB asleep state on the client).
 *
 * <p><b>Tick hook.</b> AM's {@code tick()} rolls a random sit and a random stand (1 in 1500 each) and, when the kangaroo
 * stands still on grass, the eat-grass animation (1 in 180 per tick, about every 9 s; it also turns the grass to dirt
 * when the kangaroo is hurt). While the flag is on, TAIL of {@code tick} clears SITTING and STANDING and drops an
 * eat-grass animation that started this tick, so it never reaches its grass-eating tick 20. Server only.
 *
 * <p><b>Joey.</b> A joey rides its mother as a passenger (AM {@code AnimalAIRideParent}; {@code LayerKangarooBaby} draws
 * it in the pouch). A mother that already carries one never BB-sleeps (the goal's passenger rule), and while asleep
 * {@code canAddPassenger} returns false, so a joey cannot climb in mid-nap (which would otherwise wake her at once).
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} and {@code canAddPassenger} are vanilla overrides,
 * listed under their readable and SRG names ({@code m_8119_}, {@code m_7310_}; javap alexsmobs-1.22.9). Shadowed
 * AM-own names only. Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityKangaroo", remap = false)
public abstract class AMKangarooSleepStateMixin extends TamableAnimal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMKangarooSleepStateMixin(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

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

    @Inject(method = {"canAddPassenger", "m_7310_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$noJoeyWhileAsleep(Entity passenger, CallbackInfoReturnable<Boolean> cir) {
        if (this.bb$sleepVisual) {
            cir.setReturnValue(false);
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
        if (this.getAnimation() == com.github.alexthe666.alexsmobs.entity.EntityKangaroo.ANIMATION_EAT_GRASS) {
            this.setAnimation(IAnimatedEntity.NO_ANIMATION);
        }
    }
}
