package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityFly;
import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IAMFlyLandable;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;

/**
 * Adds a synced "settled on a corpse" flag onto AM's {@code EntityFly}, same
 * {@code <clinit>} TAIL + {@code defineSynchedData} TAIL pattern as
 * {@code NaturalistBearTamingMixin}/{@code AMBlueJayBridgeMixin}. {@link AMFlyCorpseAttractionGoal}
 * (server-only writer) toggles it directly instead of deriving it from real physics — see that
 * goal's class javadoc for why the earlier onGround()-based approach proved unreliable in practice.
 *
 * <p>Also owns the one behaviour that flag drives directly on the entity itself: swapping the idle
 * buzz for a very soft "sucking" sound while landed ("more flying sounds than landed-fly sounds"
 * from the original request, refined later into an actual replacement sound rather than plain
 * silence — see {@code tools/audio_bot/generate_fly_sucking_sound.py}, currently a short trimmed
 * snippet of vanilla's generic drink/gulp sound, pitched down and slowed). The client-side resting
 * pose lives in {@code AMFlyLandedFlutterMixin} instead, since that needs to touch {@code ModelFly},
 * a different class entirely.
 *
 * <p>Also owns the panic-request signal ({@link IAMFlyLandable#buildingbridges$requestPanic}) —
 * plain {@code @Unique} fields, not synced, since it's a purely server-side handoff from a
 * producer ({@code AMFlyHitPanicMixin} on a hit, or — since LB-06 —
 * {@code VultureLandingScatter#onVultureLanded}, neither of which has a direct reference to the
 * fly's own AI goals) to {@code AMFlyCorpseFleeGoal} (checks/consumes it each tick).
 * {@code buildingbridges$panicRequestTick} additionally stamps
 * {@link #tickCount} (a real inherited {@code Entity} field, reachable directly because this
 * mixin class genuinely extends the vanilla hierarchy up to {@code Animal} rather than merely
 * {@code @Shadow}-ing it — see the project's mixin-pitfalls notes on why inherited
 * {@code @Shadow} members don't work but real superclass fields do) at request time, so
 * {@link IAMFlyLandable#buildingbridges$hasPanicRequest()} can self-expire a request nobody ever
 * consumed — see that interface's Expiry note for why an unconditional consume in the flee goal
 * alone wasn't enough (LB-06-07-PLAN-R2 §R2-3).
 */
@Mixin(value = EntityFly.class, remap = false)
public abstract class AMFlyLandedStateMixin extends Animal implements IAMFlyLandable {

    @Unique
    private static EntityDataAccessor<Boolean> buildingbridges$LANDED;

    @Unique
    private boolean buildingbridges$panicPending;
    @Unique
    @Nullable
    private Entity buildingbridges$panicSource;
    /** {@code tickCount} at the moment {@link #buildingbridges$requestPanic} was last called —
     *  compared against the live {@code tickCount} in {@link #buildingbridges$hasPanicRequest()}
     *  to implement {@link IAMFlyLandable#PANIC_REQUEST_EXPIRY_TICKS}. Meaningless while
     *  {@code buildingbridges$panicPending} is false; never read in that state. */
    @Unique
    private int buildingbridges$panicRequestTick;

    protected AMFlyLandedStateMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "<clinit>", at = @At("TAIL"), remap = false)
    private static void buildingbridges$registerAccessor(CallbackInfo ci) {
        buildingbridges$LANDED = SynchedEntityData.defineId(EntityFly.class, EntityDataSerializers.BOOLEAN);
    }

    // method = "m_8097_" (defineSynchedData's real SRG name) — AM's own compiled EntityFly
    // override ships under this SRG name even in the "deobfuscated" dev jar (confirmed via
    // javap against run/mods_raw/alexsmobs-*.jar), so the literal readable name fails to bind.
    @Inject(method = {"defineSynchedData", "m_8097_"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$defineData(CallbackInfo ci) {
        this.entityData.define(buildingbridges$LANDED, false);
    }

    @Override
    public boolean buildingbridges$isLandedOnCorpse() {
        return this.entityData.get(buildingbridges$LANDED);
    }

    @Override
    public void buildingbridges$setLandedOnCorpse(boolean landed) {
        this.entityData.set(buildingbridges$LANDED, landed);
    }

    @Override
    public void buildingbridges$requestPanic(@Nullable Entity source) {
        buildingbridges$panicPending = true;
        buildingbridges$panicSource = source;
        // this.tickCount, not a @Shadow — see class javadoc. Every requestPanic() call restamps
        // it, so a fresh request always gets the full expiry window even if an older, already-
        // expired one never got explicitly cleared.
        buildingbridges$panicRequestTick = this.tickCount;
    }

    @Override
    public boolean buildingbridges$hasPanicRequest() {
        if (!buildingbridges$panicPending) {
            return false;
        }
        if (this.tickCount - buildingbridges$panicRequestTick > IAMFlyLandable.PANIC_REQUEST_EXPIRY_TICKS) {
            // Lazily clear here rather than leaving a permanently "pending-but-unusable" flag
            // (and a stale Entity reference) sitting around until some later requestPanic()
            // happens to overwrite it — see IAMFlyLandable's Expiry note.
            buildingbridges$panicPending = false;
            buildingbridges$panicSource = null;
            return false;
        }
        return true;
    }

    @Override
    @Nullable
    public Entity buildingbridges$clearPanicRequest() {
        buildingbridges$panicPending = false;
        Entity source = buildingbridges$panicSource;
        buildingbridges$panicSource = null;
        return source;
    }

    @Inject(method = {"getAmbientSound", "m_7515_"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void buildingbridges$suckingSoundWhileLanded(CallbackInfoReturnable<SoundEvent> cir) {
        if (this.buildingbridges$isLandedOnCorpse()) {
            cir.setReturnValue(VariantSoundRegistry.FLY_SUCKING.get());
        }
    }
}
