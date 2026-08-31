package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Applied to AM's EntityRaccoon via {@code AMRaccoonBridgeMixin} — the raccoon-side half of the
 * blue jay/raccoon "team bond" follow-up to FX-07e. The pairing itself (feed jay glow berries,
 * then feed a raccoon within the window) is untouched native AM logic; this only adds mutual
 * combat defense, a target leash, and a glow-berry pacify/trust layer on top, mirroring
 * {@code IAMBlueJayBridge}'s jay-side half.
 */
public interface IAMRaccoonBridge {

    /** Owner, or a player who has recently hand-fed glow berries — exempt from mutual-defense hostility. */
    boolean buildingbridges$isTrustedPlayer(Player player);

    /** Marks {@code player} as recently-fed (temporary trust window). */
    void buildingbridges$grantTrust(Player player);

    /** Called on the bonded partner: adopt {@code attacker} as target unless already fighting or attacker is trusted. */
    void buildingbridges$onAllyDamagedByAttacker(LivingEntity attacker);
}
