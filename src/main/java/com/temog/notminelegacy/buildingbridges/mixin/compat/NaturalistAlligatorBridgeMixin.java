package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorOwnerDefenseGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorReturnToNestGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorSitGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.INaturalistAlligatorBridge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * Root mixin for Naturalist Alligator's brand-new taming/ownership bridge — see
 * {@link INaturalistAlligatorBridge} for the full rationale (modeled on AM Crocodile's own
 * imprint-on-hatch mechanism for behavioural parity; Alligator has zero native tame/owner
 * infrastructure of its own).
 *
 * <p>Registers the synced tame/owner/sitting state, the tamed-behaviour goal set (sit, owner
 * defense, return-to-nest), and NBT persistence. The actual imprint trigger lives in
 * {@code NaturalistAlligatorEggImprintMixin} (targets the egg block, not the entity); tamed
 * interact behaviour (sit toggle, meat-heal) lives in {@code NaturalistAlligatorTameInteractMixin}
 * (a dispatch mixin onto vanilla {@code Animal}, since Alligator itself never declares {@code
 * mobInteract}); the creeper/enderman/owner target veto lives in {@code
 * NaturalistAlligatorNestTargetVetoMixin} (a dispatch mixin onto vanilla {@code Mob}).
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Alligator")
public abstract class NaturalistAlligatorBridgeMixin extends Animal implements INaturalistAlligatorBridge {

    @Unique private static EntityDataAccessor<Boolean> BB_TAME;
    @Unique private static EntityDataAccessor<Optional<UUID>> BB_OWNER_UUID;
    @Unique private static EntityDataAccessor<Boolean> BB_SITTING;

    protected NaturalistAlligatorBridgeMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    // ================================================================
    //  0. Synced EDA — registered at Alligator class-load, same pattern as AMElephantBridgeMixin.
    // ================================================================

    @Inject(method = "<clinit>", at = @At("TAIL"), remap = false)
    private static void bb$registerAccessors(CallbackInfo ci) {
        BB_TAME = SynchedEntityData.defineId(Alligator.class, EntityDataSerializers.BOOLEAN);
        BB_OWNER_UUID = SynchedEntityData.defineId(Alligator.class, EntityDataSerializers.OPTIONAL_UUID);
        BB_SITTING = SynchedEntityData.defineId(Alligator.class, EntityDataSerializers.BOOLEAN);
    }

    @Inject(method = "defineSynchedData", at = @At("TAIL"), remap = false)
    private void bb$initData(CallbackInfo ci) {
        this.entityData.define(BB_TAME, false);
        this.entityData.define(BB_OWNER_UUID, Optional.empty());
        this.entityData.define(BB_SITTING, false);
    }

    // ================================================================
    //  1. Goal registration
    // ================================================================

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void bb$addTamingGoals(CallbackInfo ci) {
        Alligator self = (Alligator) (Object) this;
        this.goalSelector.addGoal(0, new AlligatorSitGoal(self));
        this.goalSelector.addGoal(5, new AlligatorReturnToNestGoal(self));
        this.targetSelector.addGoal(0, new AlligatorOwnerDefenseGoal(self));
    }

    // ================================================================
    //  2. Persistence
    // ================================================================

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"), remap = false)
    private void bb$writeTameState(CompoundTag tag, CallbackInfo ci) {
        tag.putBoolean("BB_AlligatorTame", this.entityData.get(BB_TAME));
        tag.putBoolean("BB_AlligatorSitting", this.entityData.get(BB_SITTING));
        Optional<UUID> owner = this.entityData.get(BB_OWNER_UUID);
        owner.ifPresent(uuid -> tag.putUUID("BB_AlligatorOwner", uuid));
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"), remap = false)
    private void bb$readTameState(CompoundTag tag, CallbackInfo ci) {
        this.entityData.set(BB_TAME, tag.getBoolean("BB_AlligatorTame"));
        this.entityData.set(BB_SITTING, tag.getBoolean("BB_AlligatorSitting"));
        if (tag.hasUUID("BB_AlligatorOwner")) {
            this.entityData.set(BB_OWNER_UUID, Optional.of(tag.getUUID("BB_AlligatorOwner")));
        }
    }

    // ================================================================
    //  N. INaturalistAlligatorBridge — interface implementation
    // ================================================================

    @Override
    public boolean buildingbridges$isTame() {
        return this.entityData.get(BB_TAME);
    }

    @Override
    public void buildingbridges$imprintTame(Player tamer) {
        this.entityData.set(BB_TAME, true);
        this.entityData.set(BB_OWNER_UUID, Optional.of(tamer.getUUID()));
        // Mirrors AM's own BlockReptileEgg imprint call, which also orders the freshly-tamed
        // baby to sit — keeps it near where it hatched rather than wandering off immediately.
        this.entityData.set(BB_SITTING, true);
    }

    @Override
    @Nullable
    public UUID buildingbridges$getOwnerUUID() {
        return this.entityData.get(BB_OWNER_UUID).orElse(null);
    }

    @Override
    public boolean buildingbridges$isOrderedToSit() {
        return this.entityData.get(BB_SITTING);
    }

    @Override
    public void buildingbridges$setOrderedToSit(boolean sitting) {
        this.entityData.set(BB_SITTING, sitting);
    }

    @Override
    public boolean buildingbridges$isTrustedPlayer(Player player) {
        if (!buildingbridges$isTame()) return false;
        UUID owner = buildingbridges$getOwnerUUID();
        return owner != null && owner.equals(player.getUUID());
    }
}
