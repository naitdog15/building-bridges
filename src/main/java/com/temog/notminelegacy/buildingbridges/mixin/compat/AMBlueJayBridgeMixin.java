package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityBlueJay;
import com.github.alexthe666.alexsmobs.misc.AMTagRegistry;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMBlueJayAvoidPlayerGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMBlueJaySitGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMBlueJaySplitGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IAMBlueJayBridge;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IAMRaccoonBridge;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemFearAvoidGoal;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * FX-07e — grafts a GeckoLib render bridge (§2) and a light tame/sit/shoulder-ride/avoid-player
 * behavior set (§3) onto AM's canonical {@code EntityBlueJay}, so Naturalist's superior shared
 * bird model/animations can be used for it without adopting any of Naturalist's own bird logic.
 *
 * <p>{@code implements GeoEntity} makes the jay a real GeckoLib animatable (mirrors
 * {@code InfectedMermorphEntity}'s own boilerplate) so {@code BlueJayGeoRenderer} can drive it
 * with Naturalist's {@code bird.geo.json}/{@code bird.rp_anim.json} — see
 * {@code AMBlueJayRendererMixin} for the client-side render-cancel-and-delegate half of the
 * bridge.
 *
 * <p>Tame/owner/sit is built from scratch (like {@code NaturalistBearTamingMixin} does for
 * Bear) since the jay is a plain {@code Animal}, not a vanilla {@code TamableAnimal}. The tame
 * roll piggybacks on AM's existing seed-feed interaction (which already triggers the singing/
 * monster-glow easter egg) instead of adding a second gesture/item.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityBlueJay")
public abstract class AMBlueJayBridgeMixin extends Animal implements GeoEntity, IAMBlueJayBridge {

    @Unique private static EntityDataAccessor<Boolean> buildingbridges$TAMED;
    @Unique private static EntityDataAccessor<Boolean> buildingbridges$ORDERED_SIT;
    @Unique private static EntityDataAccessor<Optional<UUID>> buildingbridges$OWNER;

    // ── Raccoon team bond (§5) — server-only, not synced; see AMRaccoonBridgeMixin for the
    // mirrored raccoon-side half and IAMBlueJayBridge/IAMRaccoonBridge for the shared contract.
    private static final int SPLIT_TICKS_NATURAL = 300;
    private static final int SPLIT_TICKS_AMBIENT = 200;
    private static final int AMBIENT_ROAM_INTERVAL = 600;
    private static final int AMBIENT_ROAM_CHANCE = 4;
    private static final int TRUST_WINDOW_TICKS = 1200;
    private static final double LEASH_RANGE_SQ = 24.0 * 24.0;
    private static final int LOS_GRACE_TICKS = 60;

    @Unique private int buildingbridges$splitCooldownTicks = 0;
    @Unique private int buildingbridges$ambientRoamTimer = AMBIENT_ROAM_INTERVAL;
    @Unique private float buildingbridges$prevHealth = -1F;
    @Unique private int buildingbridges$prevHurtByMobStamp = -1;
    @Unique private int buildingbridges$loseSightTicks = 0;
    @Unique private UUID buildingbridges$recentFeederUUID;
    @Unique private int buildingbridges$recentFeederTicks = 0;

    @Unique
    private final AnimatableInstanceCache buildingbridges$geoCache = GeckoLibUtil.createInstanceCache(this);

    private static final RawAnimation buildingbridges$IDLE = RawAnimation.begin().thenLoop("animation.sf_nba.bird.idle");
    private static final RawAnimation buildingbridges$FLY = RawAnimation.begin().thenLoop("animation.sf_nba.bird.fly");
    private static final RawAnimation buildingbridges$SIT = RawAnimation.begin().thenLoop("animation.sf_nba.bird.sit");
    private static final RawAnimation buildingbridges$PECK = RawAnimation.begin().thenLoop("animation.sf_nba.bird.peck");
    // Naturalist's own "walk" clip is NOT used — its bone targets ("left_leg"/"right_leg") don't
    // match bird.geo.json's actual bone names ("leftLeg"/"rightLeg"), so the leg keyframes
    // silently fail to bind; only its whole-body Y-bounce (bone "body", name matches) actually
    // applies, producing a hop-in-place with stationary legs. BlueJayGeoModel drives real
    // alternating leg swing procedurally instead (see its setCustomAnimations override).

    protected AMBlueJayBridgeMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    // ================================================================
    //  1. GeckoLib implementation
    // ================================================================

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "controller", 0, this::buildingbridges$animPredicate));
    }

    private <E extends software.bernie.geckolib.core.animatable.GeoAnimatable> PlayState buildingbridges$animPredicate(AnimationState<E> state) {
        EntityBlueJay jay = (EntityBlueJay) (Object) this;
        if (jay.isFlying()) {
            state.getController().setAnimation(buildingbridges$FLY);
        } else if (this.buildingbridges$isOrderedToSit()) {
            state.getController().setAnimation(buildingbridges$SIT);
        } else if (jay.getFeedTime() > 0 || jay.getSingTime() > 0 || jay.attackProgress > 0.5F) {
            // Activates Naturalist's own "peck" clip, shipped in bird.rp_anim.json but never
            // wired up by Bird.java's own (dead/commented-out) predicate branch.
            state.getController().setAnimation(buildingbridges$PECK);
        } else {
            // Grounded, whether standing still or walking — BlueJayGeoModel layers procedural
            // leg swing on top of this pose when actually moving (see its setCustomAnimations).
            state.getController().setAnimation(buildingbridges$IDLE);
        }
        return PlayState.CONTINUE;
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.buildingbridges$geoCache;
    }

    // ================================================================
    //  2. Synced state
    // ================================================================

    @Inject(method = "<clinit>", at = @At("TAIL"), remap = false)
    private static void buildingbridges$registerAccessors(CallbackInfo ci) {
        var jay = EntityBlueJay.class;
        buildingbridges$TAMED = SynchedEntityData.defineId(jay, EntityDataSerializers.BOOLEAN);
        buildingbridges$ORDERED_SIT = SynchedEntityData.defineId(jay, EntityDataSerializers.BOOLEAN);
        buildingbridges$OWNER = SynchedEntityData.defineId(jay, EntityDataSerializers.OPTIONAL_UUID);
    }

    // AM overrides use official names in ForgeGradle runs and SRG names in installed Forge.
    // The annotation processor does not map these string-targeted third-party overrides.
    // Match either namespace explicitly with remapping off. onGetItem is AM-original
    // and keeps its readable name in both environments.

    @Inject(method = {"defineSynchedData()V", "m_8097_()V"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$defineData(CallbackInfo ci) {
        this.entityData.define(buildingbridges$TAMED, false);
        this.entityData.define(buildingbridges$ORDERED_SIT, false);
        this.entityData.define(buildingbridges$OWNER, Optional.empty());
    }

    // Loading restores the tags into synced data; saving (below) writes them.
    @Inject(
        method = {
            "readAdditionalSaveData(Lnet/minecraft/nbt/CompoundTag;)V",
            "m_7378_(Lnet/minecraft/nbt/CompoundTag;)V"
        },
        remap = false, at = @At("TAIL")
    )
    private void buildingbridges$readNbt(CompoundTag tag, CallbackInfo ci) {
        if (tag.hasUUID("BB_BlueJayOwner")) {
            this.entityData.set(buildingbridges$OWNER, Optional.of(tag.getUUID("BB_BlueJayOwner")));
            this.entityData.set(buildingbridges$TAMED, true);
        }
        this.entityData.set(buildingbridges$ORDERED_SIT, tag.getBoolean("BB_BlueJaySit"));
    }

    @Inject(
        method = {
            "addAdditionalSaveData(Lnet/minecraft/nbt/CompoundTag;)V",
            "m_7380_(Lnet/minecraft/nbt/CompoundTag;)V"
        },
        remap = false, at = @At("TAIL")
    )
    private void buildingbridges$writeNbt(CompoundTag tag, CallbackInfo ci) {
        this.entityData.get(buildingbridges$OWNER).ifPresent(o -> tag.putUUID("BB_BlueJayOwner", o));
        tag.putBoolean("BB_BlueJaySit", this.entityData.get(buildingbridges$ORDERED_SIT));
    }

    @Override
    public boolean buildingbridges$isTamed() {
        return this.entityData.get(buildingbridges$TAMED);
    }

    @Override
    public void buildingbridges$tame(UUID owner) {
        this.entityData.set(buildingbridges$TAMED, true);
        this.entityData.set(buildingbridges$OWNER, Optional.of(owner));
    }

    @Nullable
    @Override
    public UUID buildingbridges$getOwnerUUID() {
        return this.entityData.get(buildingbridges$OWNER).orElse(null);
    }

    @Override
    public boolean buildingbridges$isOrderedToSit() {
        return this.entityData.get(buildingbridges$ORDERED_SIT);
    }

    @Override
    public void buildingbridges$setOrderedToSit(boolean sit) {
        this.entityData.set(buildingbridges$ORDERED_SIT, sit);
    }

    // ================================================================
    //  3. Goals
    // ================================================================

    @Inject(method = {"registerGoals()V", "m_8099_()V"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$addGoals(CallbackInfo ci) {
        PathfinderMob self = (PathfinderMob) (Object) this;
        this.goalSelector.addGoal(2, SwitchedGoal.on(AmMegafaunaToggle::on, new AMBlueJaySitGoal(self)));
        this.goalSelector.addGoal(4, SwitchedGoal.on(AmMegafaunaToggle::on, new AMBlueJayAvoidPlayerGoal(self)));
        this.goalSelector.addGoal(4, SwitchedGoal.on(AmMegafaunaToggle::on, new AMBlueJaySplitGoal(self)));
        // blue_jay.json's fears (cat/ocelot/bald_eagle) had no consumer — AMBlueJayAvoidPlayerGoal
        // above only ever flees the Player, never the jay's own documented predators. Priority 1:
        // native goalSelector is 0 Float, 1 Breed, 2 BlueJayAIMelee — strictly below the native
        // melee goal(2) so a fighting jay can still be interrupted by a real predator closing in;
        // ties harmlessly with native Breed(1). Constructor tuning mirrors AMCatfishBridgeMixin's
        // AvoidEntityGoal (the reference consumer for EcosystemSpec#fears).
        this.goalSelector.addGoal(1, SwitchedGoal.on(AmMegafaunaToggle::on, new EcosystemFearAvoidGoal(self, 10.0D, 1.1D, 1.4D)));
    }

    // ================================================================
    //  4. Interaction — tame roll (piggybacked on seed-feed) + owner gestures
    // ================================================================

    @Inject(
        method = {
            "mobInteract(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;",
            "m_6071_(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;"
        },
        remap = false, at = @At("HEAD"), cancellable = true
    )
    private void buildingbridges$handleInteract(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        // Master switch off: fall straight through to Alex's Mobs' own interaction.
        if (!AmMegafaunaToggle.on()) {
            return;
        }
        ItemStack item = player.getItemInHand(hand);
        EntityBlueJay self = (EntityBlueJay) (Object) this;

        // Any glow-berry feed grants a temporary trust window, independent of AM's own pairing
        // fields (getLastFeederUUID/getFeedTime) below — this is a side effect only, cir is left
        // untouched so AM's own teaming-food branch still runs normally afterward.
        if (!this.level().isClientSide() && item.is(AMTagRegistry.BLUE_JAY_TEAMING_FOODS)) {
            this.buildingbridges$grantTrust(player);
        }

        // Force-feed pacify — glow berries drop a live (team-defense) target on the spot. Must
        // run BEFORE AM's own teaming-food branch below, which would otherwise also fire and
        // clear the permanent raccoon bond via setRaccoonUUID(null).
        if (self.getTarget() != null && self.getTarget().isAlive() && item.is(AMTagRegistry.BLUE_JAY_TEAMING_FOODS)) {
            if (this.level().isClientSide()) {
                cir.setReturnValue(InteractionResult.SUCCESS);
                return;
            }
            self.setTarget(null);
            this.usePlayerItem(player, hand, item);
            self.heal(3);
            cir.setReturnValue(InteractionResult.SUCCESS);
            return;
        }

        // Tame roll piggybacks on the existing seed-feed interaction — no cir set here, so AM's
        // own branch below still runs and produces its normal singing/monster-glow effect too.
        if (!this.buildingbridges$isTamed() && !this.level().isClientSide()
                && item.is(AMTagRegistry.BLUE_JAY_ALERT_FOODS) && this.getRandom().nextInt(10) == 0) {
            this.buildingbridges$tame(player.getUUID());
        }

        // Owner gestures — bare hand only, so AM's own item branches are never shadowed.
        if (this.buildingbridges$isTamed() && item.isEmpty()
                && player.getUUID().equals(this.buildingbridges$getOwnerUUID())) {
            if (this.level().isClientSide()) {
                cir.setReturnValue(InteractionResult.SUCCESS);
                return;
            }
            if (player.isSecondaryUseActive()) {
                this.buildingbridges$setOrderedToSit(!this.buildingbridges$isOrderedToSit());
            } else if (!self.isFlying() && !self.isVehicle()) {
                // Mirrors vanilla Parrot/ShoulderRidingEntity's own shoulder-mount call
                // sequence — generic Player machinery, works for any entity type.
                String encodeId = self.getEncodeId();
                if (encodeId != null) {
                    CompoundTag tag = new CompoundTag();
                    tag.putString("id", encodeId);
                    self.saveWithoutId(tag);
                    if (player.setEntityOnShoulder(tag)) {
                        self.discard();
                    }
                }
            }
            cir.setReturnValue(InteractionResult.SUCCESS);
        }
    }

    // ================================================================
    //  5. Raccoon team bond — mutual defense, natural-damage/ambient split, target leash
    // ================================================================

    /** Ground-dropped glow berries also grant trust, mirroring the mobInteract feed above. */
    @Inject(method = "onGetItem", at = @At("TAIL"), remap = false)
    private void buildingbridges$onGetItemTrust(ItemEntity e, CallbackInfo ci) {
        if (this.level().isClientSide()) {
            return;
        }
        Entity thrower = e.getOwner();
        if (thrower instanceof Player player && e.getItem().is(AMTagRegistry.BLUE_JAY_TEAMING_FOODS)) {
            this.buildingbridges$grantTrust(player);
        }
    }

    @Inject(method = {"tick()V", "m_8119_()V"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$teamTick(CallbackInfo ci) {
        if (this.level().isClientSide() || !AmMegafaunaToggle.on()) {
            return;
        }
        EntityBlueJay self = (EntityBlueJay) (Object) this;

        if (buildingbridges$recentFeederTicks > 0) {
            buildingbridges$recentFeederTicks--;
            if (buildingbridges$recentFeederTicks == 0) {
                buildingbridges$recentFeederUUID = null;
            }
        }

        if (buildingbridges$splitCooldownTicks > 0) {
            buildingbridges$splitCooldownTicks--;
        }

        // Ambient roam: while bonded, idle and not already splitting, occasionally wander off.
        if (self.getRaccoonUUID() != null && buildingbridges$splitCooldownTicks == 0
                && self.getTarget() == null && !self.isVehicle()) {
            if (--buildingbridges$ambientRoamTimer <= 0) {
                buildingbridges$ambientRoamTimer = AMBIENT_ROAM_INTERVAL;
                if (self.getRandom().nextInt(AMBIENT_ROAM_CHANCE) == 0) {
                    this.buildingbridges$startSplit(SPLIT_TICKS_AMBIENT);
                }
            }
        } else {
            buildingbridges$ambientRoamTimer = AMBIENT_ROAM_INTERVAL;
        }

        // Hurt-event detection — a health drop accompanied by a fresh getLastHurtByMob() stamp
        // means an entity attacker; a health drop with no fresh stamp means natural damage (fall,
        // fire, drowning, etc.), since actuallyHurt() only stamps lastHurtByMob for entity sources.
        float health = self.getHealth();
        if (buildingbridges$prevHealth < 0F) {
            buildingbridges$prevHealth = health;
        }
        if (health < buildingbridges$prevHealth) {
            LivingEntity attacker = self.getLastHurtByMob();
            int stamp = self.getLastHurtByMobTimestamp();
            boolean freshAttack = attacker != null && stamp != buildingbridges$prevHurtByMobStamp;
            if (freshAttack) {
                buildingbridges$handleAttacked(self, attacker);
            } else {
                this.buildingbridges$startSplit(SPLIT_TICKS_NATURAL);
            }
            buildingbridges$prevHurtByMobStamp = stamp;
        }
        buildingbridges$prevHealth = health;

        // Target leash — forget a target that's wandered too far or stayed out of sight too long.
        LivingEntity target = self.getTarget();
        if (target != null) {
            if (self.distanceToSqr(target) > LEASH_RANGE_SQ) {
                self.setTarget(null);
                buildingbridges$loseSightTicks = 0;
            } else if (!self.getSensing().hasLineOfSight(target)) {
                if (++buildingbridges$loseSightTicks > LOS_GRACE_TICKS) {
                    self.setTarget(null);
                    buildingbridges$loseSightTicks = 0;
                }
            } else {
                buildingbridges$loseSightTicks = 0;
            }
        } else {
            buildingbridges$loseSightTicks = 0;
        }
    }

    @Unique
    private void buildingbridges$handleAttacked(EntityBlueJay self, LivingEntity attacker) {
        if (self.getRaccoonUUID() == null) {
            return; // only enhanced for bonded pairs — solo jay behaviour is untouched
        }
        if (attacker instanceof Player p && this.buildingbridges$isTrustedPlayer(p)) {
            return;
        }
        if (self.getTarget() == null || !self.getTarget().isAlive()) {
            self.setTarget(attacker);
        }
        Entity partner = self.getRaccoon();
        if (partner != null && partner.isAlive() && partner instanceof IAMRaccoonBridge bridge) {
            bridge.buildingbridges$onAllyDamagedByAttacker(attacker);
        }
    }

    @Override
    public boolean buildingbridges$isSplitting() {
        return buildingbridges$splitCooldownTicks > 0;
    }

    @Override
    public void buildingbridges$startSplit(int ticks) {
        if (ticks > buildingbridges$splitCooldownTicks) {
            buildingbridges$splitCooldownTicks = ticks;
        }
        if (this.isPassenger()) {
            this.stopRiding();
        }
    }

    @Override
    public boolean buildingbridges$isTrustedPlayer(Player player) {
        UUID owner = this.buildingbridges$getOwnerUUID();
        if (owner != null && owner.equals(player.getUUID())) {
            return true;
        }
        return buildingbridges$recentFeederTicks > 0 && player.getUUID().equals(buildingbridges$recentFeederUUID);
    }

    @Override
    public void buildingbridges$grantTrust(Player player) {
        buildingbridges$recentFeederUUID = player.getUUID();
        buildingbridges$recentFeederTicks = TRUST_WINDOW_TICKS;
    }

    @Override
    public void buildingbridges$onAllyDamagedByAttacker(LivingEntity attacker) {
        if (attacker instanceof Player p && this.buildingbridges$isTrustedPlayer(p)) {
            return;
        }
        EntityBlueJay self = (EntityBlueJay) (Object) this;
        if ((self.getTarget() == null || !self.getTarget().isAlive()) && this.canAttack(attacker)) {
            self.setTarget(attacker);
        }
    }
}
