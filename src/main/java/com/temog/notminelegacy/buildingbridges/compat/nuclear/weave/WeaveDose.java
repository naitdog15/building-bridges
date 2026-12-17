package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.CreateNuclearHooks;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The weave's way of giving radiation. {@link #canReceive} is the merge's receiver rule with the weave's own creative
 * switch (the merge's value is only set when Enlightend is present), and {@link #contagion} is the one door every
 * weave dose goes through, so the dose ledger Create Nuclear's native contagion lacks is shared with the merge.
 */
public final class WeaveDose {
    /** Where a dose comes from. Veyrite-sourced doses are the only ones Veyrite armour attunes against. */
    public enum Source { VEYRITE, OTHER }

    private static final TagKey<EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("forge", "immune_to_radiation"));

    private WeaveDose() {}

    /** Same rules as the merge: alive, not immune, past Create Nuclear's own gate, and no spectator or immune creative player. */
    public static boolean canReceive(LivingEntity target) {
        if (!WeaveGate.active() || !target.isAlive() || target.getType().is(IMMUNE)
                || !CreateNuclearHooks.canBeIrradiated(target)) {
            return false;
        }
        return !(target instanceof Player player) || !(player.isSpectator() || (player.isCreative() && WeaveGate.creativeImmune()));
    }

    /** Gives a contagion dose when the target can receive it. Returns true when a dose was handed to Create Nuclear. */
    public static boolean contagion(LivingEntity target, double dose, int ticks, Source source) {
        if (dose <= 0.0D || ticks <= 0 || !canReceive(target)) {
            return false;
        }
        double given = attune(target, dose, source);
        if (given <= 0.0D) {
            return false;
        }
        CreateNuclearHooks.contagion(target, given, ticks);
        return true;
    }

    /** Veyrite armour attunement: a Veyrite-sourced dose is cut by 25% per worn Veyrite piece, at most 60% (a full set takes 40%). */
    private static double attune(LivingEntity target, double dose, Source source) {
        if (source != Source.VEYRITE || !WeaveGate.gearAttunement()) {
            return dose;
        }
        return dose * (1.0D - Math.min(0.60D, 0.25D * VeyriteGear.wornPieces(target)));
    }
}
