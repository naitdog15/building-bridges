package com.temog.notminelegacy.buildingbridges.events;

import com.github.alexthe666.alexsmobs.entity.EntityAlligatorSnappingTurtle;
import com.github.alexthe666.alexsmobs.entity.EntityAnaconda;
import com.github.alexthe666.alexsmobs.entity.EntityBananaSlug;
import com.github.alexthe666.alexsmobs.entity.EntityBlobfish;
import com.github.alexthe666.alexsmobs.entity.EntityCaiman;
import com.github.alexthe666.alexsmobs.entity.EntityCapuchinMonkey;
import com.github.alexthe666.alexsmobs.entity.EntityCombJelly;
import com.github.alexthe666.alexsmobs.entity.EntityCrimsonMosquito;
import com.github.alexthe666.alexsmobs.entity.EntityCrow;
import com.github.alexthe666.alexsmobs.entity.EntityDevilsHolePupfish;
import com.github.alexthe666.alexsmobs.entity.EntityFly;
import com.github.alexthe666.alexsmobs.entity.EntityFrilledShark;
import com.github.alexthe666.alexsmobs.entity.EntityGazelle;
import com.github.alexthe666.alexsmobs.entity.EntityKangaroo;
import com.github.alexthe666.alexsmobs.entity.EntityLeafcutterAnt;
import com.github.alexthe666.alexsmobs.entity.EntityLobster;
import com.github.alexthe666.alexsmobs.entity.EntityManedWolf;
import com.github.alexthe666.alexsmobs.entity.EntityMudskipper;
import com.github.alexthe666.alexsmobs.entity.EntityPlatypus;
import com.github.alexthe666.alexsmobs.entity.EntityPotoo;
import com.github.alexthe666.alexsmobs.entity.EntityRaccoon;
import com.github.alexthe666.alexsmobs.entity.EntityRainFrog;
import com.github.alexthe666.alexsmobs.entity.EntityRoadrunner;
import com.github.alexthe666.alexsmobs.entity.EntitySeagull;
import com.github.alexthe666.alexsmobs.entity.EntitySeal;
import com.github.alexthe666.alexsmobs.entity.EntityShoebill;
import com.github.alexthe666.alexsmobs.entity.EntitySkunk;
import com.github.alexthe666.alexsmobs.entity.EntitySugarGlider;
import com.github.alexthe666.alexsmobs.entity.EntityTasmanianDevil;
import com.github.alexthe666.alexsmobs.entity.EntityToucan;
import com.github.alexthe666.alexsmobs.entity.EntityTriops;
import com.github.alexthe666.alexsmobs.item.AMItemRegistry;
import com.github.alexthe666.alexsmobs.misc.AMTagRegistry;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCrowMobbingGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMTasmanianDevilHowlGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemFearAvoidGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemRepelGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemScavengeItemsGoal;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Attach site for the ecosystem-data-driven behaviour goals on Alex's Mobs entities
 * (2026-07-10 tag approval — repels, mobbing_targets, scavenge_items; 2026-07-12 fears/flee
 * consumer sweep — see {@link EcosystemFearAvoidGoal}).
 *
 * <p>Every goal added here reads its parameters live from {@code EcosystemLoader}, so each
 * goal no-ops via its own {@code canUse()} whenever the species' JSON lacks the relevant
 * section. Registered only when the {@code alexsmobs} modId is loaded (see
 * {@code BuildingBridges}). All goals are added server-side on join with per-goal dedup
 * guards (dimension travel re-fires this event on the same entity instance).
 */
public final class AMEcosystemBehaviorEvents {

    private AMEcosystemBehaviorEvents() {}

    // {@link EcosystemFearAvoidGoal} constructor tuning mirrors AMCatfishBridgeMixin's
    // AvoidEntityGoal — the first working fears consumer in the codebase — as the reference point.
    private static final double FEAR_MAX_DIST = 10.0D;
    private static final double FEAR_WALK_SPEED = 1.1D;
    private static final double FEAR_SPRINT_SPEED = 1.4D;

    public static void register() {
        MinecraftForge.EVENT_BUS.register(AMEcosystemBehaviorEvents.class);
    }

    /**
     * Attaches {@link EcosystemFearAvoidGoal} to {@code mob}'s goalSelector at {@code priority},
     * with the standard dedup guard (dimension travel re-fires {@link EntityJoinLevelEvent} on
     * the same entity instance). No-ops harmlessly for any mob whose spec has no {@code fears}
     * entries, no spec at all, or a non-flee {@code defense_response} — see that class's javadoc.
     */
    private static void attachFearGoal(PathfinderMob mob, int priority) {
        if (mob.goalSelector.getAvailableGoals().stream()
                .noneMatch(g -> g.getGoal() instanceof EcosystemFearAvoidGoal)) {
            mob.goalSelector.addGoal(priority,
                    new EcosystemFearAvoidGoal(mob, FEAR_MAX_DIST, FEAR_WALK_SPEED, FEAR_SPRINT_SPEED));
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();

        if (entity instanceof EntitySkunk skunk) {
            // sprayAt aiming is intentionally skipped (private field, no setter, no AT added) —
            // setSprayTime fires the whole native spray pipeline (pose, particles, sound) as an
            // undirected flavour cue while the goal does the actual target-clear + flee nudge.
            if (skunk.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemRepelGoal)) {
                skunk.goalSelector.addGoal(2, new EcosystemRepelGoal(skunk, 8.0D,
                        m -> skunk.setSprayTime(60 + skunk.getRandom().nextInt(60))));
            }

        } else if (entity instanceof EntityTasmanianDevil devil) {
            // Trigger-only goal: ANIMATION_HOWL's native scareMobsTime side-effect performs the
            // entire Monster-scope clear+nudge — nothing to reimplement.
            if (devil.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof AMTasmanianDevilHowlGoal)) {
                devil.goalSelector.addGoal(2, new AMTasmanianDevilHowlGoal(devil));
            }
            // Priority 0: native goalSelector is 0 Float, 1 MeleeAttackGoal, 2 Tempt/HowlGoal
            // (LOOK-only, doesn't compete), 3 RandomStroll, 4 Breed — strictly below MeleeAttack(1)
            // so an already-fighting devil can still be interrupted by an approaching wolf/eagle/
            // crocodilian/dropbear (fears). Ties with FloatGoal(0) harmlessly (different purpose).
            attachFearGoal(devil, 0);

        } else if (entity instanceof EntityCrow crow) {
            // Priority 5, NOT 4: equal priorities can never preempt a RUNNING goal
            // (WrappedGoal.canBeReplacedBy requires STRICTLY lower priority), so at 4 a crow
            // mid-mobbing-pass could not be interrupted by native AIScatter (priority 4)
            // fleeing a genuine predator. At 5 scatter strictly outranks a running mobbing
            // goal; the tie with AIAvoidPumpkins/BreedGoal (also 5) is benign — the mobbing
            // goal bails itself on isInLove(), and pumpkin avoidance losing a tie to an active
            // mobbing pass is cosmetic. goalSelector is public (inherited from Mob), same
            // access the NaturalistPredationEvents Bird/Dragonfly branches already rely on.
            if (crow.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof AMCrowMobbingGoal)) {
                crow.goalSelector.addGoal(5, new AMCrowMobbingGoal(crow));
            }
            // Priority 1: native goalSelector is 0 Float, 1 SitWhenOrdered, 2 CrowAIMelee,
            // 3 FollowOwner, 4 AIScatter/AIDepositChests — strictly below CrowAIMelee(2) so a
            // fighting/mobbing crow can still flee a fox/cat/ocelot (fears) closing in; ties
            // with SitWhenOrdered(1) harmlessly (only relevant while tamed-and-sitting).
            attachFearGoal(crow, 1);

        } else if (entity instanceof EntityBananaSlug slug) {
            if (slug.targetSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemScavengeItemsGoal)) {
                slug.targetSelector.addGoal(1, new EcosystemScavengeItemsGoal(slug, null, null));
            }
            // Priority 2: native goalSelector has no combat goal to preempt (a slug never fights);
            // strictly below WanderRanged(4) so it at least attempts to crawl off before a caiman
            // (its sole fears entry) reaches it — see banana_slug.json's own doc that this is
            // mostly cosmetic given the slug's crawl speed.
            attachFearGoal(slug, 2);

        } else if (entity instanceof EntityTriops triops) {
            // Priority 2 = below the native CreatureAITargetItems (targetSelector 1) registered
            // in EntityTriops.registerGoals(). The exclude predicate already removes both items
            // the native goal owns (carrot family + mosquito_larva), so this only ever claims
            // the delta item (rotten_flesh); the priority ordering is a belt-and-suspenders
            // tie-break, not the primary de-dup mechanism. Triops is a WaterAnimal, not an
            // Animal — triggers_breeding routes through its public fedCarrot flag instead of
            // setInLove, guarded on breedCooldown exactly like the native goal's onGetItem.
            if (triops.targetSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof EcosystemScavengeItemsGoal)) {
                triops.targetSelector.addGoal(2, new EcosystemScavengeItemsGoal(triops,
                        stack -> stack.is(AMTagRegistry.TRIOPS_BREEDABLES)
                                || stack.is(AMItemRegistry.MOSQUITO_LARVA.get()),
                        stack -> { if (triops.breedCooldown == 0) triops.fedCarrot = true; }));
            }
            // Priority 3: native goalSelector is 0 Breed, 1 LayEgg, 2 TryFindWater, 3 Panic,
            // 4 SwimBottom — alongside native Panic (same convention as AMCatfishBridgeMixin),
            // strictly below SwimBottom(4) so a triops actually swims off from catfish/
            // crocodile/alligator/caiman (fears) instead of only reacting once already hurt.
            attachFearGoal(triops, 3);

        } else if (entity instanceof EntityManedWolf wolf) {
            // Priority 2: strictly below the mixin-added MeleeAttackGoal (3,
            // AlexsMobsManedWolfPreyMixin) so a mid-hunt wolf can still be interrupted by an
            // approaching big cat/anaconda/caiman/wolf/bear (fears).
            attachFearGoal(wolf, 2);

        } else if (entity instanceof EntityMudskipper mudskipper) {
            // Priority 1: native goalSelector is 0 Sit, 1 FollowOwnerWater, 2 MudskipperAIAttack —
            // strictly below the native attack goal(2) so a mudskipper can flee its documented
            // predator roster instead of only reacting via the reactive spit-attack.
            attachFearGoal(mudskipper, 1);

        } else if (entity instanceof EntityCaiman caiman) {
            // Priority 1: native goalSelector is 0 Sit, 1 Mate/LayEgg, 2 CaimanAIMelee — strictly
            // below the native melee goal(2) so a caiman can flee an approaching tiger/anaconda
            // (fears) instead of only ever biting.
            attachFearGoal(caiman, 1);

        } else if (entity instanceof EntityCapuchinMonkey monkey) {
            // Priority 2: native goalSelector is 1 Float, 2 Sit, 3 CapuchinAIMelee/RangedAttack —
            // strictly below the melee/ranged goals(3) so a monkey's "main defence is flight"
            // (capuchin_monkey.json's own doc) actually engages against its predator roster.
            attachFearGoal(monkey, 2);

        } else if (entity instanceof EntityRoadrunner roadrunner) {
            // Priority 0: native goalSelector is 0 Float, 1 Panic/MeleeAttackGoal (tie) — strictly
            // below the native melee goal(1) so a roadrunner mid-rattlesnake-hunt can still be
            // interrupted by an approaching bear/wolf/fox/eagle (fears).
            attachFearGoal(roadrunner, 0);

        } else if (entity instanceof EntitySeagull seagull) {
            // Priority 2: native goalSelector is 0 Float, 3 Breed, 4 Tempt/MeleeAttackGoal
            // (mixin-added) — strictly below the melee goal(4) so a gull can flee an orca/
            // hammerhead shark/bald eagle/seal (fears) instead of floating obliviously beside one.
            attachFearGoal(seagull, 2);

        } else if (entity instanceof EntitySeal seal) {
            // Priority 3: native goalSelector is 0 Bask, 1 BreathAir, 2 Breed, 3 FindWater/
            // LeaveWater, 4 AnimalAIHerdPanic, 4/5 MeleeAttackGoal (native + mixin-added) — strictly
            // below both melee goals(4/5) so a seal can flee polar_bear/hammerhead_shark/
            // frilled_shark (the 3 of 4 fears entries the native orca-only AvoidEntityGoal misses).
            attachFearGoal(seal, 3);

        } else if (entity instanceof EntityShoebill shoebill) {
            // Priority 0: native goalSelector is 0 AnimalAIWadeSwimming, 1 ShoebillAIFish (the
            // fishing/hunting behaviour) — strictly below it so a shoebill actually disengages from
            // an approaching adult alligator/crocodile/caiman/bald_eagle (fears) instead of fishing
            // obliviously. EcosystemFearAvoidGoal's own juvenile-prey exclusion (see its javadoc)
            // keeps this from also fleeing the BABY crocodilians shoebill hunts via juvenile_prey.
            attachFearGoal(shoebill, 0);

        } else if (entity instanceof EntityBlobfish blobfish) {
            // Priority 2: native goalSelector is 1 TryFindWater, 2 PanicGoal, 3 SwimBottom —
            // alongside native Panic (matches AMCatfishBridgeMixin's convention), strictly below
            // SwimBottom(3). No predator currently hunts blobfish, but the fears list (catfish/
            // orca/hammerhead/frilled shark/giant squid) is now live the moment one does.
            attachFearGoal(blobfish, 2);

        } else if (entity instanceof EntityToucan toucan) {
            // Priority 2: native goalSelector is 0 Float, 1 Panic, 2 AIPlantTrees, 3 Breed,
            // 4 Tempt, 5 WanderIdle/MeleeAttackGoal(mixin) — strictly below all of the routine
            // goals(3+) so a toucan disengages from any of its 10 documented jungle predators.
            attachFearGoal(toucan, 2);

        } else if (entity instanceof EntityRainFrog rainFrog) {
            // Priority 2: native goalSelector is 0 Float, 1 Tempt, 2 Breed, 3 AvoidEntityGoal
            // (stale — hardcoded to AM's own EntityRattlesnake class, which is collision-suppressed
            // and almost never spawns), 5 AIBurrow, 6 WanderRanged. rain_frog.json's own fears list
            // already carries BOTH alexsmobs:rattlesnake and the canonical naturalist:rattlesnake
            // (plus the rest of its 11-entry predator roster), so this data-driven goal supersedes
            // the stale native one without needing a bespoke bridge mixin.
            attachFearGoal(rainFrog, 2);

        } else if (entity instanceof EntityPlatypus platypus) {
            // Priority 2: native goalSelector is 0 BreathAir, 1 FindWater/LeaveWater, 2 Mate/
            // LayEgg/Breed, 3 Panic/Tempt — strictly below the routine Tempt/dig/swim/stroll goals
            // (3+) so a platypus can flee its 11-entry crocodilian/wolf/fox/bear roster.
            attachFearGoal(platypus, 2);

        } else if (entity instanceof EntityPotoo potoo) {
            // Priority 2: native goalSelector is 0 Float, 1 Tempt, 2 Breed, 3 Panic, 4 AIPerch,
            // 5 AIMelee — strictly below the perch/melee goals(4/5) so a perched potoo actually
            // reacts to an approaching tiger/ocelot/anaconda/capuchin/snake (fears).
            attachFearGoal(potoo, 2);

        } else if (entity instanceof EntityRaccoon raccoon) {
            // Priority 3: native goalSelector is 0 Sit, 1 Breed, 2 RaccoonAIWash, 3 FollowOwner,
            // 4 Float, 5 LeapAtTarget, 6 MeleeAttackGoal — strictly below Leap(5)/Melee(6)/
            // LootChests(7)/WanderRanged(14) so a raccoon can flee wolves/big cats/bears/
            // crocodilians/bald_eagle instead of foraging obliviously.
            attachFearGoal(raccoon, 3);

        } else if (entity instanceof EntityFly fly) {
            // Priority 2: deliberately does NOT collide with the native AvoidEntityGoal<Spider>
            // (priority 3) — both are flee-type reactions so a tie would be harmless, but keeping
            // this one strictly ahead means a fly can also evade the 16 non-spider predators in its
            // fears list (naturalist:robin/alexsmobs:potoo among them — both already hunt flies via
            // their own live targetSelector goals elsewhere in this codebase) before contact.
            attachFearGoal(fly, 2);

        } else if (entity instanceof EntityFrilledShark shark) {
            // Priority 1: native goalSelector is 1 TryFindWater, 2 AIMelee (bottom-ambush attack) —
            // strictly below it so a frilled shark can flee an approaching orca (its sole fears
            // entry) instead of continuing its ambush.
            attachFearGoal(shark, 1);

        } else if (entity instanceof EntityGazelle gazelle) {
            // Priority 2: native goalSelector is 0 Float, 1 AnimalAIHerdPanic (hurt-reactive only,
            // requires getLastHurtByMob() != null), 2 Breed — strictly below WanderRanged(5)/
            // Tempt(4) so a gazelle gets proactive warning of a sighted lion/tiger/crocodile
            // (fears) instead of only fleeing after already taking a hit.
            attachFearGoal(gazelle, 2);

        } else if (entity instanceof EntityKangaroo kangaroo) {
            // Priority 0: native goalSelector is 0 Sit, 1 KangarooAIMelee (boxing attack) —
            // strictly below it so a kangaroo can flee its 14-entry predator roster instead of
            // boxing back.
            attachFearGoal(kangaroo, 0);

        } else if (entity instanceof EntityLeafcutterAnt ant) {
            // Priority 1: native goalSelector is 0 Float, 1 ReturnToHiveGoal, 2 MeleeAttackGoal —
            // strictly below the melee goal(2) so an ant can flee an anteater (its sole fears
            // entry, and the one that natively sweeps it up per the collision special-case).
            attachFearGoal(ant, 1);

        } else if (entity instanceof EntityLobster lobster) {
            // Priority 2: native goalSelector is 1 FindWater/LeaveWater, 3 BottomFeederAIWander —
            // strictly below it so a lobster can flee its 11-entry predator roster instead of only
            // reacting via the native HurtByTargetGoal snap-back once already struck.
            attachFearGoal(lobster, 2);

        } else if (entity instanceof EntitySugarGlider glider) {
            // Priority 2: native goalSelector is 0 Float, 1 Sit, 2 FollowOwner, 3 Tempt, 4 Breed,
            // 5 GlideGoal, 6 PanicGoal (hurt-reactive only) — strictly below Tempt/Breed/Glide/
            // WanderRanged so a glider gets a proactive reaction to a tasmanian_devil/maned_wolf/
            // cat/fox (fears) instead of only the generic post-damage native Panic.
            attachFearGoal(glider, 2);

        } else if (entity instanceof EntityCombJelly jelly) {
            // Priority 0: EntityCombJelly overrides no goalSelector entries at all (source-verified
            // — it only drifts procedurally in tick()), so any priority is free; this is the only
            // reaction of any kind the jelly will ever have to catfish/mimic_octopus (fears).
            attachFearGoal(jelly, 0);

        } else if (entity instanceof EntityDevilsHolePupfish pupfish) {
            // Priority 1: native goalSelector is 1 TryFindWater, 2 EatMoss, 3 ChaseGoal —
            // strictly below EatMoss(2)/Chase(3) so a pupfish gets a chance to swim away from a
            // shark/squid/catfish sharing its cave water before the 2-HP fish is struck.
            attachFearGoal(pupfish, 1);

        } else if (entity instanceof EntityAnaconda anaconda) {
            // Priority 1: native goalSelector is 1 AnimalAIPanicBaby (baby-only — a no-op slot for
            // adults), 2 AIMelee (constrict) — strictly below the constrict goal(2) so an anaconda
            // mid-strangle can still be interrupted by an approaching tiger/lion/bear/crocodilian.
            attachFearGoal(anaconda, 1);

        } else if (entity instanceof EntityCrimsonMosquito mosquito) {
            // Priority 1: native goalSelector is 0 Float(none actually — mosquito has no Float
            // goal), 2 FlyTowardsTarget/FlyAwayFromTarget (blood-drain pursuit/retreat), 3
            // RandomFlyGoal/AvoidEntityGoal<Triops>, 4 LookAtPlayerGoal, 5 RandomLookAroundGoal —
            // strictly below the blood-drain goals(2) so a mosquito mid-attack can still disengage
            // from an approaching frog (fears) instead of only reacting via its native
            // AvoidEntityGoal<Triops>. See crimson_mosquito.json's doc for the locomotion caveat
            // (flee only actually moves the mosquito while it's already mid-flight) and why this
            // is a one-way relationship (frog does not hunt this entity back — see
            // no_predation_note).
            attachFearGoal(mosquito, 1);

        } else if (entity instanceof EntityAlligatorSnappingTurtle turtle) {
            // Priority 0: native goalSelector is 1 MeleeAttackGoal (the ambush tongue-lure bite) —
            // strictly below it so an ambushing turtle can still withdraw from an approaching
            // alligator/crocodile/caiman/bear (fears).
            attachFearGoal(turtle, 0);
        }
    }
}
