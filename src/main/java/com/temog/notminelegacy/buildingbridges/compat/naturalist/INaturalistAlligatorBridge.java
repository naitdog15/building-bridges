package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.compat.IPlayerTrustBridge;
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
}
