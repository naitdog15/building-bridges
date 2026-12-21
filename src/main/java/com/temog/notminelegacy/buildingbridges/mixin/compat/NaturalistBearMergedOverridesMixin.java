package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Bear;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearDevourHoneyGoal;
import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Plain merged overrides of two Naturalist {@code Bear} methods whose native bodies NEVER
 * delegate to {@code super}, confirmed via bytecode (javap against both the raw and
 * officially-mapped Naturalist jars) — so an {@code @Inject} on ANY shared vanilla ancestor
 * (the fix used for the rest of the Bear taming mixin, now split onto {@code Mob}/{@code Animal})
 * would simply never fire for these two: Bear's own control flow never reaches the injection
 * point.
 *
 * <p>A plain (non-{@code @Inject}) method merge sidesteps this entirely — Mixin doesn't need to
 * locate an EXISTING method by name (the refmap translation that's broken for third-party
 * classes); it just adds a fresh method under the literal name we write, which becomes the
 * effective override via normal JVM dispatch regardless of what SRG name Bear's own (now
 * orphaned) native implementation carries in the raw jar. Same technique this codebase already
 * uses for {@code canBeAffected}/{@code canMate} in {@code NaturalistSnakeCockroachPredationMixin}
 * and {@code getControllingPassenger} in this same Bear taming feature set. Deliberately scoped
 * to the Bear target directly (never a shared vanilla class) so it can never collide with or
 * shadow another mob's own implementation.
 *
 * <p>Each method below is a full, faithful port of Bear's native logic (read via javap on the
 * officially-mapped Naturalist jar) with the taming-mixin's own additions folded in at the same
 * points the original {@code @Inject}s intended — not a a behavioural change, just a relocation
 * forced by the refmap limitation.
 *
 * <p>{@code extends Animal}, NOT {@code extends Bear}: Mixin rejects a mixin whose Java supertype
 * IS its own exact {@code @Mixin} target ("Super class of mixin was not found in the hierarchy of
 * target class", confirmed empirically) — the declared supertype must be a PROPER ancestor.
 * {@code Animal} is a genuine ancestor of Bear (Bear → NaturalistAnimal → Animal), so it satisfies
 * the check, AND it keeps every {@code super.xxx()} call below working correctly: Java's
 * {@code super} resolution walks the REAL class hierarchy past whatever Animal itself doesn't
 * override (e.g. {@code super.doHurtTarget(...)} still correctly reaches {@code Mob}'s
 * declaration, {@code super.travel(...)} still reaches {@code LivingEntity}'s), exactly as if this
 * mixin still directly extended Bear. The handful of genuinely Bear-specific (non-vanilla)
 * members used below ({@code isEating}/{@code isSleeping}/{@code setSleeping}/{@code setSitting})
 * are reached via {@code @Shadow} instead (remap=false, matching {@code FOOD_ITEMS} below — none
 * of these override anything vanilla, so they keep their literal compiled names in the raw jar).
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Bear", remap = false)
public abstract class NaturalistBearMergedOverridesMixin extends Animal {

    @Shadow @Final private static Ingredient FOOD_ITEMS;
    // isSleeping() is a vanilla LivingEntity method (public), already reached via "extends
    // Animal" without needing @Shadow.
    @Shadow protected abstract boolean isEating();
    @Shadow public abstract void setSleeping(boolean sleeping);
    @Shadow protected abstract void setSitting(boolean sitting);
    // readyForShearing()/shear(SoundSource) are NOT shadowed: they are vanilla Shearable methods, so a
    // @Shadow with remap=false cannot find them under their SRG names in the production jar. They are
    // reached through the vanilla interface below, which is reobfuscated normally.

    protected NaturalistBearMergedOverridesMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    // ================================================================
    //  pickUpItem — native body never calls super; ours is a full replacement (native food-pickup
    //  logic + the taming mixin's own "block pickup of our own food/honey/berry items (handled by
    //  our own ground-forage goals instead) and block ALL pickup while mid-eat-animation" guard,
    //  which previously ran as a HEAD-cancellable @Inject).
    // ================================================================

    @Override
    protected void pickUpItem(ItemEntity item) {
        ItemStack stack = item.getItem();
        if (!((IBearTameCompanion) (Object) this).buildingbridges$participating()) {
            // Bridge off for this bear: Naturalist's own pickup, without our item blocks.
            if (this.getMainHandItem().isEmpty() && FOOD_ITEMS.test(stack) && !this.isBaby()) {
                this.onItemPickup(item);
                this.setItemSlot(EquipmentSlot.MAINHAND, stack);
                this.handDropChances[EquipmentSlot.MAINHAND.getIndex()] = 2.0F;
                this.take(item, stack.getCount());
                item.discard();
            }
            return;
        }
        // Our own food/honey/berry items are handled directly by DevourHoneyGoal/GroundFoodGoal
        // (they shrink the ItemEntity stack + set MAINHAND explicitly and never call
        // pickUpItem), so native pickup of them must be blocked — Minecraft's native item-pickup
        // path in aiStep() runs BEFORE GoalSelector.tick(), so an unblocked native pickup would
        // consume the item before our goals ever see it.
        if (NaturalistBearDevourHoneyGoal.isHoneyItem(stack)
                || NaturalistBearDevourHoneyGoal.isBearFood(stack)
                || NaturalistBearDevourHoneyGoal.isBearBerry(stack)) {
            return;
        }
        // A bear mid-eat-animation cannot receive (pick up) ANY item until the chew finishes.
        if (this.isEating()) {
            return;
        }
        if (this.getMainHandItem().isEmpty() && FOOD_ITEMS.test(stack) && !this.isBaby()) {
            this.onItemPickup(item);
            this.setItemSlot(EquipmentSlot.MAINHAND, stack);
            this.handDropChances[EquipmentSlot.MAINHAND.getIndex()] = 2.0F;
            this.take(item, stack.getCount());
            item.discard();
        }
    }

    // ================================================================
    //  mobInteract — native body only reaches super.mobInteract() (Animal's tempt/breed default)
    //  on the non-shears path; its own shears branch returns early and never delegates. Ours is a
    //  full replacement: our own shear rules (temper-gated tolerate/refuse, different fur drop,
    //  no super call at all — deliberately preempting native shear() entirely, exactly as the
    //  original HEAD-cancellable @Inject intended), our own hand-feed block, our own owner
    //  sit/mount controls, and — for everything else — falls through to super.mobInteract() to
    //  reach Animal's real default (tempt/breed), exactly matching what Bear's own native
    //  fallthrough already did.
    // ================================================================

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        IBearTameCompanion tame = (IBearTameCompanion) (Object) this;
        ItemStack item = player.getItemInHand(hand);

        if (!tame.buildingbridges$participating()) {
            // Bridge off for this bear: Naturalist's own shear branch, then Animal's default.
            net.minecraft.world.entity.Shearable nativeShear = (net.minecraft.world.entity.Shearable) (Object) this;
            if (item.is(Tags.Items.SHEARS) && nativeShear.readyForShearing()) {
                if (!this.isSleeping()) this.setLastHurtByMob(player);
                nativeShear.shear(net.minecraft.sounds.SoundSource.PLAYERS);
                this.gameEvent(net.minecraft.world.level.gameevent.GameEvent.SHEAR, player);
                if (!this.level().isClientSide()) item.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
                return InteractionResult.sidedSuccess(this.level().isClientSide());
            }
            return super.mobInteract(player, hand);
        }

        // Eating bears are entirely non-interactive — they're focused on food.
        if (this.isEating()) {
            return InteractionResult.SUCCESS;
        }

        // Shearing — adult bears only.
        if (item.is(Tags.Items.SHEARS) && !this.isBaby()) {
            if (this.level().isClientSide()) return InteractionResult.SUCCESS;

            boolean asleep = this.isSleeping();
            int temperBeforeShear = tame.buildingbridges$getTemper();
            item.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));

            if (temperBeforeShear <= 2) {
                if (tame.buildingbridges$getShearCooldown() <= 0) {
                    if (ModList.get().isLoaded("alexsmobs")) {
                        net.minecraft.world.item.Item bearFur = ForgeRegistries.ITEMS
                                .getValue(new ResourceLocation("alexsmobs", "bear_fur"));
                        if (bearFur != null && bearFur != Items.AIR) {
                            this.spawnAtLocation(new ItemStack(bearFur, this.getRandom().nextInt(3) + 1));
                        }
                    }
                    tame.buildingbridges$setShearCooldown(6000);
                }
                this.playSound(SoundEvents.SHEEP_SHEAR, 1.0f, 1.0f);
                this.playSound(SoundEvents.POLAR_BEAR_AMBIENT, 1.0f,
                        0.9f + this.getRandom().nextFloat() * 0.2f);
                if (!asleep) {
                    int cap = tame.buildingbridges$isTame() ? 3 : 4;
                    tame.buildingbridges$setTemper(Math.min(temperBeforeShear + 1, cap));
                }
            } else {
                // Neutral+ — refused, no fur regardless of cooldown state.
                this.playSound(SoundEvents.POLAR_BEAR_WARNING, 1.0f, 0.9f);
                if (!asleep && !tame.buildingbridges$isTemperLocked()) {
                    int cap = tame.buildingbridges$isTame() ? 3 : 4;
                    tame.buildingbridges$setTemper(Math.min(temperBeforeShear + 1, cap));
                }
                if (!asleep && !tame.buildingbridges$isTame()
                        && this.getRandom().nextInt(100) < BearConfig.SHEAR_ATTACK_PERCENT.get()) {
                    this.setTarget(player);
                }
            }
            return InteractionResult.SUCCESS;
        }

        // Block hand-feeding for ALL bears, ALL item types, ALL states.
        if (NaturalistBearDevourHoneyGoal.isHoneyItem(item)
                || NaturalistBearDevourHoneyGoal.isBearFood(item)
                || NaturalistBearDevourHoneyGoal.isBearBerry(item)) {
            return InteractionResult.SUCCESS;
        }

        boolean isTame = tame.buildingbridges$isTame();

        // Owner controls. Shears and native food fall through to native tempt/breed below.
        if (isTame
                && player.getUUID().equals(tame.buildingbridges$getOwnerUUID())
                && !item.is(Tags.Items.SHEARS)
                && !this.isFood(item)) {
            if (this.level().isClientSide()) return InteractionResult.SUCCESS;
            if (player.isSecondaryUseActive()) {
                // Shift+RMC: toggle Sit ↔ Wander
                boolean nowSitting = !tame.buildingbridges$isOrderedToSit();
                tame.buildingbridges$setOrderedToSit(nowSitting);
                if (nowSitting) {
                    this.getNavigation().stop();
                } else {
                    if (this.isSleeping()) this.setSleeping(false);
                    this.setSitting(false);
                }
                player.displayClientMessage(Component.literal(nowSitting ? "Sit." : "Wander."), true);
            } else if (!this.isBaby() && this.getPassengers().isEmpty()
                    && tame.buildingbridges$getTemper() <= 2) {
                // Plain RMC: mount. Wake + un-sit first: startRiding returns false on sleeping
                // vehicles, and a sitting bear clips the player for one tick via positionRider.
                tame.buildingbridges$setOrderedToSit(false);
                if (this.isSleeping()) this.setSleeping(false);
                this.setSitting(false);
                player.startRiding(this, true);
            }
            return InteractionResult.SUCCESS;
        }

        // Everything else — native tempt/breed default (Animal.mobInteract).
        return super.mobInteract(player, hand);
    }

    // ================================================================
    //  Below: pre-existing plain-merge overrides that were ALREADY correctly scoped to the Bear
    //  target directly (never touched by the refmap bug — each is either a genuinely-inherited
    //  vanilla method Bear never overrides itself, trap-1 style, or a full behavioural
    //  replacement). Relocated here unchanged from NaturalistBearTamingMixin only because that
    //  mixin's OTHER methods now dispatch onto vanilla Mob for the redirect fix, and a class can
    //  only have one Mixin target — keeping these on Mob.class instead would have been actively
    //  dangerous: each overrides a method vanilla calls on EVERY Mob (setInLove/canAddPassenger/
    //  getControllingPassenger/doHurtTarget/getMaxAirSupply/travel), so hosting them on the
    //  shared ancestor would silently apply Bear-only logic (and Bear-only IBearTameCompanion
    //  casts, which would throw on a non-Bear instance) to every other mob in the game.
    // ================================================================

    // Blocks breeding for temper 3+ adults and for cubs (they grow instead).
    // Intercepts every path that calls setInLove — Naturalist's own goals included.
    @Override
    public void setInLove(Player player) {
        IBearTameCompanion tame = (IBearTameCompanion) (Object) this;
        if (!tame.buildingbridges$participating()) { super.setInLove(player); return; }
        if (this.isBaby() || tame.buildingbridges$getTemper() > 2) return;
        super.setInLove(player);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        IBearTameCompanion tame = (IBearTameCompanion) (Object) this;
        if (!tame.buildingbridges$participating()) return super.canAddPassenger(passenger);
        return this.getPassengers().isEmpty()
            && passenger instanceof Player player
            && tame.buildingbridges$isTame()
            && player.getUUID().equals(tame.buildingbridges$getOwnerUUID())
            && tame.buildingbridges$getTemper() <= 2; // temper 3 rejects riding
    }

    // Report the riding player as the controlling passenger so the client locks
    // camera/input to the bear and the server receives zza/xxa correctly.
    //
    // Bear does not declare getControllingPassenger() itself (it inherits Entity's
    // null-returning version) — an @Inject would fail at runtime (inherited-method
    // pitfall). Merging an override gives Bear its own declaration. Returning null when not
    // ridden matches Entity's default behaviour exactly.
    @Override
    public LivingEntity getControllingPassenger() {
        IBearTameCompanion tame = (IBearTameCompanion) (Object) this;
        if (!tame.buildingbridges$participating()) return null;
        Entity rider = this.getFirstPassenger();
        if (rider instanceof Player player && tame.buildingbridges$isTame()) {
            // Temper 1: full WASD control at all times.
            // Temper 2: semi-controllable — IS_STEER_COOP oscillates between cooperative
            //           and stubborn windows (server-driven, synced to client).
            int temper = tame.buildingbridges$getTemper();
            if (temper == 1) return player;
            if (temper == 2 && tame.buildingbridges$isSteerCooperative()) return player;
        }
        return null;
    }

    // Vehicle movement — mirrors vanilla Pig.travel() so the client can apply
    // keyboard input to the bear. In 1.20.1, vehicle movement is client-authoritative:
    // the client calls travel() when isControlledByLocalInstance() is true (which it
    // is, because getControllingPassenger() returns the local player), then sends the
    // vehicle's position to the server via ServerboundMoveVehiclePacket. Without this
    // override, the bear's own AI zza/xxa (always 0 while ridden) are used instead.
    @Override
    public void travel(Vec3 travelVector) {
        if (!((IBearTameCompanion) (Object) this).buildingbridges$participating()) {
            super.travel(travelVector);
            return;
        }
        LivingEntity passenger = this.getControllingPassenger();
        if (this.isVehicle() && passenger != null) {
            this.setYRot(passenger.getYRot());
            this.yRotO = this.getYRot();
            this.setXRot(passenger.getXRot() * 0.5F);
            this.setRot(this.getYRot(), this.getXRot());
            this.yBodyRot = this.getYRot();
            this.yHeadRot = this.yBodyRot;

            // Input scaling matches Alex's Mobs Grizzly Bear: strafe ×0.25, forward ×0.5.
            // Both species share MOVEMENT_SPEED=0.25 as the base attribute.
            float strafe  = passenger.xxa * 0.25F;
            float forward = passenger.zza * 0.5F;
            if (forward <= 0.0F) forward *= 0.5F; // backward = zza × 0.25 total

            this.setSpeed((float) this.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED));
            super.travel(new Vec3(strafe, travelVector.y, forward));
        } else {
            // In water during a hunt the SmoothSwimmingMoveControl drives movement through the
            // normal water-physics path here — no manual velocity override needed.
            super.travel(travelVector);
        }
    }

    // Bears are strong divers: give them twice the player's 300-tick air supply (600 ticks /
    // 30 s) so the fish-hunt goal has a generous breath window before it must surface. Plain
    // @Override merge — Bear inherits getMaxAirSupply() from Entity and doesn't declare its own.
    @Override
    public int getMaxAirSupply() {
        if (!((IBearTameCompanion) (Object) this).buildingbridges$participating()) return super.getMaxAirSupply();
        return 600;
    }

    // Plain @Override merge — Bear inherits doHurtTarget() from Mob and does not declare its own,
    // so an @Inject would fail at runtime (inherited-method pitfall). Merging gives Bear its own
    // declaration.
    //
    // The aiStep safety-net (setTarget → null) runs after the attack goal has already called
    // doHurtTarget(), so it cannot prevent the damage from landing. Intercepting here guarantees
    // no damage reaches the owner regardless of which goal set the target.
    //
    // The cub-protect window (owner struck a cub) is the ONE deliberate exception: while
    // cubProtectTicks > 0, super.doHurtTarget() is allowed through normally.
    @Override
    public boolean doHurtTarget(Entity target) {
        IBearTameCompanion tame = (IBearTameCompanion) (Object) this;
        if (!tame.buildingbridges$participating()) return super.doHurtTarget(target);
        if (tame.buildingbridges$isTame() && target instanceof Player player) {
            java.util.UUID ownerUUID = tame.buildingbridges$getOwnerUUID();
            if (ownerUUID != null
                    && ownerUUID.equals(player.getUUID())
                    && tame.buildingbridges$getCubProtectTicks() <= 0) {
                this.setTarget(null);
                return false;
            }
        }
        return super.doHurtTarget(target);
    }

    // ── GeckoLib animation predicates — NOT vanilla methods (Naturalist/GeckoLib-original,
    //    confirmed via javap: attackPredicate/predicate are not overrides of anything vanilla),
    //    so remap=false against the string-targeted Bear class already works correctly and needs
    //    no fix — relocated here unchanged only because they must live in a Bear-targeted mixin
    //    class (string method names "predicate"/"attackPredicate" only resolve against Bear).

    /**
     * At the water surface, only suppress animation when the bear is completely still.
     * When moving, walk cycles look like paddling and are far better than the
     * "sliding on ice" look that PlayState.STOP produces while the bear is in motion.
     */
    @Inject(
        method = "predicate(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/object/PlayState;",
        at = @At("HEAD"), cancellable = true, remap = false
    )
    private <E extends Bear> void buildingbridges$suppressSurfaceAnim(
            software.bernie.geckolib.core.animation.AnimationState<E> state,
            CallbackInfoReturnable<software.bernie.geckolib.core.object.PlayState> cir) {
        if (this.isInWater() && !this.isUnderWater()) {
            Vec3 vel = this.getDeltaMovement();
            if (vel.x * vel.x + vel.z * vel.z <= 0.0005D) {
                // Truly stationary at the surface — idle frame looks right, no slide.
                state.getController().forceAnimationReset();
                cir.setReturnValue(software.bernie.geckolib.core.object.PlayState.STOP);
            }
            // Moving → fall through to Naturalist's predicate (plays walk, looks like paddling)
        }
    }

    @Inject(method = "attackPredicate", at = @At("HEAD"), cancellable = true, remap = false)
    private <E extends Bear> void buildingbridges$grabAnim(
            software.bernie.geckolib.core.animation.AnimationState<E> state,
            CallbackInfoReturnable<software.bernie.geckolib.core.object.PlayState> cir) {
        IBearTameCompanion tame = (IBearTameCompanion) (Object) this;
        if (tame.buildingbridges$isGrabbing()) {
            state.getController().setAnimation(
                software.bernie.geckolib.core.animation.RawAnimation.begin()
                    .thenPlay("animation.sf_nba.bear.attack")
            );
            cir.setReturnValue(software.bernie.geckolib.core.object.PlayState.CONTINUE);
        }
    }
}
