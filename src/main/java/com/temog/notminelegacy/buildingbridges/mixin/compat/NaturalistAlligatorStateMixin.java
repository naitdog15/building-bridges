package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.NaturalistAlligatorToggle;
import com.starfish_studios.naturalist.common.entity.Alligator;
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

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * Holds Naturalist Alligator's tame/owner/sitting synced state and implements
 * {@link INaturalistAlligatorBridge} — split out of {@code NaturalistAlligatorBridgeMixin}
 * (which now dispatches its vanilla-override methods onto {@code Mob}) specifically to avoid a
 * method-name collision: {@code INaturalistAlligatorBridge} and Bear's own
 * {@code IBearTameCompanion} happen to share several method names
 * ({@code buildingbridges$isTame}/{@code getOwnerUUID}/{@code isOrderedToSit}/
 * {@code setOrderedToSit}) — harmless while each mixin targeted its own separate third-party
 * entity class, but once both were forced onto the shared {@code Mob.class} target (fixing the
 * refmap bug that this whole pass addresses), Mixin's method-merge silently dropped one
 * implementation ("Method overwrite conflict ... Skipping method" — confirmed via an actual
 * smoke-tested boot), silently breaking Alligator taming/ownership whenever Bear's mixin is also
 * loaded (always, in this mod).
 *
 * <p>Kept scoped to {@code Alligator} directly (a plain merge, not an {@code @Inject}) — these are
 * all our own original methods, not vanilla overrides, so they were never affected by the
 * refmap/SRG bug in the first place; only the {@code @Inject}-based vanilla-override methods
 * (defineSynchedData/registerGoals/addAdditionalSaveData/readAdditionalSaveData, still in
 * {@code NaturalistAlligatorBridgeMixin}) needed to move to {@code Mob.class}. Those reach this
 * class's state through the bridge methods on {@link INaturalistAlligatorBridge}
 * ({@code buildingbridges$defineTameData}/{@code writeTameNbt}/{@code readTameNbt}) rather than
 * touching the fields directly, since they now live in a different mixin class.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Alligator", remap = false)
public abstract class NaturalistAlligatorStateMixin extends Animal implements INaturalistAlligatorBridge {

    protected NaturalistAlligatorStateMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Unique private static EntityDataAccessor<Boolean> BB_TAME;
    @Unique private static EntityDataAccessor<Optional<UUID>> BB_OWNER_UUID;
    @Unique private static EntityDataAccessor<Boolean> BB_SITTING;

    static {
        BB_TAME = SynchedEntityData.defineId(Alligator.class, EntityDataSerializers.BOOLEAN);
        BB_OWNER_UUID = SynchedEntityData.defineId(Alligator.class, EntityDataSerializers.OPTIONAL_UUID);
        BB_SITTING = SynchedEntityData.defineId(Alligator.class, EntityDataSerializers.BOOLEAN);
    }

    @Override
    public void buildingbridges$defineTameData() {
        this.entityData.define(BB_TAME, false);
        this.entityData.define(BB_OWNER_UUID, Optional.empty());
        this.entityData.define(BB_SITTING, false);
    }

    @Override
    public void buildingbridges$writeTameNbt(CompoundTag tag) {
        tag.putBoolean("BB_AlligatorTame", this.entityData.get(BB_TAME));
        tag.putBoolean("BB_AlligatorSitting", this.entityData.get(BB_SITTING));
        Optional<UUID> owner = this.entityData.get(BB_OWNER_UUID);
        owner.ifPresent(uuid -> tag.putUUID("BB_AlligatorOwner", uuid));
    }

    @Override
    public void buildingbridges$readTameNbt(CompoundTag tag) {
        this.entityData.set(BB_TAME, tag.getBoolean("BB_AlligatorTame"));
        this.entityData.set(BB_SITTING, tag.getBoolean("BB_AlligatorSitting"));
        if (tag.hasUUID("BB_AlligatorOwner")) {
            this.entityData.set(BB_OWNER_UUID, Optional.of(tag.getUUID("BB_AlligatorOwner")));
        }
    }

    @Override
    public boolean buildingbridges$isTame() {
        return NaturalistAlligatorToggle.onMirrored() && this.entityData.get(BB_TAME);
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
        return NaturalistAlligatorToggle.onMirrored() && this.entityData.get(BB_SITTING);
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
