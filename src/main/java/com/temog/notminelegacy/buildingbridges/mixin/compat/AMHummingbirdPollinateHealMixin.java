package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityHummingbird;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Realizes {@code herbivore_food_targets.heal_amount} for {@code alexsmobs:hummingbird}
 * (data/buildingbridges/ecosystem/hummingbird.json) without standing up a second flower-visiting
 * goal alongside AM's own {@code HummingbirdAIPollinate}.
 *
 * <p>The recon digest for this capability found the overlap here is too strong for the usual
 * {@code AMElephantEcosystemForageGoal}-style consumer: {@code HummingbirdAIPollinate} already
 * fully owns {@code #minecraft:flowers} targeting end-to-end (its own 200-tick cooldown, its own
 * crop-specific bonemeal side effect on every 4th visit), and that 200-tick cooldown is an exact
 * match for the JSON's {@code cooldown_ticks}. A second {@code MoveToBlockGoal} re-targeting the
 * same tag would either be starved by the native goal (registered at a lower priority number) or
 * fight it for the {@code MOVE} flag (registered higher) for zero net-new behaviour — the JSON's
 * {@code heal_amount} is the ONLY field here with no native equivalent (native {@code pollinate()}
 * never calls {@code heal()}).
 *
 * <p>So instead of the {@code EntityJoinLevelEvent}-attached-goal shape used elsewhere in this
 * capability (see {@code NaturalistPredationEvents} for that pattern), this mixin injects directly
 * into the native goal's own private {@code pollinate()} method — a class mixin (not an interface
 * mixin; {@code @Inject} does not work there) targeting a top-level, non-nested class, so neither
 * of the repo's usual Mixin 0.8.5 pitfalls apply. Because {@code HummingbirdAIPollinate} declares
 * {@code pollinate()} itself (not inherited), the {@code @Shadow}'d {@code bird} field it also
 * declares directly resolves fine without a refmap.
 *
 * <p>Guarded on {@code alexsmobs} only in {@code BuildingBridgesMixinPlugin} — Naturalist has no
 * hummingbird, so no cross-mod check is needed.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.ai.HummingbirdAIPollinate", remap = false)
public abstract class AMHummingbirdPollinateHealMixin {

    private static final ResourceLocation HUMMINGBIRD_TYPE_ID = new ResourceLocation("alexsmobs", "hummingbird");

    @Shadow(remap = false)
    private EntityHummingbird bird;

    /**
     * TAIL, not HEAD: the native body already updated {@code pollinateCooldown} and the
     * bonemeal-on-4th-visit counter by the time this runs, so a datapack reload that zeroes out
     * {@code heal_amount} (or removes the section) simply stops healing on the very next visit —
     * nothing here needs to react to or precede the native side effects, only add to them.
     */
    @Inject(method = "pollinate", at = @At("TAIL"), remap = false)
    private void buildingbridges$healOnPollinate(CallbackInfo ci) {
        // Re-fetched every call (never cached) so a datapack reload takes effect on the very
        // next flower visit, matching the re-fetch-per-call convention used by every other
        // EcosystemLoader consumer in this module.
        EcosystemSpec spec = EcosystemLoader.get(HUMMINGBIRD_TYPE_ID);
        EcosystemSpec.HerbivoreFoodTargets targets = spec != null ? spec.herbivoreFoodTargets : null;
        if (targets != null && targets.healAmount > 0.0F) {
            bird.heal(targets.healAmount);
        }
    }
}
