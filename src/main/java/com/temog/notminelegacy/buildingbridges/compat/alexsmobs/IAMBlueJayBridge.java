package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Applied to AM's EntityBlueJay via {@code AMBlueJayBridgeMixin}.
 *
 * <p>Exposes the tame/owner/sit state grafted from Naturalist's {@code Bird} onto the canonical
 * AM blue jay (FX-07e) — the jay isn't a vanilla {@code TamableAnimal}, so this state and its
 * persistence are built from scratch on top of AM's plain {@code Animal}, the same way
 * {@code IBearTameCompanion} builds tame/owner/sit for Naturalist's (also plain-{@code Animal})
 * Bear.
 *
 * <p>Taming piggybacks on AM's existing seed-feed interaction (which already triggers the
 * singing/monster-glow easter egg) rather than adding a second gesture — see
 * {@code AMBlueJayBridgeMixin}'s {@code mobInteract} inject. Once tamed, the owner gets Bear's
 * same plain-RMC/shift-RMC convention: plain RMC mounts the jay on the shoulder (generic vanilla
 * {@code Player} shoulder-entity machinery — mirrors {@code Parrot.mobInteract}), shift-RMC
 * toggles sit ({@code AMBlueJaySitGoal}, which also drives the GeckoLib "sit" pose).
 */
public interface IAMBlueJayBridge {

    /** True once the seed-feed tame roll has landed. */
    boolean buildingbridges$isTamed();

    /** Server-side: tames the jay and assigns {@code owner} as its owner. */
    void buildingbridges$tame(UUID owner);

    @Nullable
    UUID buildingbridges$getOwnerUUID();

    /** True while the owner has ordered the jay to hold still (Shift+RMC toggle). */
    boolean buildingbridges$isOrderedToSit();

    void buildingbridges$setOrderedToSit(boolean sit);

    // ================================================================
    //  Raccoon team bond (FX-07e follow-up) — see AMBlueJayBridgeMixin's team-tick section
    //  and AMRaccoonBridgeMixin for the mirrored raccoon-side half.
    // ================================================================

    /** True while a "split" timer is active — the jay independently roams instead of following. */
    boolean buildingbridges$isSplitting();

    /** Starts (or extends) a split timer; never shortens one already running longer. Dismounts immediately. */
    void buildingbridges$startSplit(int ticks);

    /** Owner, or a player who has recently hand-fed glow berries — exempt from mutual-defense hostility. */
    boolean buildingbridges$isTrustedPlayer(Player player);

    /** Marks {@code player} as recently-fed (temporary trust window), independent of the pairing state. */
    void buildingbridges$grantTrust(Player player);

    /** Called on the bonded partner: adopt {@code attacker} as target unless already fighting or attacker is trusted. */
    void buildingbridges$onAllyDamagedByAttacker(LivingEntity attacker);
}
