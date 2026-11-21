package com.temog.notminelegacy.buildingbridges.events;

import com.starfish_studios.naturalist.common.entity.Bass;
import com.starfish_studios.naturalist.common.entity.Bird;
import com.starfish_studios.naturalist.common.entity.Boar;
import com.starfish_studios.naturalist.common.entity.Butterfly;
import com.starfish_studios.naturalist.common.entity.Duck;
import com.starfish_studios.naturalist.common.entity.Giraffe;
import com.starfish_studios.naturalist.common.entity.Hippo;
import com.starfish_studios.naturalist.common.entity.Lion;
import com.starfish_studios.naturalist.common.entity.Lizard;
import com.starfish_studios.naturalist.common.entity.Snail;
import com.starfish_studios.naturalist.common.entity.Zebra;
import com.starfish_studios.naturalist.core.registry.NaturalistSoundEvents;
import com.temog.notminelegacy.buildingbridges.compat.capybara.CapybaraSnoutBridge;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemDefensiveKickGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemFearAvoidGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemNonDestructiveForageGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemScavengeDisplaceGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemScavengeItemsGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemThreatTargetGoal;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Attach site for the ecosystem-data-driven behaviour goals on Naturalist entities
 * (2026-07-10 tag approval — defensive_kick, scavenge_targets, scavenge_items,
 * object-form threats conditions, non-destructive herbivore_food_targets; 2026-07-12 —
 * {@link EcosystemFearAvoidGoal} attached to Zebra/Bird/Butterfly/Bass/Boar/Lizard/Snail so
 * each species' own declared {@code fears} actually drives a flee reaction).
 *
 * <p>Every goal added here reads its parameters live from {@code EcosystemLoader}, so each
 * goal no-ops via its own {@code canUse()} whenever the species' JSON lacks the relevant
 * section — species selection is the data, not this class. Registered only when the
 * {@code naturalist} modId is loaded (see {@code BuildingBridges}), mirroring
 * {@link NaturalistPredationEvents}. All goals are added server-side on join with per-goal
 * dedup guards (dimension travel re-fires this event on the same entity instance).
 */
public final class NaturalistEcosystemBehaviorEvents {

    private NaturalistEcosystemBehaviorEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NaturalistEcosystemBehaviorEvents.class);
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();

        if (entity instanceof Zebra zebra) {
            // Priority 2, no flags (kick-while-fleeing) — digest-verified free of MOVE contention.
            // makeMad() is public on AbstractHorse: free rear-up + angry-sound cue on each kick.
            if (zebra.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemDefensiveKickGoal)) {
                zebra.goalSelector.addGoal(2, new EcosystemDefensiveKickGoal(zebra, zebra::makeMad));
            }
            // Priority 4 ties with native ZebraAvoidPlayersGoal (also 4, player-only) and sits
            // strictly ahead of FollowParentGoal(5)/WaterAvoidingRandomStrollGoal(6), so a real
            // predator (e.g. naturalist:lion — zebra.json's fears) can interrupt grazing/wander
            // instead of only ever reacting via the melee kick or post-hit PanicGoal.
            if (zebra.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemFearAvoidGoal)) {
                zebra.goalSelector.addGoal(4, new EcosystemFearAvoidGoal(zebra, 10.0D, 1.1D, 1.4D));
            }

        } else if (entity instanceof Giraffe giraffe) {
            // No native rear/anger cue exists on Giraffe (NaturalistAnimal adds nothing) — the
            // kick is intentionally poseless rather than fabricating an animation.
            if (giraffe.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemDefensiveKickGoal)) {
                giraffe.goalSelector.addGoal(2, new EcosystemDefensiveKickGoal(giraffe, null));
            }
            // Priority 5 shares the native WaterAvoidingRandomStrollGoal slot — Giraffe's 0-7 are
            // all occupied, so any addition must double up; native registers first (constructor)
            // and keeps tie precedence, the AMElephantEcosystemForageGoal convention. Reach 3.5
            // covers the tall neck browsing canopy leaves.
            if (giraffe.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemNonDestructiveForageGoal)) {
                giraffe.goalSelector.addGoal(5, new EcosystemNonDestructiveForageGoal(
                        giraffe, 1.0D, 16, 4, 3.5D, SoundEvents.HORSE_EAT, null));
            }

        } else if (entity instanceof Lion lion) {
            // LION_ROAR is a borrowed-but-orphaned native asset (Lion's own LionPreyGoal that
            // used it is dead code, never added in registerGoals()) — not a live native hook.
            if (lion.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemScavengeDisplaceGoal)) {
                lion.goalSelector.addGoal(2, new EcosystemScavengeDisplaceGoal(lion,
                        () -> lion.playSound(NaturalistSoundEvents.LION_ROAR.get(), 1.0F, lion.getVoicePitch())));
            }

        } else if (entity instanceof Snail snail) {
            // targetSelector slot 1 is free (Snail registers no targetSelector goals at all);
            // sits beside AM's own CreatureAITargetItems convention of item goals living there.
            if (snail.targetSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemScavengeItemsGoal)) {
                snail.targetSelector.addGoal(1, new EcosystemScavengeItemsGoal(snail, null, null));
            }
            // goalSelector priority 1 ties with EggLayingBreedGoal/LayEggGoal (also 1) and sits
            // strictly ahead of SnailStrollGoal(2), so a raccoon/maned_wolf (both hardcoded
            // hunters of Snail.class) can interrupt the stroll — snail.json's fears otherwise had
            // no consumer beyond HidingAnimal's player-only canHide().
            if (snail.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemFearAvoidGoal)) {
                snail.goalSelector.addGoal(1, new EcosystemFearAvoidGoal(snail, 10.0D, 1.1D, 1.4D));
            }

        } else if (entity instanceof Hippo hippo) {
            // Priority 3 sits after native BabyHurtByTargetGoal (1) and the player-in-water
            // territorial goal (2), so the data-driven crocodilian aggro never preempts either.
            if (hippo.targetSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemThreatTargetGoal)) {
                hippo.targetSelector.addGoal(3, new EcosystemThreatTargetGoal(hippo, 16));
            }

        } else if (entity instanceof Duck duck) {
            // Priority 5 shares the native RandomSwimmingGoal slot (Duck's 0-8 are all occupied);
            // native keeps tie precedence. Reach 2.0 lets the duck dabble at a lily pad /
            // seagrass from the adjacent water block; vertical 3 covers pond-floor seagrass
            // below a surface-swimming duck.
            if (duck.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemNonDestructiveForageGoal)) {
                duck.goalSelector.addGoal(5, new EcosystemNonDestructiveForageGoal(
                        duck, 1.0D, 12, 3, 2.0D, SoundEvents.GENERIC_EAT, null));
            }
            // Ducklings perch on a capybara's snout now and then (capybara_uam's own goal; its size gate keeps adult
            // ducks off). Priority 3 so it can take over from Added Sugar's DucklingTrainGoal (4), which otherwise runs
            // whenever an adult duck is near; the perch goal's own rare roll keeps the train the normal case.
            CapybaraSnoutBridge.addPerchGoal(duck, 3);

        } else if (entity instanceof Bird bird) {
            // Kept as its own branch (NOT merged into NaturalistPredationEvents' Bird branch):
            // that branch early-returns on its InsectPeckGoal dedup check, which would starve
            // this goal on worlds upgraded mid-save.
            // Priority 4 sits below native AvoidEntityGoal (2), SitWhenOrderedToGoal (3), and
            // FollowOwnerGoal (3) — all of which can then correctly interrupt a running forage.
            // The tie with native BirdWanderGoal (also 4) is harmless; native keeps
            // cold-start precedence per the codebase convention (see elephant/giraffe forage
            // goals). SPECIES SELECTION IS THE SPEC GATE, NOT CODE: Bird also backs
            // naturalist:bluejay, which has no non-destructive herbivore_food_targets spec, so
            // the goal's canUse() excludes it by data; adding a bluejay ecosystem file later
            // flips it on with zero code changes. PARROT_EAT is the only vanilla eat sound
            // recorded from a small perching bird's beak — the dry seed-crack reads correctly
            // for the granivores.
            if (bird.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemNonDestructiveForageGoal)) {
                bird.goalSelector.addGoal(4, new EcosystemNonDestructiveForageGoal(
                        bird, 1.0D, 12, 6, 1.5D, SoundEvents.PARROT_EAT, null));
            }
            // Priority 2 ties with native BirdAvoidEntityGoal<Player> (also 2, player-only —
            // reassessTameGoals, untamed birds only) and sits strictly ahead of both
            // FollowOwnerGoal/SitWhenOrderedToGoal(3) and the forage goal above(4), so a real
            // predator (snake/bald_eagle/crow/cat/ocelot/fox/raccoon/dropbear — canary/cardinal/
            // robin/sparrow.json's fears) can interrupt pecking/wandering instead of the songbird
            // only ever fleeing players. Covers every Bird-backed species at once (species
            // selection is each one's own ecosystem spec, not this branch).
            if (bird.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemFearAvoidGoal)) {
                bird.goalSelector.addGoal(2, new EcosystemFearAvoidGoal(bird, 10.0D, 1.1D, 1.4D));
            }

        } else if (entity instanceof Butterfly butterfly) {
            // Priority 3 ties with native FollowParentGoal (baby-only, rarely contends) and sits
            // strictly ahead of ButterflyGrowCropGoal(4)/ButterflyPollinateGoal(5)/
            // FlyingWanderGoal(6), so a dragonfly/songbird/lizard/frog (butterfly.json's fears)
            // can interrupt foraging/wandering. Butterfly has no native predator-avoid goal at
            // all (only Breed/Tempt/FollowParent/forage/wander/Float).
            if (butterfly.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemFearAvoidGoal)) {
                butterfly.goalSelector.addGoal(3, new EcosystemFearAvoidGoal(butterfly, 10.0D, 1.1D, 1.4D));
            }

        } else if (entity instanceof Bass bass) {
            // AbstractSchoolingFish inherits AbstractFish's registerGoals: PanicGoal(0),
            // AvoidEntityGoal<Player>(2), FishSwimGoal(4). Priority 2 ties with the native
            // player-avoid and sits strictly ahead of FishSwimGoal(4), so bass.json's fears
            // (bald_eagle/seagull/shoebill/alligator/seal — all live hardcoded predators of
            // Bass.class) can actually make a bass flee instead of only swimming aimlessly.
            if (bass.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemFearAvoidGoal)) {
                bass.goalSelector.addGoal(2, new EcosystemFearAvoidGoal(bass, 10.0D, 1.1D, 1.4D));
            }

        } else if (entity instanceof Boar boar) {
            // Priority 3 ties with native BoarAvoidPlayerGoal (also 3, player-only) and sits
            // strictly ahead of BoarMeleeAttackGoal(4)/BabyPanicGoal(5)/FollowParentGoal(6)/
            // WaterAvoidingRandomStrollGoal(7), so a real predator (anaconda/komodo_dragon/
            // tiger/snow_leopard/lion — boar.json's fears) can interrupt grazing/melee instead of
            // the boar only ever fleeing players.
            if (boar.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemFearAvoidGoal)) {
                boar.goalSelector.addGoal(3, new EcosystemFearAvoidGoal(boar, 10.0D, 1.1D, 1.4D));
            }

        } else if (entity instanceof Lizard lizard) {
            // Priority 4 ties with native LizardAvoidEntityGoal<Player> (reassessTameGoals, also
            // 4, untamed-only, player-only) and sits strictly ahead of FollowOwnerGoal(6)/
            // WaterAvoidingRandomStrollGoal(8), so a snake/komodo_dragon/roadrunner/bald_eagle/
            // cat (lizard.json's fears) can interrupt wandering instead of the lizard only ever
            // fleeing players.
            if (lizard.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemFearAvoidGoal)) {
                lizard.goalSelector.addGoal(4, new EcosystemFearAvoidGoal(lizard, 10.0D, 1.1D, 1.4D));
            }
        }
    }
}
