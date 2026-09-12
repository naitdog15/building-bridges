package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.compat.IPlayerTrustBridge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Applied to Naturalist's {@code Alligator} via {@code NaturalistAlligatorBridgeMixin} — a
 * brand-new taming/ownership mechanic grafted from scratch, since Alligator has zero native
 * tame/owner infrastructure (it extends {@code NaturalistAnimal implements EggLayingAnimal}, not
 * {@code TamableAnimal}). Modeled on AM Crocodile's own imprint-on-hatch mechanism
 * ({@code BlockReptileEgg.randomTick} — nearest player within 20 blocks at hatch time is
 * unconditionally tamed, no RNG roll) for behavioural parity, per the user's explicit request
 * that tamed Alligators behave like tamed AM Crocodiles as much as possible.
 */
public interface INaturalistAlligatorBridge extends IPlayerTrustBridge {

    /** Search radius (blocks) for a candidate imprinter at the moment an egg finishes hatching — matches AM's own value exactly. */
    int IMPRINT_SEARCH_RADIUS = 20;

    boolean buildingbridges$isTame();

    void buildingbridges$imprintTame(Player tamer);

    @Nullable
    UUID buildingbridges$getOwnerUUID();

    boolean buildingbridges$isOrderedToSit();

    void buildingbridges$setOrderedToSit(boolean sitting);

    /** True if {@code player} owns this alligator. Delegates to {@code isTame() && owner UUID match} in the mixin. */
    @Override
    boolean buildingbridges$isTrustedPlayer(Player player);

    // ── Bridge methods for NaturalistAlligatorBridgeMixin's Mob-targeted half ───────────────────
    //
    // The synced state (BB_TAME/BB_OWNER_UUID/BB_SITTING) and this interface's implementation
    // stay on a mixin scoped to Alligator directly (never a shared vanilla class): Alligator's own
    // bridge and Bear's own IBearTameCompanion happen to share several method names
    // (buildingbridges$isTame/getOwnerUUID/isOrderedToSit/setOrderedToSit) — harmless while each
    // targeted its own separate third-party entity class, but once BOTH were forced onto the
    // shared Mob.class target (fixing the refmap bug), Mixin's method-merge silently dropped one
    // implementation in favour of the other ("Method overwrite conflict ... Skipping method" —
    // confirmed via an actual smoke-tested boot), silently breaking Alligator taming/ownership
    // whenever Bear's own mixin is also loaded (always, in this mod). These three bridge methods
    // let defineSynchedData/addAdditionalSaveData/readAdditionalSaveData — which DO need to stay
    // on Mob.class, since those are genuine vanilla overrides — reach the state without touching
    // the fields directly (which live in the Alligator-scoped class only).

    /** Server- and client-side: define the three synced accessors with their default values. */
    void buildingbridges$defineTameData();

    /** Write the tame/owner/sitting state to {@code tag}. */
    void buildingbridges$writeTameNbt(CompoundTag tag);

    /** Read the tame/owner/sitting state from {@code tag}. */
    void buildingbridges$readTameNbt(CompoundTag tag);
}
