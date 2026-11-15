package com.temog.notminelegacy.buildingbridges.mixin.compat;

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
 * Wave 3b sleep adapter for {@code alexsmobs:komodo_dragon}: implements {@link EcosystemSleepVisual} (server-side,
 * non-persisted flag, as in wave 3a), so the generic {@code EcosystemSleepGoal} has a pose channel on this mob (without
 * it {@code EcosystemSleepVisualSupport} would set the vanilla sitting pose on this {@code TamableAnimal}); the look
 * comes from the synced BB asleep state on the client.
 *
 * <p><b>Hold-off</b> (at sleep start and TAIL of every server tick while the flag is on): the rival shove
 * ({@code KomodoDragonAIJostle}) picks any komodo within 16 blocks whose public {@code jostleCooldown} is 0 as its partner
 * and then pushes it, which would move the sleeper and wake it. The sleeper's cooldown is held at 20 or more (so
 * {@code canJostleWith} is false and a running partner's {@code canContinueToUse} ends), its partner UUID and the
 * JOSTLING flag are cleared, and {@code instantlyTriggerJostleAI} is dropped. Same idea as the wave-3a bison charge.
 * The komodo has no random idle animation (tongue flicks are client bone values the pose overrides).
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} under its readable and SRG ({@code m_8119_})
 * names. Members (javap alexsmobs-1.22.9, AM-own, readable): public {@code jostleCooldown},
 * {@code instantlyTriggerJostleAI}, {@code isJostling}, {@code setJostling}, {@code getJostlingPartnerUUID},
 * {@code setJostlingPartnerUUID}. Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityKomodoDragon", remap = false)
public abstract class AMKomodoDragonSleepStateMixin extends TamableAnimal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMKomodoDragonSleepStateMixin(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    public int jostleCooldown;

    @Shadow(remap = false)
    public boolean instantlyTriggerJostleAI;

    @Shadow(remap = false)
    public abstract boolean isJostling();

    @Shadow(remap = false)
    public abstract void setJostling(boolean jostle);

    @Shadow(remap = false)
    public abstract java.util.UUID getJostlingPartnerUUID();

    @Shadow(remap = false)
    public abstract void setJostlingPartnerUUID(java.util.UUID uniqueId);

    @Override
    public void bb$setSleepVisual(boolean on) {
        this.bb$sleepVisual = on;
        if (on && !this.level().isClientSide) {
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
        if (this.jostleCooldown < 20) {
            this.jostleCooldown = 20;
        }
        this.instantlyTriggerJostleAI = false;
        if (this.getJostlingPartnerUUID() != null) {
            this.setJostlingPartnerUUID(null);
        }
        if (this.isJostling()) {
            this.setJostling(false);
        }
    }
}
