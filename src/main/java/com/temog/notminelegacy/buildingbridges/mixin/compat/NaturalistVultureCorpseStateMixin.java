package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Vulture;
import com.temog.notminelegacy.buildingbridges.compat.VulturePhase;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.INaturalistVultureFeeder;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds a synced vulture-corpse-feeding visual-phase field onto Naturalist's {@code Vulture}.
 * {@code NaturalistVultureCorpseGoal} (server-only writer) drives this directly as the goal steps
 * through acquire → circle → descend → perch → feed → flush; {@code
 * NaturalistVultureAnimationMixin}'s {@code predicate()} branch (client-only reader) consumes it
 * to pick the matching GeckoLib clip instead of the hardcoded {@code fly} animation Naturalist
 * ships natively.
 *
 * <p><b>WARNING — do NOT "restore" the {@code defineSynchedData} TAIL inject here. It is a hard
 * startup crash.</b> Every other synced-state mixin in this module ({@code AMFlyLandedStateMixin},
 * {@code NaturalistBearTamingMixin}, {@code NaturalistAlligatorBridgeMixin},
 * {@code NaturalistTortoiseWithdrawMixin} …) pairs the {@code <clinit>} TAIL inject with a
 * {@code defineSynchedData} TAIL inject, so copying that shape onto a new target looks obviously
 * correct — and here it is obviously wrong. <b>Naturalist's {@code Vulture} does not declare
 * {@code defineSynchedData}; it inherits it from {@code Mob}.</b> Mixin 0.8.5 cannot inject into a
 * method the target class does not itself declare — it throws
 * {@code InvalidInjectionException: could not find any targets matching 'defineSynchedData'} — and
 * because {@code buildingbridges.mixins.json} sets {@code "required": true} with
 * {@code injectors.defaultRequire: 1}, that exception is fatal at startup for <i>everyone</i>
 * running BuildingBridges + Naturalist, including installs with no What Remains at all. This is
 * the documented "@Inject into inherited methods fails at runtime" pitfall in CLAUDE.md.
 *
 * <p><b>The {@code AMFlyLandedStateMixin} pattern does not transfer to this target.</b> That
 * mixin's identical-looking {@code defineSynchedData} TAIL inject is valid <i>only</i> because AM's
 * {@code EntityFly} genuinely declares the method itself
 * ({@code reference/AlexsMobs-1.20/…/entity/EntityFly.java:81}), and the Naturalist Bear/Alligator/
 * Tortoise mixins are valid for the same reason (all three declare it). The pattern is
 * target-specific: before reusing it, {@code grep} the target's own source for
 * {@code defineSynchedData} and confirm it is declared there rather than inherited.
 *
 * <p><b>Why the constructor is targeted instead.</b> {@code Vulture} <i>does</i> declare its own
 * constructor ({@code public Vulture(EntityType<? extends PathfinderMob>, Level)} — its only one),
 * so {@code <init>} is a legal, unambiguous target. A {@code <init>} TAIL inject runs after
 * {@code Entity}'s constructor has already built {@code entityData} and populated it via the
 * inherited {@code defineSynchedData()}, so a late {@code define(...)} there is safe: 1.20.1's
 * {@link SynchedEntityData#define} has no frozen/locked guard — its only rejections are id &gt; 254,
 * a duplicate id, and an unregistered serializer, none of which a single {@code Vulture.class}
 * {@code defineId} can trigger. The one-constructor fact is also why the selector below carries an
 * explicit descriptor: a future overload that chained {@code this(...)} would otherwise run the
 * define twice and trip the duplicate-id check. Same trick as
 * {@code noaddedsugar}'s {@code AerbunnyVariantDataMixin}, which defines its synced variant from
 * {@code <init>} TAIL for exactly this reason.
 *
 * <p>The {@code <clinit>} TAIL inject is unaffected and stays as-is: {@code Vulture} declares
 * {@code static final FOOD_ITEMS} and {@code FLY}, so javac emits a real {@code <clinit>} to target,
 * and JVM class-initialization order guarantees {@code PathfinderMob}/{@code Mob}/
 * {@code LivingEntity}/{@code Entity} are already initialised (and their id pools populated) before
 * it runs, so {@code defineId} allocates a genuinely free id.
 *
 * <p><b>State only — deliberately.</b> This class carries the synced accessor and the two
 * {@link INaturalistVultureFeeder} accessor methods and nothing else: no sound override, no
 * goal registration, no behavioural logic of any kind. That split mirrors
 * {@code AMFlyLandedStateMixin} owning the landed flag/panic signal while
 * {@code AMFlyCorpseAttractionGoal}/{@code AMFlyCorpseFleeGoal} own the actual behaviour that
 * reads and writes them — keeping "declare + expose state" separate from "decide when state
 * changes" means the goal class can be iterated on without ever touching mixin/synced-data
 * plumbing, and this file never has to change once the state shape is right.
 *
 * <p><b>Why {@code PathfinderMob}, not {@code Animal}.</b> Naturalist's {@code Vulture} extends
 * {@code PathfinderMob} directly ({@code implements NaturalistGeoEntity, FlyingAnimal}) rather
 * than {@code Animal} — verified against {@code NaturalistVulturePreyMixin}, which targets this
 * exact same class and uses the identical abstract-superclass + constructor shape. A mixin's
 * declared supertype must match the real one or the class hierarchy Mixin synthesizes at
 * transform time is wrong; {@code AMFlyLandedStateMixin} extends {@code Animal} because AM's
 * {@code EntityFly} actually is an {@code Animal} — different target, different shape, not a
 * pattern to copy blind.
 *
 * <p>Stores the phase as a plain {@code int} (a {@link VulturePhase} ordinal) rather than the
 * enum itself, both because {@code SynchedEntityData}/{@code EntityDataSerializers} has no
 * built-in serializer for an arbitrary enum and because {@link INaturalistVultureFeeder}'s
 * classloading contract forbids any richer type crossing this boundary (see that interface's
 * javadoc). Default value is {@link VulturePhase#IDLE}'s ordinal (i.e. {@code 0}) — a freshly
 * spawned or freshly loaded vulture with no active corpse goal has no business animating
 * anything but its native idle/fly state.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Vulture", remap = false)
public abstract class NaturalistVultureCorpseStateMixin extends PathfinderMob implements INaturalistVultureFeeder {

    @Unique
    private static EntityDataAccessor<Integer> buildingbridges$VULTURE_PHASE;

    protected NaturalistVultureCorpseStateMixin(EntityType<? extends PathfinderMob> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "<clinit>", at = @At("TAIL"), remap = false)
    private static void buildingbridges$registerAccessor(CallbackInfo ci) {
        buildingbridges$VULTURE_PHASE = SynchedEntityData.defineId(Vulture.class, EntityDataSerializers.INT);
    }

    /**
     * Defines the accessor from the constructor, NOT from {@code defineSynchedData} — see the class
     * javadoc. {@code Vulture} inherits {@code defineSynchedData} from {@code Mob} and injecting
     * into it is a fatal {@code InvalidInjectionException} at startup.
     *
     * <p>The explicit erased descriptor pins this to {@code Vulture}'s single declared constructor
     * so a future overload can never make the define run twice on one entity (which would throw
     * {@code Duplicate id value}). Vanilla class names are stable across dev and production in
     * Forge 1.20.1 — only members are SRG-mapped — so spelling the descriptor out is safe with
     * {@code remap = false}. The parameter types must match that constructor exactly: Mixin 0.8.5
     * does not coerce handler parameter types when {@code remap = false}.
     */
    @Inject(
        method = "<init>(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/Level;)V",
        at = @At("TAIL"),
        remap = false
    )
    private void buildingbridges$defineData(EntityType<? extends PathfinderMob> entityType,
                                            Level level,
                                            CallbackInfo ci) {
        this.entityData.define(buildingbridges$VULTURE_PHASE, VulturePhase.IDLE.ordinal());
    }

    @Override
    public int buildingbridges$getVulturePhase() {
        return this.entityData.get(buildingbridges$VULTURE_PHASE);
    }

    @Override
    public void buildingbridges$setVulturePhase(int phase) {
        this.entityData.set(buildingbridges$VULTURE_PHASE, phase);
    }
}
