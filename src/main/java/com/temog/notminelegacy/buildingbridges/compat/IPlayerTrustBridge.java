package com.temog.notminelegacy.buildingbridges.compat;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Shared, per-mob, per-player trust check: "does THIS specific mob instance trust THIS specific
 * player UUID". Used by adult animals to decide how to react to a player near their young.
 *
 * <p>This is a soft, read-only contract — it standardises the QUESTION, not the storage or the
 * rules behind the answer. Each bridge answers it from whatever state it already owns:
 * <ul>
 *   <li>{@code IRhinocerosBridge} delegates to AM's own per-rhino trusted-player list
 *       ({@code EntityRhinoceros.trusts(UUID)}).</li>
 *   <li>{@code IBearTameCompanion} derives it from the bear's existing tame/owner/temper state
 *       (tamed bears trust their owner; a temper 4+ bear trusts nobody) — no new storage, and
 *       critically no change to how temper itself is computed, locked, or modified.</li>
 * </ul>
 * Neither implementation introduces a generic multi-player trust list; if a future mob needs
 * one, it can back this same method with its own {@code Map<UUID, Boolean>} without changing
 * this contract or any caller.
 */
public interface IPlayerTrustBridge {

    /** True if {@code player} (by UUID) is trusted by this specific mob instance. */
    boolean buildingbridges$isTrustedPlayer(Player player);

    /**
     * True if {@code e} should be treated as a threat to this mob's young: either it's on the
     * species' {@code young_threats} list ({@code spec}, from the ecosystem JSON), or it's a
     * player this specific mob instance doesn't trust. Players can't be listed in the ecosystem
     * JSON — every player shares one {@code EntityType}, and trust is per-mob/per-UUID, not
     * per-species — so that half of the check is code, not data.
     */
    default boolean buildingbridges$isYoungThreat(LivingEntity e, EcosystemSpec spec) {
        if (e instanceof Player p) return !buildingbridges$isTrustedPlayer(p);
        return spec.isYoungThreat(e.getType());
    }
}
