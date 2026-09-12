package com.temog.notminelegacy.buildingbridges.mixin.compat;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Swaps Naturalist Alligator's land-oriented {@code MMPathNavigatorGround} for vanilla's own
 * {@link AmphibiousPathNavigation} (real water-column pathfinding — see
 * {@code NaturalistAlligatorSwimMixin}'s own javadoc for the full rationale).
 *
 * <p>This is a plain merged override, deliberately NOT an {@code @Inject} onto a shared vanilla
 * ancestor: confirmed via bytecode (javap against both the raw and officially-mapped Naturalist
 * jars) that {@code Alligator.createNavigation(Level)} never calls
 * {@code super.createNavigation(...)} at all — it unconditionally constructs
 * {@code MMPathNavigatorGround} directly — so an inject on {@code Mob}/{@code Animal} would
 * simply never fire for Alligator instances (Alligator's own control flow never reaches it).
 *
 * <p>A plain merge targeting Alligator directly sidesteps this: Mixin doesn't need to locate an
 * EXISTING method by name here (that's what needs refmap translation and is broken for
 * third-party classes) — it just adds a fresh method under the literal name
 * "createNavigation", which becomes the effective override via normal JVM dispatch regardless of
 * what SRG name Alligator's own (now-orphaned) native implementation carries in the raw jar. Same
 * technique this codebase already uses for {@code canBeAffected}/{@code canMate} in
 * {@code NaturalistSnakeCockroachPredationMixin} and {@code getControllingPassenger} in
 * {@code NaturalistBearTamingMixin}. Deliberately scoped to the Alligator target only (not a
 * shared vanilla class) so it can never shadow another mob's own createNavigation.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Alligator", remap = false)
public abstract class NaturalistAlligatorNavigationMixin extends Mob {

    protected NaturalistAlligatorNavigationMixin(net.minecraft.world.entity.EntityType<? extends Mob> entityType, Level level) {
        super(entityType, level);
    }

    @Override
    public PathNavigation createNavigation(Level level) {
        return new AmphibiousPathNavigation(this, level);
    }
}
