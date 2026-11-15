package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorSleepSupport;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.GiraffeSleepSupport;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemSleepGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.sleep.CacSleepSync;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Attach site of the BB sleep cycle (FX-33 {@link EcosystemSleepGoal}) on the Naturalist mobs that ship an
 * unused sleep clip but never sleep: {@code naturalist:deer} ({@code deer.rest}) and {@code naturalist:lizard}
 * ({@code lizard.sleep}) (wave B1), and {@code naturalist:duck} ({@code duck.sit}), {@code naturalist:boar} and
 * {@code naturalist:hippo} (BB-authored clips) (wave 2), and {@code naturalist:alligator} (BB-authored clips, wave
 * 3b/3c), and {@code naturalist:giraffe} (BB-authored clips, wave 3d). The mobs are identified by registry id; the only
 * Naturalist classes reached are through {@code AlligatorSleepSupport} and {@code GiraffeSleepSupport} (their
 * {@code speciesBusy}), each loaded lazily on the first alligator / giraffe. Registered
 * only when {@code naturalist} is loaded (see {@code BuildingBridges}).
 *
 * <p>Same structure as {@link CrittersEcosystemBehaviorEvents}: one goal per id at a priority read from the
 * class's own {@code registerGoals} (javap of naturalist-5.0pre4, matches the dev tree), a dedup guard, and the
 * goal re-reads its profile and config at every decision boundary (so it is attached even when the mob is in
 * {@code disabledMobs}). Tamed mobs are refused by the goal itself ({@code EcosystemTameGuard} + vanilla
 * {@code isTame}/{@code isOrderedToSit}). Pre-emption by Naturalist's own panic / avoid / follow goals counts as a
 * wake (wake sound, wake lock): {@code preemptCountsAsWake = true}.
 *
 * <p>Priorities (strictly ahead of wander and look, behind panic / breed / tempt / avoid / follow):
 * <ul>
 *   <li>deer: Float0, BigPanic1, Breed2, Tempt3, AvoidEntity&lt;Player|Monster|predators&gt;4, FollowParent5,
 *       EatBlock6, WaterAvoidingRandomStroll7, LookAtPlayer8, RandomLookAround9. Sleep = 6 (ties EatBlock, which
 *       shares MOVE/LOOK/JUMP, so neither pre-empts the other; the graze is short).</li>
 *   <li>lizard: Float1, SitWhenOrderedTo2, LizardTempt3, LizardAvoidEntity&lt;Player&gt;4 (untamed), BB
 *       EcosystemFearAvoid4, BB cockroach MeleeAttack5, FollowOwner6, WaterAvoidingRandomStroll8, LookAtPlayer9,
 *       RandomLookAround10. Sleep = 7 (free slot).</li>
 *   <li>boar (wave 2): Float0, Breed1, Tempt2, BoarAvoidPlayer&lt;16&gt;3 (only while NOT aggro, i.e. health at or below
 *       half), BB EcosystemFearAvoid3, BoarMeleeAttack4, BabyPanic5, FollowParent6, WaterAvoidingRandomStroll7,
 *       LookAtPlayer8, RandomLookAround9. Sleep = 6 (ties the baby-only FollowParent).</li>
 *   <li>hippo (wave 2): SmoothFloat0 (JUMP), Breed1, Tempt2, HippoAttackBoats3 (MOVE/LOOK/TARGET, boats within 8),
 *       MeleeAttack4, BabyPanic5, DistancedFollowParent6, RandomSwimming7, LookAtPlayer8, RandomLookAround9.
 *       Sleep = 6 (ties the baby-only follow goal, ahead of the swim wander).</li>
 *   <li>duck (wave 2): Float0 (JUMP), Panic1, Breed2, Tempt3, FollowParent4, RandomSwimming5, BB
 *       EcosystemNonDestructiveForage5, RandomStroll6, LookAtPlayer7, RandomLookAround8. Sleep = 4 (ties the
 *       baby-only FollowParent, ahead of every wander and the dabble).</li>
 *   <li>alligator (wave 3b/3c; native list javap 5.0pre4, then BB's own goals): BB AlligatorSit0 (tamed),
 *       BB CrocodilianFlee0 (armed only after a grip ejection), BB GripHold0 (victim held), EggLayingBreed1, LayEgg1,
 *       CloseMeleeAttack2, BabyPanic3, FollowParent4, RandomSwimming5, RandomStroll5, BB AlligatorReturnToNest5,
 *       LookAtPlayer6, BB AlligatorBask6 (MOVE), RandomLookAround7; Naturalist's FloatGoal0 is removed by BB. Sleep = 4
 *       (ties the baby-only FollowParent; ahead of every wander, the nest-return walk and the bask, which therefore never
 *       starts while asleep). speciesBusy = {@code AlligatorSleepSupport.busy} (hatchling, BB-tamed / sitting, egg,
 *       gripping, water deeper than 0.5). Target acquisition is held off while asleep by
 *       {@code NaturalistAlligatorSleepTargetGateMixin} ({@link #isBbAsleepAlligator}).</li>
 *   <li>giraffe (wave 3d; native list javap 5.0pre4, then BB's own goals): Float0, BigPanic1, Breed2, BB
 *       EcosystemDefensiveKick2 (no flags: a reflex kick at a feared mob in reach, runs alongside anything), Tempt3,
 *       FollowParent4, WaterAvoidingRandomStroll5, BB EcosystemNonDestructiveForage5 (browse, MOVE/JUMP),
 *       LookAtPlayer6, RandomLookAround7. Sleep = 4 (ties the baby-only FollowParent; ahead of the stroll, the browse
 *       and the look goals). speciesBusy = {@code GiraffeSleepSupport.busy} (calf, Naturalist-tamed i.e.
 *       TameTicks &gt; 0, ridden or riding). No targetSelector goals exist on the giraffe (Naturalist adds none, BB
 *       adds none), so no target gate is needed.</li>
 * </ul>
 *
 * <p>Wave 2 water rule: duck and hippo carry a priority-0 float goal that shares the sleep goal's JUMP flag and
 * pre-empts it whenever {@code isInWater() && getFluidHeight(WATER) > getFluidJumpThreshold()} (vanilla FloatGoal /
 * Naturalist SmoothFloatGoal canUse). The duck therefore sleeps on land only (profile {@code water_mode land}); the
 * hippo ({@code water_mode either}) gets that exact float condition as {@code speciesBusy}, so it never starts a nap
 * where it would float and wakes cleanly if it drifts deeper: it rests on the bank or in water up to about one block
 * deep (adult jump threshold 1.0).
 *
 * <p>Babies: a fawn, piglet, hippo calf or duckling never gets the BB sleep (speciesBusy = isBaby). Its rig ({@code fawn.geo.json}) differs from
 * the adult deer, so {@code deer.rest} would bury it in the ground, and it follows its mother (FollowParent5).
 * Lizards have no babies (Naturalist {@code getBreedOffspring} returns null).
 *
 * <p>No stale-state clear on join: the deer has no native sleep state at all, and the lizard's visual is the
 * vanilla sitting pose, which {@code TamableAnimal.readAdditionalSaveData} rebuilds from the saved
 * {@code Sitting} (orderedToSit) flag, so a wild lizard saved mid-nap reloads awake.
 */
public final class NaturalistSleepBehaviorEvents {

    private static final String NAT = "naturalist";
    private static final ResourceLocation DEER = new ResourceLocation(NAT, "deer");
    private static final ResourceLocation LIZARD = new ResourceLocation(NAT, "lizard");
    // wave 2
    private static final ResourceLocation BOAR = new ResourceLocation(NAT, "boar");
    private static final ResourceLocation HIPPO = new ResourceLocation(NAT, "hippo");
    private static final ResourceLocation DUCK = new ResourceLocation(NAT, "duck");
    // wave 3b/3c
    private static final ResourceLocation ALLIGATOR = new ResourceLocation(NAT, "alligator");
    // wave 3d
    private static final ResourceLocation GIRAFFE = new ResourceLocation(NAT, "giraffe");

    /** Sleep goal priority per id (see the class comment for the native goal lists). */
    private static final Map<ResourceLocation, Integer> SLEEP_PRIORITY = Map.of(
            DEER, 6,
            LIZARD, 7,
            // wave 2
            BOAR, 6,
            HIPPO, 6,
            DUCK, 4,
            // wave 3b/3c
            ALLIGATOR, 4,
            // wave 3d
            GIRAFFE, 4);

    /** Ids whose babies never get the BB sleep (rig mismatch of the clip; follow-parent). */
    private static final Set<ResourceLocation> ADULTS_ONLY = Set.of(DEER, BOAR, HIPPO, DUCK);

    /**
     * Hippo (wave 2): busy while Naturalist's SmoothFloatGoal would float it (its exact canUse minus lava): adults
     * float above fluid height 1.0, calves above 0.2 (Hippo.getFluidJumpThreshold). Babies are busy anyway.
     */
    private static boolean hippoBusy(Mob m) {
        return m.isBaby() || (m.isInWater() && m.getFluidHeight(FluidTags.WATER) > m.getFluidJumpThreshold());
    }

    /**
     * Wave 3b/3c: true for a server-side {@code naturalist:alligator} that BB's sleep goal has asleep. Read by
     * {@code NaturalistAlligatorSleepTargetGateMixin} (HEAD of every {@code NearestAttackableTargetGoal.canUse}), so the
     * cheap id-set lookup comes first (false for nearly every mob), then the type id.
     */
    public static boolean isBbAsleepAlligator(@Nullable Mob mob) {
        if (mob == null || !CacSleepSync.isAsleep(mob)) return false;
        return ALLIGATOR.equals(ForgeRegistries.ENTITY_TYPES.getKey(mob.getType()));
    }

    private NaturalistSleepBehaviorEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NaturalistSleepBehaviorEvents.class);
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();
        if (!(entity instanceof PathfinderMob mob)) return;
        ResourceLocation typeId = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (typeId == null) return;
        Integer priority = SLEEP_PRIORITY.get(typeId);
        if (priority == null) return;
        if (mob.goalSelector.getAvailableGoals().stream()
                .anyMatch(g -> g.getGoal() instanceof EcosystemSleepGoal)) {
            return;
        }
        Predicate<Mob> speciesBusy = HIPPO.equals(typeId) ? NaturalistSleepBehaviorEvents::hippoBusy
                : ALLIGATOR.equals(typeId) ? AlligatorSleepSupport::busy
                : GIRAFFE.equals(typeId) ? GiraffeSleepSupport::busy
                : ADULTS_ONLY.contains(typeId) ? Mob::isBaby : null;
        mob.goalSelector.addGoal(priority, new EcosystemSleepGoal(mob, speciesBusy, true));
    }
}
